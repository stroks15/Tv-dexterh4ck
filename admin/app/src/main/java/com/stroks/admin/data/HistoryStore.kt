package com.stroks.admin.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.stroks.admin.model.VersionHistoryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.historyDataStore: DataStore<Preferences> by preferencesDataStore(name = "version_history")

/**
 * Historial LOCAL de versiones subidas desde este admin (DataStore).
 * Se complementa con el historial de git de manifest.json
 * (GitHubRepository.getManifestCommits) en la HistoryScreen.
 */
class HistoryStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val key = stringPreferencesKey("history_json")

    val history: Flow<List<VersionHistoryEntry>> =
        context.historyDataStore.data.map { prefs ->
            val raw = prefs[key] ?: return@map emptyList()
            runCatching { json.decodeFromString<List<VersionHistoryEntry>>(raw) }.getOrDefault(emptyList())
        }

    suspend fun record(entry: VersionHistoryEntry) {
        context.historyDataStore.edit { prefs ->
            val current = runCatching {
                prefs[key]?.let { json.decodeFromString<List<VersionHistoryEntry>>(it) }
            }.getOrNull() ?: emptyList()
            val updated = (listOf(entry) + current)
                .distinctBy { it.packageName to it.versionCode }
                .sortedByDescending { it.updatedAt }
                .take(200)
            prefs[key] = json.encodeToString(updated)
        }
    }
}
