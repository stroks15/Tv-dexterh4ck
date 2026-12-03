package com.stroks.instalador.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.stroks.instalador.data.ManifestResult
import com.stroks.instalador.di.ServiceLocator
import java.util.concurrent.TimeUnit

/**
 * Respaldo de WorkManager: si el servicio en primer plano muere y el
 * sistema no lo recrea, este worker periódico (mínimo 15 min que impone
 * Android) comprueba el manifest y vuelve a arrancar el servicio.
 */
class MonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val UNIQUE_WORK_NAME = "monitor_manifest_work"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<MonitorWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    override suspend fun doWork(): Result {
        return try {
            // Asegurar que el servicio en primer plano esté vivo.
            MonitorService.start(applicationContext)
            val result = ServiceLocator.repository(applicationContext).refresh()
            if (result is ManifestResult.Error) Result.retry() else Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
