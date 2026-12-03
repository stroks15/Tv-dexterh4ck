package com.stroks.instalador.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.stroks.instalador.MainActivity
import com.stroks.instalador.R
import com.stroks.instalador.model.AppEntry

object NotificationHelper {

    const val CHANNEL_MONITOR = "instalador_monitor"
    const val CHANNEL_ALERTS = "instalador_alerts"
    const val NOTIFICATION_ID_FOREGROUND = 1001
    const val NOTIFICATION_ID_BASE_ALERT = 2000

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val monitor = NotificationChannel(
            CHANNEL_MONITOR,
            context.getString(R.string.channel_monitor_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_monitor_desc)
            setShowBadge(false)
        }
        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            context.getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alerts_desc)
            setShowBadge(true)
        }
        manager.createNotificationChannel(monitor)
        manager.createNotificationChannel(alerts)
    }

    /** Notificación persistente del servicio en primer plano. */
    fun foregroundNotification(context: Context, statusText: String): Notification {
        createChannels(context)
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PendingIntent.FLAG_IMMUTABLE
                } else 0
        )
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    /**
     * Notificación INSTANTÁNEA de alta prioridad cuando aparece una app
     * nueva o una actualización, con acción Instalar/Actualizar que abre
     * MainActivity con el packageName como extra.
     */
    fun notifyNewOrUpdate(context: Context, entry: AppEntry, isUpdate: Boolean) {
        createChannels(context)
        val actionLabel = if (isUpdate) {
            context.getString(R.string.action_update)
        } else {
            context.getString(R.string.action_install)
        }
        val title = if (isUpdate) {
            context.getString(R.string.notify_update_title, entry.appName, entry.versionName)
        } else {
            context.getString(R.string.notify_new_title, entry.appName)
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_PACKAGE_NAME, entry.packageName)
            putExtra(MainActivity.EXTRA_AUTO_INSTALL, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, entry.packageName.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PendingIntent.FLAG_IMMUTABLE
                } else 0
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setContentTitle(title)
            .setContentText(
                context.getString(R.string.notify_body, entry.appName, entry.versionName)
            )
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .addAction(0, actionLabel, pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val id = NOTIFICATION_ID_BASE_ALERT + (entry.packageName.hashCode() and 0x7fffffff) % 1000
        manager.notify(id, notification)
    }
}
