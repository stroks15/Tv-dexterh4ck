package com.stroks.instalador.install

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

enum class InstallStatus {
    IDLE, DOWNLOADING, VERIFYING, INSTALLING, WAITING_USER, SUCCESS, FAILED
}

data class InstallState(
    val status: InstallStatus = InstallStatus.IDLE,
    val progress: Float = 0f,
    val message: String = ""
)

/**
 * Instalación con PackageInstaller (API 21+).
 * Requiere REQUEST_INSTALL_PACKAGES; en Android 8+ el usuario debe haber
 * concedido "instalar apps desconocidas" para este instalador.
 * El resultado llega a [InstallReceiver] y se refleja en [states].
 */
class Installer(private val context: Context) {

    private val _states = MutableStateFlow<Map<String, InstallState>>(emptyMap())
    val states: StateFlow<Map<String, InstallState>> = _states.asStateFlow()

    /** packageName -> sessionId, para correlacionar el callback del receiver. */
    private val sessionToPackage = mutableMapOf<Int, String>()

    fun setState(packageName: String, state: InstallState) {
        _states.value = _states.value + (packageName to state)
    }

    fun stateFor(packageName: String): InstallState =
        _states.value[packageName] ?: InstallState()

    fun packageForSession(sessionId: Int): String? = sessionToPackage[sessionId]

    fun clearState(packageName: String) {
        _states.value = _states.value - packageName
    }

    /** ¿Puede este instalador instalar apps desconocidas? (API 26+). */
    fun canRequestInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    /** Instala [apkFile] para [packageName] con PackageInstaller. */
    suspend fun install(apkFile: File, packageName: String): Boolean =
        withContext(Dispatchers.IO) {
            setState(packageName, InstallState(InstallStatus.INSTALLING, 0f, "Instalando…"))
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            )
            var sessionId = -1
            var session: PackageInstaller.Session? = null
            try {
                sessionId = packageInstaller.createSession(params)
                sessionToPackage[sessionId] = packageName
                session = packageInstaller.openSession(sessionId)
                FileInputStream(apkFile).use { input ->
                    session.openWrite(packageName, 0, apkFile.length()).use { output ->
                        val buffer = ByteArray(8192)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                        }
                        session.fsync(output)
                    }
                }
                val resultIntent = Intent(context, InstallReceiver::class.java).apply {
                    action = InstallReceiver.ACTION_INSTALL_RESULT
                    putExtra(InstallReceiver.EXTRA_SESSION_ID, sessionId)
                    putExtra(InstallReceiver.EXTRA_PACKAGE_NAME, packageName)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context, sessionId, resultIntent, flags
                )
                session.commit(pendingIntent.intentSender)
                true
            } catch (e: Exception) {
                sessionToPackage.remove(sessionId)
                try {
                    if (sessionId >= 0) packageInstaller.abandonSession(sessionId)
                } catch (ignored: Exception) {
                }
                setState(
                    packageName,
                    InstallState(InstallStatus.FAILED, 0f, "Error al instalar: ${e.message}")
                )
                false
            } finally {
                try {
                    session?.close()
                } catch (ignored: Exception) {
                }
            }
        }
}
