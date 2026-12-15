package com.stroks.admin.repository

import android.util.Base64
import com.stroks.admin.api.APKS_DIR
import com.stroks.admin.api.CreateOrUpdateFileRequest
import com.stroks.admin.api.DeleteFileRequest
import com.stroks.admin.api.GITHUB_BRANCH
import com.stroks.admin.api.GITHUB_OWNER
import com.stroks.admin.api.GITHUB_REPO
import com.stroks.admin.api.GitHubApi
import com.stroks.admin.api.ICONS_DIR
import com.stroks.admin.api.MANIFEST_PATH
import com.stroks.admin.api.requireSuccess
import com.stroks.admin.model.AppEntry
import com.stroks.admin.model.ApkInfo
import com.stroks.admin.model.ManifestCommit
import com.stroks.admin.model.ManifestFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class UploadProgress(val uploadedBytes: Long, val totalBytes: Long) {
    val fraction: Float get() = if (totalBytes <= 0) 0f else (uploadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
    val percent: Int get() = (fraction * 100).toInt()
}

sealed class UploadState {
    object Idle : UploadState()
    data class Running(val step: String, val progress: UploadProgress? = null) : UploadState()
    data class Success(val entry: AppEntry) : UploadState()
    data class Error(val message: String) : UploadState()
}

/** Límite de GitHub para un archivo subido por la API de contents: 100 MB. */
const val GITHUB_MAX_FILE_BYTES = 100L * 1024 * 1024

fun rawUrl(path: String): String =
    "https://raw.githubusercontent.com/$GITHUB_OWNER/$GITHUB_REPO/$GITHUB_BRANCH/$path"

/**
 * URL de descarga de una APK. El almacén guarda *.apk con Git LFS y el
 * link raw devuelve el puntero de texto, no la APK; el servidor media
 * entrega el archivo real tanto si está en LFS como si es un blob
 * normal subido por la API. El icono sí puede seguir en raw.
 */
fun mediaUrl(path: String): String =
    "https://media.githubusercontent.com/media/$GITHUB_OWNER/$GITHUB_REPO/$GITHUB_BRANCH/$path"

/** Bytes -> "19.2 MB" con un decimal, para mensajes de subida. */
fun formatMb(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))

fun nowIsoUtc(): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
    fmt.timeZone = TimeZone.getTimeZone("UTC")
    return fmt.format(Date())
}

class GitHubRepository(private val api: GitHubApi) {

    private val _uploadState = MutableStateFlow<UploadState>(UploadState.Idle)
    val uploadState: Flow<UploadState> = _uploadState.asStateFlow()

    private fun b64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun b64decode(content: String): ByteArray {
        val cleaned = content.replace("\\s".toRegex(), "")
        return Base64.decode(cleaned, Base64.DEFAULT)
    }

    /** Lee manifest.json. Si no existe (404) devuelve un manifest vacío. */
    suspend fun getManifest(): Result<Pair<ManifestFile, String?>> = runCatching {
        val resp = api.getContent(path = MANIFEST_PATH)
        if (resp.code() == 404) return Result.success(ManifestFile(version = 1, updatedAt = nowIsoUtc()) to null)
        val content = resp.requireSuccess()
        val bytes = b64decode(content.content ?: "")
        val manifest = GitHubApi.json.decodeFromString<ManifestFile>(String(bytes, Charsets.UTF_8))
        manifest to content.sha
    }

    suspend fun listApps(): Result<ManifestFile> =
        getManifest().map { it.first }

    /** Verifica que el token tenga acceso de escritura (permissions.push). */
    suspend fun checkWriteAccess(): Result<Boolean> = runCatching {
        val repo = api.getRepo().requireSuccess()
        repo.permissions?.push == true
    }

    /** Historial de git de manifest.json (últimos 20 commits). */
    suspend fun getManifestCommits(limit: Int = 20): Result<List<ManifestCommit>> = runCatching {
        val commits = api.listCommits(perPage = limit).requireSuccess()
        commits.map {
            ManifestCommit(
                sha = it.sha,
                message = it.commit.message.lines().firstOrNull().orEmpty(),
                date = it.commit.author?.date.orEmpty(),
                author = it.commit.author?.name.orEmpty(),
            )
        }
    }

    /**
     * Flujo completo de subida:
     *  1) leer manifest actual (o crear si 404)
     *  2) subir APK a apks/<packageName>-v<versionCode>.apk
     *  3) subir icono a icons/<packageName>.png (si lo hay)
     *  4) actualizar manifest.json (upsert por packageName: reemplaza aunque
     *     cambien fileName/appName/version; añade si es nueva)
     *  Con reintentos con backoff si no hay internet.
     */
    suspend fun uploadApk(
        apkFile: File,
        info: ApkInfo,
        isUpdate: Boolean,
        displayAppName: String? = null,
    ): Result<AppEntry> {
        _uploadState.value = UploadState.Running("Paso 1 de 4: preparando y leyendo el manifest…")
        if (info.sizeBytes > GITHUB_MAX_FILE_BYTES) {
            val msg = "La APK pesa ${formatMb(info.sizeBytes)} y supera el límite de 100 MB " +
                "de la API de contenidos de GitHub. Súbela como Release (releases) y actualiza el manifest manualmente."
            _uploadState.value = UploadState.Error(msg)
            return Result.failure(IllegalStateException(msg))
        }
        return runCatching {
            val (manifest, manifestSha) = retryWithBackoff { getManifest().getOrThrow() }

            val apkPath = "$APKS_DIR/${info.canonicalFileName}"
            // PUT contents: el cuerpo es JSON con el contenido Base64 y va
            // en una sola llamada. Retrofit no reporta los bytes enviados
            // de un @Body serializado, así que no se inventa un porcentaje:
            // se muestra el paso actual con barra indeterminada. El
            // progreso real exigiría un RequestBody que cuente bytes y
            // reescribir esta llamada; queda documentado como pendiente.
            val apkBytes = apkFile.readBytes()
            _uploadState.value = UploadState.Running(
                "Paso 2 de 4: subiendo APK (${formatMb(info.sizeBytes)})…"
            )
            val existingApkSha = existingFileSha(apkPath)
            api.createOrUpdateFile(
                path = apkPath,
                body = CreateOrUpdateFileRequest(
                    message = if (isUpdate) "Update ${info.packageName} v${info.versionName} (${info.versionCode})"
                    else "Add ${info.packageName} v${info.versionName} (${info.versionCode})",
                    content = b64(apkBytes),
                    sha = existingApkSha,
                ),
            ).requireSuccess()

            var iconUrl = manifest.find(info.packageName)?.iconUrl.orEmpty()
            if (info.iconBytes != null) {
                _uploadState.value = UploadState.Running("Paso 3 de 4: subiendo icono…")
                val iconPath = "$ICONS_DIR/${info.packageName}.png"
                val existingIconSha = existingFileSha(iconPath)
                api.createOrUpdateFile(
                    path = iconPath,
                    body = CreateOrUpdateFileRequest(
                        message = "Icon ${info.packageName}",
                        content = b64(info.iconBytes),
                        sha = existingIconSha,
                    ),
                ).requireSuccess()
                iconUrl = rawUrl(iconPath)
            }

            _uploadState.value = UploadState.Running("Paso 4 de 4: actualizando manifest.json…")
            val entry = AppEntry(
                packageName = info.packageName,
                appName = displayAppName?.takeIf { it.isNotBlank() } ?: info.appName,
                versionCode = info.versionCode,
                versionName = info.versionName,
                apkUrl = mediaUrl(apkPath),
                iconUrl = iconUrl,
                sha256 = info.sha256,
                updatedAt = nowIsoUtc(),
                fileName = info.canonicalFileName,
                signatureSha256 = info.signatureSha256,
            )
            val updated = manifest.upsert(entry).copy(updatedAt = nowIsoUtc())
            val manifestJson = GitHubApi.json.encodeToString(updated)
            api.createOrUpdateFile(
                path = MANIFEST_PATH,
                body = CreateOrUpdateFileRequest(
                    message = if (isUpdate) "Update manifest: ${info.packageName} v${info.versionName}"
                    else "Add ${info.packageName} v${info.versionName} to manifest",
                    content = b64(manifestJson.toByteArray(Charsets.UTF_8)),
                    sha = manifestSha,
                ),
            ).requireSuccess()

            _uploadState.value = UploadState.Success(entry)
            entry
        }.onFailure { e ->
            _uploadState.value = UploadState.Error(friendlyMessage(e))
        }
    }

    /** Elimina una app: borra su APK y su icono del repo y la quita del manifest. */
    suspend fun deleteApp(entry: AppEntry): Result<Unit> = runCatching {
        retryWithBackoff {
            val apkSha = existingFileSha("$APKS_DIR/${entry.fileName}")
            if (apkSha != null) {
                api.deleteFile(
                    path = "$APKS_DIR/${entry.fileName}",
                    body = DeleteFileRequest(message = "Remove ${entry.packageName} APK", sha = apkSha),
                ).let { resp -> if (!resp.isSuccessful) throw com.stroks.admin.api.GitHubException.from(resp.code()) }
            }
            if (entry.iconUrl.isNotBlank()) {
                val iconSha = existingFileSha("$ICONS_DIR/${entry.packageName}.png")
                if (iconSha != null) {
                    api.deleteFile(
                        path = "$ICONS_DIR/${entry.packageName}.png",
                        body = DeleteFileRequest(message = "Remove ${entry.packageName} icon", sha = iconSha),
                    )
                }
            }
            val (manifest, manifestSha) = getManifest().getOrThrow()
            val updated = manifest.remove(entry.packageName).copy(updatedAt = nowIsoUtc())
            api.createOrUpdateFile(
                path = MANIFEST_PATH,
                body = CreateOrUpdateFileRequest(
                    message = "Remove ${entry.packageName} from manifest",
                    content = b64(GitHubApi.json.encodeToString(updated).toByteArray(Charsets.UTF_8)),
                    sha = manifestSha,
                ),
            ).requireSuccess()
        }
    }

    /** SHA del blob de un archivo si existe, null si es 404. */
    private suspend fun existingFileSha(path: String): String? {
        val resp = api.getContent(path = path)
        return when {
            resp.isSuccessful -> resp.body()?.sha
            resp.code() == 404 -> null
            else -> throw com.stroks.admin.api.GitHubException.from(resp.code())
        }
    }

    /** Reintentos con backoff exponencial (sin internet / 5xx). 3 intentos: 1s, 2s, 4s. */
    private suspend fun <T> retryWithBackoff(block: suspend () -> T): T {
        var last: Throwable? = null
        var delayMs = 1_000L
        repeat(3) { attempt ->
            try {
                return block()
            } catch (e: Exception) {
                last = e
                if (attempt < 2) {
                    delay(delayMs)
                    delayMs *= 2
                }
            }
        }
        throw last ?: IllegalStateException("Error desconocido")
    }

    private fun friendlyMessage(e: Throwable): String = when (e) {
        is com.stroks.admin.api.GitHubException -> e.message ?: "Error de GitHub (${e.status})"
        is java.net.UnknownHostException, is java.net.ConnectException ->
            "Sin internet. Revisa la conexión y reintenta."
        is java.net.SocketTimeoutException -> "Tiempo de espera agotado. Reintenta."
        else -> e.message ?: "Error desconocido"
    }

    fun resetUploadState() {
        _uploadState.value = UploadState.Idle
    }
}
