package com.stroks.admin.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

const val GITHUB_OWNER = "stroks15"
const val GITHUB_REPO = "Apk-instalacion"
const val GITHUB_BRANCH = "main"
const val MANIFEST_PATH = "manifest.json"
const val APKS_DIR = "apks"
const val ICONS_DIR = "icons"

/** Respuesta de GET /repos/{owner}/{repo}/contents/{path} (un archivo). */
@Serializable
data class ContentResponse(
    val name: String = "",
    val path: String = "",
    val sha: String = "",
    /** Contenido Base64 (con saltos de línea) cuando es un archivo. */
    val content: String? = null,
    val encoding: String? = null,
    val size: Long = 0,
    val type: String = "",
    @SerialName("download_url") val downloadUrl: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
)

/** Cuerpo de PUT /repos/{owner}/{repo}/contents/{path} (crear o actualizar). */
@Serializable
data class CreateOrUpdateFileRequest(
    val message: String,
    /** Contenido del archivo en Base64 (sin saltos de línea). */
    val content: String,
    /** SHA del blob existente. Obligatorio al actualizar; omitir al crear. */
    val sha: String? = null,
    val branch: String = GITHUB_BRANCH,
)

/** Cuerpo de DELETE /repos/{owner}/{repo}/contents/{path}. */
@Serializable
data class DeleteFileRequest(
    val message: String,
    val sha: String,
    val branch: String = GITHUB_BRANCH,
)

/** GET /user — valida el token y devuelve el login. */
@Serializable
data class GitHubUser(
    val login: String = "",
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

/** GET /repos/{owner}/{repo} — para verificar acceso/permisos. */
@Serializable
data class GitHubRepo(
    val name: String = "",
    @SerialName("full_name") val fullName: String = "",
    val private: Boolean = false,
    val permissions: RepoPermissions? = null,
)

@Serializable
data class RepoPermissions(
    val admin: Boolean = false,
    val push: Boolean = false,
    val pull: Boolean = false,
)

/** Entrada de GET /repos/{owner}/{repo}/commits?path=... */
@Serializable
data class CommitResponse(
    val sha: String = "",
    val commit: CommitDetail = CommitDetail(),
)

@Serializable
data class CommitDetail(
    val message: String = "",
    val author: CommitAuthor? = null,
)

@Serializable
data class CommitAuthor(
    val name: String = "",
    val date: String = "",
)

interface GitHubApi {

    @GET("user")
    suspend fun getUser(): Response<GitHubUser>

    @GET("repos/{owner}/{repo}")
    suspend fun getRepo(
        @Path("owner") owner: String = GITHUB_OWNER,
        @Path("repo") repo: String = GITHUB_REPO,
    ): Response<GitHubRepo>

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getContent(
        @Path("owner") owner: String = GITHUB_OWNER,
        @Path("repo") repo: String = GITHUB_REPO,
        @Path("path", encoded = true) path: String,
        @Header("Accept") accept: String = "application/vnd.github+json",
    ): Response<ContentResponse>

    /** Lista el contenido de un directorio (apks/, icons/). Devuelve lista en vez de objeto. */
    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun listContents(
        @Path("owner") owner: String = GITHUB_OWNER,
        @Path("repo") repo: String = GITHUB_REPO,
        @Path("path", encoded = true) path: String,
    ): Response<List<ContentResponse>>

    @PUT("repos/{owner}/{repo}/contents/{path}")
    suspend fun createOrUpdateFile(
        @Path("owner") owner: String = GITHUB_OWNER,
        @Path("repo") repo: String = GITHUB_REPO,
        @Path("path", encoded = true) path: String,
        @Body body: CreateOrUpdateFileRequest,
    ): Response<ContentResponse>

    @DELETE("repos/{owner}/{repo}/contents/{path}")
    suspend fun deleteFile(
        @Path("owner") owner: String = GITHUB_OWNER,
        @Path("repo") repo: String = GITHUB_REPO,
        @Path("path", encoded = true) path: String,
        @Body body: DeleteFileRequest,
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/commits")
    suspend fun listCommits(
        @Path("owner") owner: String = GITHUB_OWNER,
        @Path("repo") repo: String = GITHUB_REPO,
        @Query("path") path: String = MANIFEST_PATH,
        @Query("per_page") perPage: Int = 20,
    ): Response<List<CommitResponse>>

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        fun create(tokenProvider: () -> String?): GitHubApi {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                // Timeouts largos: subir una APK va en base64 dentro de un
                // JSON (18 MB -> ~24 MB) y con los 10 s por defecto de
                // OkHttp la subida expira en una conexión normal.
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.MINUTES)
                .writeTimeout(5, TimeUnit.MINUTES)
                .addInterceptor(logging)
                .addInterceptor { chain ->
                    val token = tokenProvider()
                    val req = chain.request().newBuilder().apply {
                        header("Accept", "application/vnd.github+json")
                        header("X-GitHub-Api-Version", "2022-11-28")
                        if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
                    }.build()
                    chain.proceed(req)
                }
                .build()
            return Retrofit.Builder()
                .baseUrl("https://api.github.com/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(GitHubApi::class.java)
        }
    }
}

/** Excepción con mensaje claro para la UI según el código HTTP de GitHub. */
class GitHubException(val status: Int, message: String) : Exception(message) {
    companion object {
        fun from(status: Int, body: String? = null): GitHubException = when (status) {
            401 -> GitHubException(401, "Token no válido o caducado (401). Revisa el Personal Access Token o vuelve a iniciar sesión.")
            403 -> GitHubException(403, "Acceso denegado (403). El token no tiene permiso de escritura (scope 'repo') o se alcanzó el límite de la API de GitHub. ${body ?: ""}".trim())
            404 -> GitHubException(404, "No encontrado (404). Revisa owner/repo o que el archivo exista.")
            409 -> GitHubException(409, "Conflicto (409): el archivo cambió en el repo. Vuelve a intentarlo.")
            422 -> GitHubException(422, "Datos no válidos (422). ${body ?: "Revisa el contenido enviado."}")
            else -> GitHubException(status, "Error de GitHub ($status). ${body ?: ""}".trim())
        }
    }
}

/** Lanza [GitHubException] si la respuesta no es exitosa (salvo 404, que el llamador puede tratar). */
fun <T> Response<T>.requireSuccess(): T {
    if (isSuccessful) return body() ?: throw GitHubException(code(), "Respuesta vacía de GitHub")
    throw GitHubException.from(code(), errorBody()?.string()?.take(300))
}
