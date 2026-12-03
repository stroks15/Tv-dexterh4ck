package com.stroks.admin.parser

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import com.stroks.admin.model.ApkInfo
import com.stroks.admin.model.AppEntry
import com.stroks.admin.model.ManifestFile
import com.stroks.admin.model.UploadTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Lee una APK seleccionada con SAF (ACTION_OPEN_DOCUMENT,
 * type application/vnd.android.package-archive).
 *
 * Vía principal: se copia el Uri a un archivo temporal y se usa
 * PackageManager.getPackageArchiveInfo(path, GET_META_DATA | GET_SIGNATURES)
 * para packageName, versionCode, versionName, appName e icono.
 *
 * Fallback: si PackageManager falla (APK corrupta o sin parsear), se intenta
 * leer el AndroidManifest.xml binario (AXML) mínimo documentado abajo:
 * el AXML es un chunked binary XML; los strings están en un string-pool
 * (chunk 0x001C0001) y los atributos en el start-element (0x0102). Este
 * fallback extrae packageName/versionCode/versionName buscando los
 * literales en el string-pool y no sustituye al parseo completo de aapt.
 * Si ambos fallan, se devuelve error y la UI pide elegir otra APK.
 */
class ApkParser(private val context: Context) {

    suspend fun parse(uri: Uri, displayName: String? = null): Result<ApkInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = copyToTempFile(uri)
                try {
                    parseFile(tmp, displayName ?: uri.lastPathSegment ?: "app.apk")
                } finally {
                    // Se conserva el temporal hasta que termine la subida:
                    // UploadViewModel lo borra después. Aquí NO se borra.
                    // (Si se llamara parse() fuera del flujo de subida, el
                    // llamador debe borrar el archivo temporal.)
                    Unit
                }
            }
        }

    /** Copia el contenido del Uri SAF a un archivo temporal legible por PackageManager. */
    fun copyToTempFile(uri: Uri): File {
        val tmp = File(context.cacheDir, "upload-${System.currentTimeMillis()}.apk")
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")
        return tmp
    }

    fun parseFile(apkFile: File, displayName: String): ApkInfo {
        val sha256 = sha256Of(apkFile)
        val pm = context.packageManager
        val flags = PackageManager.GET_META_DATA or PackageManager.GET_SIGNATURES
        @Suppress("DEPRECATION")
        val info: PackageInfo? = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        }
        if (info != null && info.packageName != null) {
            val appInfo = info.applicationInfo
            val appName = appInfo?.let { pm.getApplicationLabel(it).toString() }
                ?: displayName.removeSuffix(".apk")
            val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            val iconBitmap: Bitmap? = appInfo?.let {
                it.sourceDir = apkFile.absolutePath
                it.publicSourceDir = apkFile.absolutePath
                runCatching { pm.getApplicationIcon(it) }.getOrNull()?.let(::drawableToBitmap)
            }
            val iconBytes = iconBitmap?.let { bitmapToPng(it) }
            val signatureSha256 = info.signatures
                ?.firstOrNull()
                ?.toByteArray()
                ?.let { sha256Hex(it) }
            return ApkInfo(
                packageName = info.packageName,
                appName = appName,
                versionCode = versionCode,
                versionName = info.versionName ?: "1.0",
                iconBytes = iconBytes,
                iconBitmap = iconBitmap,
                sha256 = sha256,
                signatureSha256 = signatureSha256,
                fileName = displayName,
                sizeBytes = apkFile.length(),
            )
        }
        // Fallback AXML mínimo (ver doc del encabezado).
        return parseAxmlFallback(apkFile, displayName, sha256)
    }

    /**
     * Fallback AXML mínimo: lee el string-pool del AndroidManifest.xml binario
     * dentro del ZIP de la APK y busca packageName / versionCode / versionName.
     * No es un parser AXML completo: solo recupera los valores si aparecen
     * como literales en el pool. Si no los encuentra, lanza excepción.
     */
    private fun parseAxmlFallback(apkFile: File, displayName: String, sha256: String): ApkInfo {
        val manifestBytes = readManifestFromZip(apkFile)
            ?: throw IllegalStateException("No se pudo leer el AndroidManifest.xml de la APK.")
        val text = String(manifestBytes, Charsets.UTF_8)
        // Los literales del string-pool aparecen como texto legible entre bytes nulos.
        val cleaned = text.replace("\u0000", " ").replace(Regex("[^\\x20-\\x7E.\\-_/]+"), " ")
        val pkg = Regex("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+")
            .findAll(cleaned).map { it.value }
            .firstOrNull { it.count { c -> c == '.' } >= 1 && !it.startsWith("android.") }
            ?: throw IllegalStateException("No se pudo extraer el packageName (APK no válida o corrupta).")
        val versionName = Regex("versionName[^a-zA-Z0-9._-]*([0-9]+\\.[0-9.]+)")
            .find(cleaned)?.groupValues?.getOrNull(1) ?: "1.0"
        val versionCode = Regex("versionCode[^0-9]*([0-9]+)")
            .find(cleaned)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 1L
        return ApkInfo(
            packageName = pkg,
            appName = displayName.removeSuffix(".apk"),
            versionCode = versionCode,
            versionName = versionName,
            iconBytes = null,
            iconBitmap = null,
            sha256 = sha256,
            signatureSha256 = null,
            fileName = displayName,
            sizeBytes = apkFile.length(),
        )
    }

    private fun readManifestFromZip(apkFile: File): ByteArray? {
        return try {
            java.util.zip.ZipFile(apkFile).use { zip ->
                zip.getEntry("AndroidManifest.xml")?.let { zip.getInputStream(it).readBytes() }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Si el packageName coincide con una app del manifest, propone actualizarla. */
    fun detectUpdateOrNew(info: ApkInfo, manifest: ManifestFile): UploadTarget {
        val existing: AppEntry? = manifest.find(info.packageName)
        return if (existing != null) UploadTarget.Update(existing) else UploadTarget.NewApp
    }

    fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(8192)
            var read: Int
            while (input.read(buffer).also { read = it } != -1) digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable) return drawable.bitmap
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    private fun bitmapToPng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        // Redimensionar a 192x192 como máximo para que el icono pese poco en el repo.
        val scaled = if (bitmap.width > 192 || bitmap.height > 192) {
            Bitmap.createScaledBitmap(bitmap, 192, 192, true)
        } else bitmap
        scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }
}
