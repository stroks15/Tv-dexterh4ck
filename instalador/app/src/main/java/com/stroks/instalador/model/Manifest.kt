package com.stroks.instalador.model

import kotlinx.serialization.Serializable

/**
 * Fuente de verdad: manifest.json en la raíz del repo
 * https://raw.githubusercontent.com/stroks15/Apk-instalacion/main/manifest.json
 *
 * La identidad de cada app es su [packageName], nunca el nombre del archivo.
 * Regla de actualización:
 *  - packageName instalado y versionCode del manifest > versionCode instalado -> UPDATE
 *  - packageName no instalado (ni registrado antes) -> APP NUEVA
 */
@Serializable
data class AppEntry(
    val packageName: String,
    val appName: String,
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val iconUrl: String = "",
    val sha256: String = "",
    val updatedAt: String = "",
    val fileName: String = "",
    val signatureSha256: String? = null
)

@Serializable
data class ManifestFile(
    val version: Int = 1,
    val updatedAt: String = "",
    val apps: List<AppEntry> = emptyList()
)

/** Estado de una app del manifest respecto a lo instalado en el equipo. */
enum class AppStatus {
    INSTALLED_UP_TO_DATE,
    UPDATE_AVAILABLE,
    NEW_APP,
    NOT_INSTALLED
}

fun AppEntry.statusAgainst(installedVersionCode: Long?): AppStatus {
    if (installedVersionCode == null) return AppStatus.NEW_APP
    return if (versionCode > installedVersionCode) {
        AppStatus.UPDATE_AVAILABLE
    } else {
        AppStatus.INSTALLED_UP_TO_DATE
    }
}
