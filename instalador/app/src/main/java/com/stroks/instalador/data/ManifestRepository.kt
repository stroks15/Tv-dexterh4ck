package com.stroks.instalador.data

import android.content.Context
import com.stroks.instalador.model.AppEntry
import com.stroks.instalador.model.AppStatus
import com.stroks.instalador.model.ManifestFile
import com.stroks.instalador.model.statusAgainst
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.IOException

/** Una app del manifest combinada con lo instalado en el equipo. */
data class AppUiModel(
    val entry: AppEntry,
    val installedVersionCode: Long?,
    val installedVersionName: String?,
    val status: AppStatus
)

/**
 * Fuente de verdad local del manifest: lo descarga con ETag (304 = sin
 * cambios), lo cachea en memoria y lo compara con PackageManager.
 * El fallback a api.github.com solo se usa si raw.githubusercontent.com
 * falla (ese endpoint sí consume cuota de la API).
 */
class ManifestRepository(context: Context) {

    private val appContext = context.applicationContext
    private val api = GitHubRawApi.create()
    private val settings = SettingsStore(appContext)
    private val checker = InstalledAppsChecker(appContext)
    private val fallbackClient = GitHubRawApi.createFallbackClient()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private val _manifest = MutableStateFlow<ManifestFile?>(null)
    val manifest: StateFlow<ManifestFile?> = _manifest.asStateFlow()

    private val _apps = MutableStateFlow<List<AppUiModel>>(emptyList())
    val apps: StateFlow<List<AppUiModel>> = _apps.asStateFlow()

    /** Último manifest conocido, aunque la red falle (cache en memoria). */
    fun currentManifest(): ManifestFile? = _manifest.value

    /** Descarga el manifest (ETag) y refresca la lista comparada. */
    suspend fun refresh(): ManifestResult {
        val result = fetchManifest()
        when (result) {
            is ManifestResult.Changed -> {
                _manifest.value = result.manifest
                settings.saveLastCheckMillis(System.currentTimeMillis())
                refreshComparison()
            }
            is ManifestResult.NotModified -> {
                settings.saveLastCheckMillis(System.currentTimeMillis())
                refreshComparison()
            }
            is ManifestResult.Error -> {
                // Sin red: mantener el último manifest conocido y re-comparar
                // por si alguna app se instaló/desinstaló mientras tanto.
                refreshComparison()
            }
        }
        return result
    }

    /** Re-compara el manifest en memoria con lo instalado, sin red. */
    fun refreshComparison() {
        val manifest = _manifest.value ?: return
        _apps.value = manifest.apps.map { entry ->
            val installedCode = checker.getInstalledVersionCode(entry.packageName)
            AppUiModel(
                entry = entry,
                installedVersionCode = installedCode,
                installedVersionName = checker.getInstalledVersionName(entry.packageName),
                status = entry.statusAgainst(installedCode)
            )
        }
    }

    private suspend fun fetchManifest(): ManifestResult {
        val etag = settings.getEtag()
        return try {
            val response = api.getManifest(ifNoneMatch = etag)
            when {
                response.code() == 304 -> ManifestResult.NotModified
                response.isSuccessful && response.body() != null -> {
                    val newEtag = response.headers()["ETag"]
                    if (newEtag != null) settings.saveEtag(newEtag)
                    ManifestResult.Changed(response.body()!!, newEtag)
                }
                else -> fetchFallback("HTTP ${response.code()} en raw.githubusercontent.com")
            }
        } catch (e: IOException) {
            // Sin internet: no gastar el fallback, devolver error para reintento.
            ManifestResult.Error("Sin conexión: ${e.message}", e)
        } catch (e: Exception) {
            fetchFallback(e.message ?: "Error al leer el manifest")
        }
    }

    /** Fallback: contents API de GitHub (devuelve JSON con "content" en base64). */
    private fun fetchFallback(reason: String): ManifestResult {
        return try {
            val request = Request.Builder()
                .url(GitHubRawApi.FALLBACK_API_URL)
                .header("Accept", "application/vnd.github+json")
                .build()
            fallbackClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful || response.body == null) {
                    return ManifestResult.Error(
                        "Manifest no disponible ($reason; fallback HTTP ${response.code()})"
                    )
                }
                val bodyText = response.body!!.string()
                val contentB64 = extractContentField(bodyText)
                    ?: return ManifestResult.Error("Fallback sin campo content ($reason)")
                val cleaned = contentB64
                    .replace("\\n", "")
                    .replace("\\r", "")
                    .replace("\\s".toRegex(), "")
                val decoded = android.util.Base64.decode(cleaned, android.util.Base64.DEFAULT)
                val manifest = json.decodeFromString<ManifestFile>(
                    String(decoded, Charsets.UTF_8)
                )
                ManifestResult.Changed(manifest, null)
            }
        } catch (e: Exception) {
            ManifestResult.Error("Manifest no disponible ($reason): ${e.message}", e)
        }
    }

    /** Extrae el campo "content" de la respuesta JSON de la contents API. */
    private fun extractContentField(jsonText: String): String? {
        val key = "\"content\":"
        val idx = jsonText.indexOf(key)
        if (idx < 0) return null
        val firstQuote = jsonText.indexOf('"', idx + key.length)
        if (firstQuote < 0) return null
        val endQuote = jsonText.indexOf('"', firstQuote + 1)
        if (endQuote < 0) return null
        return jsonText.substring(firstQuote + 1, endQuote)
    }
}
