package com.stroks.instalador.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stroks.instalador.data.AppUiModel
import com.stroks.instalador.data.DownloadResult
import com.stroks.instalador.data.ManifestResult
import com.stroks.instalador.di.ServiceLocator
import com.stroks.instalador.install.InstallState
import com.stroks.instalador.install.InstallStatus
import com.stroks.instalador.install.SilentInstaller
import com.stroks.instalador.model.AppEntry
import com.stroks.instalador.model.AppStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class ScreenState {
    object Loading : ScreenState()
    object Ready : ScreenState()
    data class ErrorNoInternet(val message: String) : ScreenState()
}

class InstaladorViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ServiceLocator.repository(application)
    private val downloader = ServiceLocator.downloader(application)
    private val installer = ServiceLocator.installer(application)
    private val checker = ServiceLocator.checker(application)
    private val settings = ServiceLocator.settings(application)

    val apps: StateFlow<List<AppUiModel>> = repository.apps

    private val _screenState = MutableStateFlow<ScreenState>(ScreenState.Loading)
    val screenState: StateFlow<ScreenState> = _screenState.asStateFlow()

    /** Progreso de descarga por packageName, 0f..1f (-1f = total desconocido). */
    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    val installStates: StateFlow<Map<String, InstallState>> = installer.states

    private val _firstRunDone = MutableStateFlow<Boolean?>(null)
    val firstRunDone: StateFlow<Boolean?> = _firstRunDone.asStateFlow()

    private val _firstRunProgress = MutableStateFlow(0f)
    val firstRunProgress: StateFlow<Float> = _firstRunProgress.asStateFlow()

    private val _firstRunCurrentApp = MutableStateFlow("")
    val firstRunCurrentApp: StateFlow<String> = _firstRunCurrentApp.asStateFlow()

    private val _firstRunRunning = MutableStateFlow(false)
    val firstRunRunning: StateFlow<Boolean> = _firstRunRunning.asStateFlow()

    /** Intervalo de revisión elegido en Ajustes (segundos). */
    val pollIntervalSeconds: StateFlow<Long> = settings.pollIntervalSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 45L)

    /** Última comprobación del manifest (millis, 0 = nunca). */
    val lastCheckMillis: StateFlow<Long> = settings.lastCheckMillis
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /** packageNames con descarga/instalación en curso (guarda anti-doble). */
    private val installingPackages = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            _firstRunDone.value = settings.isFirstRunDone()
            refresh()
        }
    }

    /** Recarga el manifest con reintento y backoff exponencial (sin internet). */
    fun refresh() {
        viewModelScope.launch {
            _screenState.value = ScreenState.Loading
            var attempt = 0
            var lastError = ""
            while (attempt < 4) {
                val result = try {
                    repository.refresh()
                } catch (e: Exception) {
                    ManifestResult.Error(e.message ?: "Error desconocido", e)
                }
                when (result) {
                    is ManifestResult.Changed,
                    is ManifestResult.NotModified -> {
                        _screenState.value = ScreenState.Ready
                        return@launch
                    }
                    is ManifestResult.Error -> {
                        lastError = result.message
                        // Si hay cache en memoria, mostrarla aunque falle la red.
                        if (repository.currentManifest() != null) {
                            _screenState.value = ScreenState.Ready
                            return@launch
                        }
                        attempt++
                        if (attempt < 4) delay(1000L * (1 shl attempt))
                    }
                }
            }
            _screenState.value = ScreenState.ErrorNoInternet(
                lastError.ifBlank { "Sin conexión a internet" }
            )
        }
    }

    /** Abre una app instalada. */
    fun openApp(packageName: String) {
        val intent = checker.getLaunchIntent(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        getApplication<Application>().startActivity(intent)
    }

    /**
     * Descarga (con verificación SHA-256) e instala una app del manifest.
     * Guarda anti-doble-instalación: si esa app ya se está descargando o
     * instalando (doble toque, o notificación + toque manual), el toque
     * repetido se ignora en vez de lanzar una segunda descarga sobre el
     * mismo archivo y una segunda sesión de PackageInstaller.
     */
    fun installApp(entry: AppEntry) {
        val currentStatus = installer.stateFor(entry.packageName).status
        val alreadyBusy = currentStatus == InstallStatus.DOWNLOADING ||
            currentStatus == InstallStatus.VERIFYING ||
            currentStatus == InstallStatus.INSTALLING ||
            currentStatus == InstallStatus.WAITING_USER
        if (alreadyBusy || !installingPackages.add(entry.packageName)) return
        viewModelScope.launch {
          try {
            installer.setState(
                entry.packageName,
                InstallState(InstallStatus.DOWNLOADING, 0f, "Descargando ${entry.appName}…")
            )
            val result = downloader.download(
                url = entry.apkUrl,
                packageName = entry.packageName,
                expectedSha256 = entry.sha256,
                onProgress = { downloaded, total ->
                    val progress = if (total > 0) {
                        downloaded.toFloat() / total.toFloat()
                    } else -1f
                    _downloadProgress.value =
                        _downloadProgress.value + (entry.packageName to progress)
                    installer.setState(
                        entry.packageName,
                        InstallState(InstallStatus.DOWNLOADING, progress, "Descargando…")
                    )
                }
            )
            when (result) {
                is DownloadResult.Failed -> {
                    installer.setState(
                        entry.packageName,
                        InstallState(InstallStatus.FAILED, 0f, result.message)
                    )
                }
                is DownloadResult.Success -> {
                    _downloadProgress.value =
                        _downloadProgress.value + (entry.packageName to 1f)
                    installer.setState(
                        entry.packageName,
                        InstallState(InstallStatus.VERIFYING, 1f, "Verificado. Instalando…")
                    )
                    // Silenciosa solo si hay root; si no, PackageInstaller.
                    val silentOk = try {
                        if (SilentInstaller.isRootAvailable()) {
                            SilentInstaller.installSilently(result.file)
                        } else false
                    } catch (e: Exception) {
                        false
                    }
                    if (silentOk) {
                        installer.setState(
                            entry.packageName,
                            InstallState(InstallStatus.SUCCESS, 1f, "Instalado correctamente")
                        )
                        downloader.deleteCachedApk(entry.packageName)
                        delay(500)
                        repository.refreshComparison()
                    } else {
                        installer.install(result.file, entry.packageName)
                        // El resultado final llega vía InstallReceiver; refrescar
                        // la comparación al cabo de unos segundos por si acaso.
                        delay(3000)
                        repository.refreshComparison()
                    }
                }
            }
          } finally {
            installingPackages.remove(entry.packageName)
          }
        }
    }

    /**
     * Primer uso: descarga e instala las apps del manifest que hagan
     * falta, en orden. Se saltan:
     *  - las ya instaladas y al día (INSTALLED_UP_TO_DATE),
     *  - el propio Instalador (reinstalarse a sí mismo mata el proceso
     *    a mitad del primer uso y el ciclo se repetiría al reabrir),
     *  - el Panel Admin (com.stroks.admin es app de teléfono; sigue
     *    visible en la lista para instalarla a mano si se quiere).
     * Si alguna instalación falla o queda esperando confirmación del
     * usuario, NO se marca el primer uso como hecho.
     */
    fun startFirstRun() {
        if (_firstRunRunning.value) return
        viewModelScope.launch {
            _firstRunRunning.value = true
            // Esperar a tener el manifest.
            var waited = 0
            while (repository.currentManifest() == null && waited < 30) {
                delay(500)
                waited++
            }
            val ownPackageName = getApplication<Application>().packageName
            val allModels = repository.apps.value
            val toInstall = allModels.filter { model ->
                model.status != AppStatus.INSTALLED_UP_TO_DATE &&
                    model.entry.packageName != ownPackageName &&
                    model.entry.packageName != "com.stroks.admin"
            }.map { it.entry }
            if (allModels.isEmpty()) {
                _firstRunRunning.value = false
                return@launch
            }
            var anyFailure = false
            var waitingUser = false
            for ((index, entry) in toInstall.withIndex()) {
                _firstRunCurrentApp.value = entry.appName
                when (installAppAndWait(entry)) {
                    InstallStatus.SUCCESS -> Unit
                    InstallStatus.WAITING_USER -> {
                        // La confirmación del sistema está en pantalla y la
                        // arquitectura actual no avisa cuándo se resuelve:
                        // se detiene aquí el primer uso SIN marcarlo hecho y
                        // el resto queda para instalar desde la lista, en
                        // vez de apilar diálogos del sistema uno tras otro.
                        waitingUser = true
                        break
                    }
                    else -> anyFailure = true
                }
                _firstRunProgress.value =
                    (index + 1).toFloat() / toInstall.size.toFloat()
            }
            if (!anyFailure && !waitingUser) {
                settings.setFirstRunDone(true)
                settings.addSeenPackages(allModels.map { it.entry.packageName })
                allModels.forEach {
                    settings.saveSeenVersion(it.entry.packageName, it.entry.versionCode)
                }
                _firstRunDone.value = true
            }
            _firstRunRunning.value = false
            repository.refreshComparison()
        }
    }

    /**
     * Instala una app y espera hasta que su estado sea terminal (o
     * timeout). Devuelve el estado final para que el primer uso sepa si
     * hubo fallo o si quedó esperando confirmación del usuario.
     */
    private suspend fun installAppAndWait(entry: AppEntry): InstallStatus {
        installApp(entry)
        var waited = 0
        while (waited < 120) {
            val state = installer.stateFor(entry.packageName)
            if (state.status == InstallStatus.SUCCESS ||
                state.status == InstallStatus.FAILED ||
                state.status == InstallStatus.WAITING_USER
            ) {
                return state.status
            }
            delay(1000)
            waited++
        }
        // Timeout esperando la instalación: cuenta como fallo del
        // primer uso para no marcarlo como hecho.
        return InstallStatus.FAILED
    }

    /** Guarda el intervalo de revisión elegido en Ajustes. */
    fun setPollIntervalSeconds(seconds: Long) {
        viewModelScope.launch { settings.setPollIntervalSeconds(seconds) }
    }

    /**
     * Restablece el primer uso desde Ajustes: limpia firstRunDone y la
     * app vuelve a la pantalla de primer uso, que instala solo lo que
     * falte (salta las apps al día, el propio Instalador y el Admin).
     */
    fun resetFirstRun() {
        viewModelScope.launch {
            settings.setFirstRunDone(false)
            _firstRunProgress.value = 0f
            _firstRunCurrentApp.value = ""
            _firstRunDone.value = false
        }
    }

    fun markFirstRunSkipped() {
        viewModelScope.launch {
            settings.setFirstRunDone(true)
            _firstRunDone.value = true
        }
    }

    fun isUpdateAvailable(entry: AppEntry): Boolean {
        val installed = checker.getInstalledVersionCode(entry.packageName) ?: return true
        return entry.versionCode > installed
    }

    fun statusLabel(model: AppUiModel): String = when (model.status) {
        AppStatus.INSTALLED_UP_TO_DATE -> "Instalada · v${model.installedVersionName ?: "?"}"
        AppStatus.UPDATE_AVAILABLE ->
            "Instalada v${model.installedVersionName ?: "?"} → disponible v${model.entry.versionName}"
        AppStatus.NEW_APP -> "Nueva · v${model.entry.versionName}"
        AppStatus.NOT_INSTALLED -> "No instalada · v${model.entry.versionName}"
    }
}
