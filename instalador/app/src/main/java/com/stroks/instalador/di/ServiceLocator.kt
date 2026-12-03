package com.stroks.instalador.di

import android.content.Context
import com.stroks.instalador.data.Downloader
import com.stroks.instalador.data.InstalledAppsChecker
import com.stroks.instalador.data.ManifestRepository
import com.stroks.instalador.data.SettingsStore
import com.stroks.instalador.install.Installer

/**
 * Localizador de servicios sencillo (sin framework de DI) para que el
 * servicio, el worker, el receiver y la UI compartan las mismas instancias.
 */
object ServiceLocator {

    @Volatile
    private var repository: ManifestRepository? = null

    @Volatile
    private var installer: Installer? = null

    @Volatile
    private var downloader: Downloader? = null

    @Volatile
    private var settings: SettingsStore? = null

    @Volatile
    private var checker: InstalledAppsChecker? = null

    fun repository(context: Context): ManifestRepository {
        return repository ?: synchronized(this) {
            repository ?: ManifestRepository(context.applicationContext).also { repository = it }
        }
    }

    fun installer(context: Context): Installer {
        return installer ?: synchronized(this) {
            installer ?: Installer(context.applicationContext).also { installer = it }
        }
    }

    fun downloader(context: Context): Downloader {
        return downloader ?: synchronized(this) {
            downloader ?: Downloader(context.applicationContext).also { downloader = it }
        }
    }

    fun settings(context: Context): SettingsStore {
        return settings ?: synchronized(this) {
            settings ?: SettingsStore(context.applicationContext).also { settings = it }
        }
    }

    fun checker(context: Context): InstalledAppsChecker {
        return checker ?: synchronized(this) {
            checker ?: InstalledAppsChecker(context.applicationContext)
                .also { checker = it }
        }
    }
}
