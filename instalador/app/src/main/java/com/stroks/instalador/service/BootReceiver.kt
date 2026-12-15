package com.stroks.instalador.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * Arranque al encender el equipo (BOOT_COMPLETED), tras actualizar la
 * propia app (MY_PACKAGE_REPLACED) y arranque rápido (QUICKBOOT_POWERON):
 *  - arranca MonitorService en primer plano,
 *  - encola el WorkManager periódico,
 *  - programa una alarma de respaldo con AlarmManager.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val ALARM_REQUEST_CODE = 9001
        private const val ALARM_INTERVAL_MILLIS = 15 * 60 * 1000L

        /** Alarma inexacta de respaldo que despierta al servicio. */
        fun scheduleAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, BootReceiver::class.java).apply {
                action = ACTION_ALARM_WAKEUP
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PendingIntent.FLAG_IMMUTABLE
                } else 0
            val pendingIntent = PendingIntent.getBroadcast(
                context, ALARM_REQUEST_CODE, intent, flags
            )
            val triggerAt = SystemClock.elapsedRealtime() + ALARM_INTERVAL_MILLIS
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                } else {
                    alarmManager.setExact(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                }
            } catch (e: SecurityException) {
                // Sin permiso de alarma exacta: usar alarma inexacta.
                alarmManager.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        }

        const val ACTION_ALARM_WAKEUP = "com.stroks.instalador.ALARM_WAKEUP"
    }

    override fun onReceive(context: Context, intent: Intent) {
        try {
            MonitorService.start(context)
        } catch (e: IllegalStateException) {
            // Android 12+ puede prohibir el foreground service desde
            // segundo plano: no crashear y seguir con los respaldos.
        }
        MonitorWorker.enqueue(context)
        scheduleAlarm(context)
    }
}
