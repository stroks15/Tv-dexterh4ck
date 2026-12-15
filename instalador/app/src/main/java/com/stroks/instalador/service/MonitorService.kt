package com.stroks.instalador.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.stroks.instalador.R
import com.stroks.instalador.data.ManifestResult
import com.stroks.instalador.di.ServiceLocator
import com.stroks.instalador.model.AppStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano que NUNCA debe cerrarse:
 * - START_STICKY: el sistema lo recrea si lo mata.
 * - BOOT_COMPLETED (BootReceiver) lo arranca al encender el equipo.
 * - WorkManager (MonitorWorker) + AlarmManager lo respaldan.
 * - La exclusión de optimización de batería reduce que el sistema lo pare.
 *
 * Bucle: consulta el manifest cada 45 s por defecto (configurable
 * en Ajustes: 30 s, 45 s, 1 min o 5 min, guardado en DataStore). Con ETag, un 304 no descarga nada. Al detectar una app
 * nueva o una actualización que aún no se ha notificado, emite una
 * notificación instantánea de alta prioridad.
 */
class MonitorService : Service() {

    companion object {
        const val ACTION_START = "com.stroks.instalador.action.START"
        const val ACTION_STOP = "com.stroks.instalador.action.STOP"

        /**
         * Arranca el servicio sin crashear si Android no lo permite.
         * Desde Android 12 (API 31) arrancar un foreground service desde
         * segundo plano lanza ForegroundServiceStartNotAllowedException,
         * que hereda de IllegalStateException; capturar la genérica
         * mantiene compatibilidad con minSdk 21. Si no se puede arrancar
         * ahora, WorkManager/AlarmManager y la próxima apertura de la
         * app lo reintentan.
         */
        fun start(context: Context) {
            val intent = Intent(context, MonitorService::class.java).apply {
                action = ACTION_START
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (API 31+) u
                // otro IllegalStateException de arranque: no crashear.
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pollingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        startPolling()
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = NotificationHelper.foregroundNotification(
            this,
            getString(R.string.monitor_running)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.NOTIFICATION_ID_FOREGROUND,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NotificationHelper.NOTIFICATION_ID_FOREGROUND, notification)
        }
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            // Primera comprobación inmediata al arrancar.
            checkOnce()
            while (isActive) {
                val intervalSeconds = try {
                    ServiceLocator.settings(this@MonitorService)
                        .pollIntervalSeconds.first()
                } catch (e: Exception) {
                    45L
                }
                val intervalMillis = intervalSeconds.coerceIn(30L, 300L) * 1000L
                delay(intervalMillis)
                checkOnce()
            }
        }
    }

    private suspend fun checkOnce() {
        val context = this@MonitorService
        val repository = ServiceLocator.repository(context)
        val settings = ServiceLocator.settings(context)
        val result = try {
            repository.refresh()
        } catch (e: Exception) {
            ManifestResult.Error(e.message ?: "Error en el monitoreo", e)
        }
        if (result is ManifestResult.Error) {
            // Sin internet: no notificar, el siguiente ciclo reintenta.
            return
        }
        // Solo notificar cambios reales respecto a lo ya visto.
        val seenPackages = settings.getSeenPackages()
        val seenVersions = settings.getSeenVersions()
        val firstRunDone = try {
            settings.isFirstRunDone()
        } catch (e: Exception) {
            false
        }
        for (app in repository.apps.value) {
            val entry = app.entry
            val previouslySeenVersion = seenVersions[entry.packageName]
            val isNewPackage = entry.packageName !in seenPackages
            val isNewVersion = previouslySeenVersion != null &&
                entry.versionCode > previouslySeenVersion
            // En primer uso no notificar: FirstRunScreen instala todo.
            if (!firstRunDone) continue
            // Solo notificar si hay algo que instalar/actualizar de verdad.
            val actionable = when (app.status) {
                AppStatus.NEW_APP -> isNewPackage
                AppStatus.UPDATE_AVAILABLE -> isNewVersion || isNewPackage
                AppStatus.INSTALLED_UP_TO_DATE -> false
                AppStatus.NOT_INSTALLED -> isNewPackage
            }
            if (actionable) {
                NotificationHelper.notifyNewOrUpdate(
                    context,
                    entry,
                    isUpdate = app.status == AppStatus.UPDATE_AVAILABLE
                )
            }
            settings.addSeenPackage(entry.packageName)
            settings.saveSeenVersion(entry.packageName, entry.versionCode)
        }
    }

    override fun onDestroy() {
        pollingJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
