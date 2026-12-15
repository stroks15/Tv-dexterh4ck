package com.stroks.instalador

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.stroks.instalador.di.ServiceLocator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.stroks.instalador.service.BatteryOptimizationHelper
import com.stroks.instalador.service.MonitorService
import com.stroks.instalador.service.MonitorWorker
import com.stroks.instalador.ui.FirstRunScreen
import com.stroks.instalador.ui.HomeScreen
import com.stroks.instalador.ui.InstaladorTheme
import com.stroks.instalador.ui.InstaladorViewModel
import com.stroks.instalador.ui.SettingsScreen

/**
 * Activity principal (leanback + launcher normal).
 * - Arranca el servicio de monitoreo y el worker de respaldo.
 * - Pide permiso de notificaciones (Android 13+) y, si falta,
 *   el permiso de instalar apps desconocidas.
 * - Si llega con EXTRA_PACKAGE_NAME + EXTRA_AUTO_INSTALL (desde una
 *   notificación de app nueva/actualización), instala esa app.
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_AUTO_INSTALL = "auto_install"
    }

    private val viewModel: InstaladorViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Sin permiso solo no se verán las notificaciones; el monitoreo sigue. */ }

    private val installPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* Al volver, MainActivity.onResume revalida el permiso. */ }

    private val batteryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* El usuario decide en el diálogo del sistema. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MonitorService.start(this)
        MonitorWorker.enqueue(this)
        requestNotificationPermission()
        ensureInstallPermission()

        setContent {
            InstaladorTheme {
                val firstRunDone by viewModel.firstRunDone.collectAsState()
                var showSettings by remember { mutableStateOf(false) }
                // Atrás desde Ajustes vuelve a Home, nunca sale de la app
                // ni deja el foco atrapado en la pantalla de ajustes.
                BackHandler(enabled = showSettings) { showSettings = false }
                when {
                    firstRunDone == null -> {
                        // Esperando a DataStore; no mostrar nada aún.
                    }
                    firstRunDone == false -> FirstRunScreen(viewModel = viewModel)
                    showSettings -> SettingsScreen(
                        viewModel = viewModel,
                        onBack = { showSettings = false },
                        onRequestNotificationPermission = {
                            requestNotificationPermission(force = true)
                        },
                        onRequestInstallPermission = { ensureInstallPermission(force = true) },
                        onRequestBatteryExclusion = { requestBatteryExclusion() }
                    )
                    else -> HomeScreen(
                        viewModel = viewModel,
                        onRequestBatteryExclusion = { requestBatteryExclusion() },
                        onOpenSettings = { showSettings = true }
                    )
                }
            }
        }
        handleNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Si el usuario concedió el permiso en Ajustes, el ViewModel ya
        // puede instalar; refrescar la comparación por si algo cambió.
        ServiceLocator.repository(this).refreshComparison()
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return
        if (!intent.getBooleanExtra(EXTRA_AUTO_INSTALL, false)) return
        // Esperar hasta 15 s a que el manifest esté cargado y luego instalar.
        lifecycleScope.launch {
            var waited = 0
            while (waited < 30) {
                val target = viewModel.apps.value
                    .firstOrNull { it.entry.packageName == packageName }
                if (target != null) {
                    viewModel.installApp(target.entry)
                    return@launch
                }
                delay(500)
                waited++
            }
            // Si no apareció, el usuario puede pulsar Instalar en la lista.
        }
    }

    private fun requestNotificationPermission(force: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted || force) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun ensureInstallPermission(force: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (force || !packageManager.canRequestPackageInstalls()) {
                installPermissionLauncher.launch(
                    Intent(this, InstallPermissionActivity::class.java)
                )
            }
        }
    }

    private fun requestBatteryExclusion() {
        if (!BatteryOptimizationHelper.isIgnoringBatteryOptimizations(this)) {
            batteryLauncher.launch(
                BatteryOptimizationHelper.requestIgnoreBatteryOptimizationsIntent(this)
            )
        } else {
            // Ya está excluida: «Revisar» en Ajustes abre la pantalla
            // de batería del sistema por si se quiere comprobar.
            batteryLauncher.launch(
                BatteryOptimizationHelper.openBatterySettingsIntent(this)
            )
        }
    }
}
