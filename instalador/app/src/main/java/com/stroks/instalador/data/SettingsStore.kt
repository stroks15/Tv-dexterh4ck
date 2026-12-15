package com.stroks.instalador.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "instalador_settings"
)

/**
 * DataStore Preferences: ETag del manifest, última comprobación,
 * marca de primer uso y lista de packageNames ya vistos (para
 * distinguir "app nueva en el repo" de "app ya notificada").
 */
class SettingsStore(private val context: Context) {

    companion object {
        private val KEY_ETAG = stringPreferencesKey("manifest_etag")
        private val KEY_LAST_CHECK = longPreferencesKey("last_check_millis")
        private val KEY_FIRST_RUN_DONE = booleanPreferencesKey("first_run_done")
        private val KEY_SEEN_PACKAGES = stringPreferencesKey("seen_packages_csv")
        private val KEY_SEEN_VERSIONS = stringPreferencesKey("seen_versions_csv")
        private val KEY_POLL_INTERVAL_SECONDS = longPreferencesKey("poll_interval_seconds")
        private val KEY_MANIFEST_JSON = stringPreferencesKey("manifest_json")
    }

    val firstRunDone: Flow<Boolean> = context.dataStore.data.map {
        it[KEY_FIRST_RUN_DONE] ?: false
    }

    val pollIntervalSeconds: Flow<Long> = context.dataStore.data.map {
        it[KEY_POLL_INTERVAL_SECONDS] ?: 45L
    }

    val lastCheckMillis: Flow<Long> = context.dataStore.data.map {
        it[KEY_LAST_CHECK] ?: 0L
    }

    suspend fun isFirstRunDone(): Boolean = firstRunDone.first()

    suspend fun setFirstRunDone(done: Boolean) {
        context.dataStore.edit { it[KEY_FIRST_RUN_DONE] = done }
    }

    suspend fun getEtag(): String? = context.dataStore.data.first()[KEY_ETAG]

    suspend fun saveEtag(etag: String?) {
        context.dataStore.edit { prefs ->
            if (etag == null) prefs.remove(KEY_ETAG) else prefs[KEY_ETAG] = etag
        }
    }

    /** Último manifest conocido en JSON, para restaurar la lista al
     *  reiniciar sin depender de que GitHub responda 200 (con ETag
     *  guardado respondería 304 y la lista quedaría vacía). */
    suspend fun getManifestJson(): String? =
        context.dataStore.data.first()[KEY_MANIFEST_JSON]

    suspend fun saveManifestJson(json: String) {
        context.dataStore.edit { it[KEY_MANIFEST_JSON] = json }
    }

    suspend fun getLastCheckMillis(): Long =
        context.dataStore.data.first()[KEY_LAST_CHECK] ?: 0L

    suspend fun saveLastCheckMillis(millis: Long) {
        context.dataStore.edit { it[KEY_LAST_CHECK] = millis }
    }

    suspend fun setPollIntervalSeconds(seconds: Long) {
        // Opciones de Ajustes: 30 s, 45 s, 1 min y 5 min.
        val clamped = seconds.coerceIn(30L, 300L)
        context.dataStore.edit { it[KEY_POLL_INTERVAL_SECONDS] = clamped }
    }

    /** packageNames que el cliente ya ha visto en el manifest. */
    suspend fun getSeenPackages(): Set<String> {
        val csv = context.dataStore.data.first()[KEY_SEEN_PACKAGES] ?: ""
        return csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    suspend fun addSeenPackage(packageName: String) {
        val current = getSeenPackages().toMutableSet()
        current.add(packageName)
        context.dataStore.edit { it[KEY_SEEN_PACKAGES] = current.joinToString(",") }
    }

    suspend fun addSeenPackages(packageNames: Collection<String>) {
        val current = getSeenPackages().toMutableSet()
        current.addAll(packageNames)
        context.dataStore.edit { it[KEY_SEEN_PACKAGES] = current.joinToString(",") }
    }

    /** "packageName:versionCode" ya vistos, para detectar actualizaciones nuevas. */
    suspend fun getSeenVersions(): Map<String, Long> {
        val csv = context.dataStore.data.first()[KEY_SEEN_VERSIONS] ?: ""
        return csv.split(",").mapNotNull { part ->
            val pieces = part.split(":")
            if (pieces.size == 2) {
                pieces[0] to (pieces[1].toLongOrNull() ?: return@mapNotNull null)
            } else null
        }.toMap()
    }

    suspend fun saveSeenVersion(packageName: String, versionCode: Long) {
        val current = getSeenVersions().toMutableMap()
        current[packageName] = versionCode
        val csv = current.entries.joinToString(",") { "${it.key}:${it.value}" }
        context.dataStore.edit { it[KEY_SEEN_VERSIONS] = csv }
    }
}
