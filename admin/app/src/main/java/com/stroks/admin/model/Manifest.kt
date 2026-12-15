package com.stroks.admin.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Idéntico al modelo del cliente (App 1 "Instalador").
 * La identidad de una app es SIEMPRE su [packageName], nunca el nombre del archivo.
 * Regla de actualización: si packageName está instalado y versionCode del
 * manifest > versionCode instalado -> UPDATE. Si no está instalado ni
 * registrado -> APP NUEVA.
 */
@Serializable
data class AppEntry(
    val packageName: String,
    val appName: String,
    val versionCode: Long,
    val versionName: String,
    /** URL cruda del APK, p. ej. https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/apks/<file> */
    val apkUrl: String,
    /** URL cruda del icono PNG, p. ej. .../icons/<packageName>.png (puede ser "" si no hay icono). */
    val iconUrl: String = "",
    /** SHA-256 hex (minúsculas) del archivo APK. El cliente lo verifica antes de instalar. */
    val sha256: String = "",
    /** ISO-8601 UTC, p. ej. 2026-11-29T21:00:00Z */
    val updatedAt: String = "",
    /** Nombre del archivo dentro de apks/, p. ej. com.ejemplo.app-v12.apk.
     *  Con valor por defecto: las entradas creadas a mano en el manifest
     *  del almacén pueden no traerlo y no deben romper la lectura. */
    val fileName: String = "",
    /** SHA-256 hex de la firma (certificado) con la que se firmó el APK.
     *  Si una actualización trae otra firma, Android NO permitirá actualizar. */
    val signatureSha256: String? = null,
)

@Serializable
data class ManifestFile(
    val version: Int = 1,
    val updatedAt: String = "",
    val apps: List<AppEntry> = emptyList(),
) {
    fun find(packageName: String): AppEntry? = apps.firstOrNull { it.packageName == packageName }

    /** Reemplaza la entrada con el mismo packageName o la añade si es nueva. */
    fun upsert(entry: AppEntry): ManifestFile =
        copy(apps = (apps.filterNot { it.packageName == entry.packageName } + entry)
            .sortedBy { it.appName.lowercase() })

    fun remove(packageName: String): ManifestFile =
        copy(apps = apps.filterNot { it.packageName == packageName })
}
