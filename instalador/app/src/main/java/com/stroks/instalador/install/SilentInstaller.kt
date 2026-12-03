package com.stroks.instalador.install

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Instalación silenciosa OPCIONAL, solo si el equipo lo permite.
 *
 * - Root: si existe el binario `su`, ejecuta `pm install -r <apk>`.
 * - ADB / shell: en equipos con depuración, `pm install` desde shell
 *   (uid shell) también puede instalar sin confirmación; este instalador
 *   no lo fuerza: solo usa root cuando está disponible.
 *
 * Si no hay root, devuelve false y el llamador debe usar [Installer]
 * (PackageInstaller con confirmación del usuario). Nunca rompe el flujo
 * normal: la instalación estándar siempre funciona sin root.
 */
object SilentInstaller {

    /** true si hay un binario `su` accesible. */
    fun isRootAvailable(): Boolean {
        val paths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su",
            "/system/sd/xbin/su", "/data/local/xbin/su", "/data/local/bin/su",
            "/su/bin/su"
        )
        if (paths.any { File(it).exists() }) return true
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("which", "su"))
            val found = process.inputStream.bufferedReader().readLine()?.isNotBlank() == true
            process.waitFor()
            found
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Instala silenciosamente con root. Devuelve true solo si
     * `pm install` termina con código 0 y la salida contiene "Success".
     */
    suspend fun installSilently(apkFile: File): Boolean = withContext(Dispatchers.IO) {
        if (!isRootAvailable()) return@withContext false
        try {
            val process = Runtime.getRuntime().exec(
                arrayOf("su", "-c", "pm install -r \"${apkFile.absolutePath}\"")
            )
            val output = process.inputStream.bufferedReader().readText() +
                process.errorStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            exitCode == 0 && output.contains("Success", ignoreCase = true)
        } catch (e: Exception) {
            false
        }
    }

    /** Nota para documentar en la UI/ajustes: cómo habilitarlo vía ADB. */
    const val ADB_NOTE: String =
        "En equipos con ADB, la instalación silenciosa también es posible " +
            "concediendo el permiso de instalación por shell, pero el método " +
            "recomendado y compatible es PackageInstaller (con confirmación) " +
            "o root con `pm install -r <apk>`."
}
