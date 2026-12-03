package com.stroks.instalador.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Resultado de una descarga. */
sealed class DownloadResult {
    data class Success(val file: File) : DownloadResult()
    data class Failed(val message: String, val cause: Throwable? = null) : DownloadResult()
}

/**
 * Descarga propia con OkHttp streaming (no DownloadManager, para tener
 * progreso por bytes y reanudación con header Range).
 *
 * Guarda en cacheDir/apks/<packageName>.apk y verifica SHA-256 contra
 * el manifest ANTES de devolver el archivo como válido: si no coincide,
 * borra el archivo y devuelve Failed.
 */
class Downloader(context: Context) {

    private val appContext = context.applicationContext

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Descarga [url] con reanudación.
     * [onProgress] recibe (bytesDescargados, bytesTotales, -1 si el total es desconocido).
     * Si [expectedSha256] no es vacío, se verifica al final.
     */
    suspend fun download(
        url: String,
        packageName: String,
        expectedSha256: String = "",
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> }
    ): DownloadResult = withContext(Dispatchers.IO) {
        val dir = File(appContext.cacheDir, "apks").apply { mkdirs() }
        val file = File(dir, "$packageName.apk")
        try {
            var downloaded = 0L
            var total = -1L
            // Reanudación: si existe un parcial, pedir desde ahí.
            if (file.exists() && file.length() > 0) {
                downloaded = file.length()
            }
            val requestBuilder = Request.Builder().url(url)
            if (downloaded > 0) {
                requestBuilder.addHeader("Range", "bytes=$downloaded-")
            }
            val response = client.newCall(requestBuilder.build()).execute()
            if (!response.isSuccessful && response.code != 206) {
                // Si el Range no es aceptado, empezar de cero.
                if (response.code == 416) {
                    file.delete()
                    downloaded = 0L
                    val retry = client.newCall(Request.Builder().url(url).build()).execute()
                    if (!retry.isSuccessful) {
                        return@withContext DownloadResult.Failed(
                            "HTTP ${retry.code} al descargar $url"
                        )
                    }
                    return@withContext writeBody(retry, file, url, expectedSha256, onProgress)
                }
                return@withContext DownloadResult.Failed("HTTP ${response.code} al descargar $url")
            }
            // Servidor ignoró el Range (200 en vez de 206): empezar de cero.
            if (response.code == 200 && downloaded > 0) {
                downloaded = 0L
                file.delete()
            }
            total = response.body?.contentLength()?.let { len ->
                if (len > 0 && downloaded > 0) len + downloaded else len
            } ?: -1L
            response.body?.byteStream()?.use { input ->
                FileOutputStream(file, downloaded > 0).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    var current = downloaded
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        current += read
                        onProgress(current, total)
                    }
                }
            } ?: return@withContext DownloadResult.Failed("Respuesta vacía al descargar $url")

            if (expectedSha256.isNotBlank()) {
                val actual = HashUtils.sha256(file)
                if (!HashUtils.matches(expectedSha256, actual)) {
                    file.delete()
                    return@withContext DownloadResult.Failed(
                        "SHA-256 no coincide para $packageName. " +
                            "Esperado: $expectedSha256, obtenido: $actual. " +
                            "Archivo eliminado por seguridad."
                    )
                }
            }
            DownloadResult.Success(file)
        } catch (e: IOException) {
            DownloadResult.Failed("Error de red al descargar $url: ${e.message}", e)
        } catch (e: Exception) {
            DownloadResult.Failed("Error al descargar $url: ${e.message}", e)
        }
    }

    private suspend fun writeBody(
        response: okhttp3.Response,
        file: File,
        url: String,
        expectedSha256: String,
        onProgress: (Long, Long) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        try {
            val total = response.body?.contentLength() ?: -1L
            response.body?.byteStream()?.use { input ->
                FileOutputStream(file, false).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    var current = 0L
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        current += read
                        onProgress(current, total)
                    }
                }
            } ?: return@withContext DownloadResult.Failed("Respuesta vacía al descargar $url")
            if (expectedSha256.isNotBlank()) {
                val actual = HashUtils.sha256(file)
                if (!HashUtils.matches(expectedSha256, actual)) {
                    file.delete()
                    return@withContext DownloadResult.Failed(
                        "SHA-256 no coincide para ${file.name}."
                    )
                }
            }
            DownloadResult.Success(file)
        } catch (e: IOException) {
            DownloadResult.Failed("Error de red al descargar $url: ${e.message}", e)
        }
    }

    fun cachedApk(packageName: String): File =
        File(File(appContext.cacheDir, "apks"), "$packageName.apk")

    fun deleteCachedApk(packageName: String) {
        cachedApk(packageName).delete()
    }
}
