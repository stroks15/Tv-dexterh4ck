package com.stroks.instalador.install

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import com.stroks.instalador.di.ServiceLocator

/**
 * Recibe el resultado de PackageInstaller.commit().
 * - STATUS_PENDING_USER_ACTION: hay que lanzar el intent de confirmación
 *   para que el usuario acepte la instalación (pantalla del sistema).
 * - STATUS_SUCCESS / STATUS_FAILURE*: actualiza el estado visible en la UI.
 */
class InstallReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_INSTALL_RESULT = "com.stroks.instalador.INSTALL_RESULT"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_PACKAGE_NAME = "package_name"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return
        val sessionId = intent.getIntExtra(EXTRA_SESSION_ID, -1)
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME)
            ?: ServiceLocator.installer(context).packageForSession(sessionId)
            ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        val installer = ServiceLocator.installer(context)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                installer.setState(
                    packageName,
                    InstallState(InstallStatus.WAITING_USER, 0f, "Confirma la instalación en pantalla")
                )
                val confirmIntent = intent.getParcelableExtra<Intent>(
                    Intent.EXTRA_INTENT
                )
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirmIntent)
                    } catch (e: Exception) {
                        installer.setState(
                            packageName,
                            InstallState(InstallStatus.FAILED, 0f, "No se pudo mostrar la confirmación")
                        )
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                installer.setState(
                    packageName,
                    InstallState(InstallStatus.SUCCESS, 1f, "Instalado correctamente")
                )
                ServiceLocator.downloader(context).deleteCachedApk(packageName)
            }
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?: "Error desconocido (código $status)"
                installer.setState(
                    packageName,
                    InstallState(InstallStatus.FAILED, 0f, "Instalación fallida: $message")
                )
            }
        }
    }
}
