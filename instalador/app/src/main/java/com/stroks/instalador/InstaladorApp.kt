package com.stroks.instalador

import android.app.Application
import com.stroks.instalador.service.MonitorService
import com.stroks.instalador.service.MonitorWorker
import com.stroks.instalador.service.NotificationHelper

class InstaladorApp : Application() {

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        // Arrancar el monitoreo persistente y su respaldo de WorkManager
        // nada más abrir la app (BootReceiver lo hace al encender el equipo).
        try {
            MonitorService.start(this)
        } catch (e: IllegalStateException) {
            // Android 12+ puede prohibir arrancar el foreground service
            // si el proceso nació en segundo plano (WorkManager/receiver):
            // no crashear; el worker periódico lo reintentará.
        }
        MonitorWorker.enqueue(this)
    }
}
