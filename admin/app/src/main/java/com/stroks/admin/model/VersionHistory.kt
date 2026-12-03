package com.stroks.admin.model

import kotlinx.serialization.Serializable

/** Una versión de una app, para el historial local y la vista de historial. */
@Serializable
data class VersionHistoryEntry(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val updatedAt: String,
    val sha256: String,
    /** SHA del commit de GitHub que introdujo esta versión (si se conoce). */
    val commitSha: String? = null,
    val commitMessage: String? = null,
)

/** Entrada del historial de git de manifest.json (GET /repos/{o}/{r}/commits?path=manifest.json). */
data class ManifestCommit(
    val sha: String,
    val message: String,
    val date: String,
    val author: String,
)
