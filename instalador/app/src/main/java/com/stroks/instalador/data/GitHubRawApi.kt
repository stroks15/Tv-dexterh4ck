package com.stroks.instalador.data

import com.stroks.instalador.model.ManifestFile
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Url
import okhttp3.MediaType.Companion.toMediaType
import java.util.concurrent.TimeUnit

/**
 * Lee manifest.json desde GitHub Raw (no consume cuota de la API de GitHub
 * para lecturas) usando ETag / If-None-Match: si el servidor responde 304,
 * no hay cambios y no se descarga nada.
 *
 * URL canónica:
 * https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/manifest.json
 */
interface GitHubRawApi {

    @GET("manifest.json")
    suspend fun getManifest(
        @Header("If-None-Match") ifNoneMatch: String? = null
    ): Response<ManifestFile>

    companion object {
        const val BASE_URL = "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/"
        const val MANIFEST_RAW_URL =
            "https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/manifest.json"
        const val FALLBACK_API_URL =
            "https://api.github.com/repos/stroks15/Apk-instalacion/contents/manifest.json"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun create(): GitHubRawApi {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .addInterceptor(logging)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(GitHubRawApi::class.java)
        }

        /** Cliente genérico para el fallback a la API de GitHub (contents). */
        fun createFallbackClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}

/** Resultado de una comprobación del manifest. */
sealed class ManifestResult {
    /** El manifest cambió (o es la primera lectura): trae el contenido nuevo. */
    data class Changed(val manifest: ManifestFile, val etag: String?) : ManifestResult()

    /** HTTP 304: el manifest no cambió desde el ETag guardado. */
    object NotModified : ManifestResult()

    /** Sin red / error HTTP / JSON inválido. */
    data class Error(val message: String, val cause: Throwable? = null) : ManifestResult()
}
