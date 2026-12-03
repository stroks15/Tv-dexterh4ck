package com.stroks.instalador.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build

/**
 * Consulta lo instalado en el equipo vía PackageManager.
 * versionCode es Long en API 28+ (longVersionCode) e Int antes.
 */
class InstalledAppsChecker(private val context: Context) {

    fun getInstalledVersionCode(packageName: String): Long? {
        return try {
            val info = getPackageInfo(packageName) ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun getInstalledVersionName(packageName: String): String? {
        return try {
            getPackageInfo(packageName)?.versionName
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun isInstalled(packageName: String): Boolean = getInstalledVersionCode(packageName) != null

    fun getPackageInfo(packageName: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /** Intent para abrir una app instalada, o null si no está instalada. */
    fun getLaunchIntent(packageName: String) =
        context.packageManager.getLaunchIntentForPackage(packageName)
}
