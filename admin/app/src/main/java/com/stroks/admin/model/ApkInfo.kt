package com.stroks.admin.model

import android.graphics.Bitmap

/** Información extraída de una APK seleccionada por el admin (antes de subirla). */
data class ApkInfo(
    val packageName: String,
    val appName: String,
    val versionCode: Long,
    val versionName: String,
    /** Icono como PNG en bytes (puede ser null si el APK no trae icono legible). */
    val iconBytes: ByteArray?,
    /** Bitmap del icono para previsualizar en la UI (puede ser null). */
    val iconBitmap: Bitmap?,
    /** SHA-256 hex del archivo APK completo. */
    val sha256: String,
    /** SHA-256 hex del certificado de firma (signatures[0]), null si no se pudo leer. */
    val signatureSha256: String?,
    /** Nombre original del archivo elegido, p. ej. mi-app.apk */
    val fileName: String,
    val sizeBytes: Long,
) {
    /** Nombre de archivo canónico con el que se sube al repo. */
    val canonicalFileName: String get() = "$packageName-v$versionCode.apk"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ApkInfo) return false
        return packageName == other.packageName && versionCode == other.versionCode &&
            versionName == other.versionName && sha256 == other.sha256
    }

    override fun hashCode(): Int {
        var result = packageName.hashCode()
        result = 31 * result + versionCode.hashCode()
        result = 31 * result + sha256.hashCode()
        return result
    }
}

/** Resultado de [com.stroks.admin.parser.ApkParser.detectUpdateOrNew]. */
sealed class UploadTarget {
    /** El packageName ya existe en el manifest: se propone actualizar esa app. */
    data class Update(val existing: AppEntry) : UploadTarget()
    /** PackageName nuevo: se registrará como app nueva. */
    object NewApp : UploadTarget()
}
