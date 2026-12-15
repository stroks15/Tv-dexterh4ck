package com.stroks.instalador.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.stroks.instalador.service.BatteryOptimizationHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Opciones de intervalo de revisión: segundos -> etiqueta legible. */
private val POLL_INTERVAL_OPTIONS = listOf(
    30L to "30 s",
    45L to "45 s",
    60L to "1 min",
    300L to "5 min"
)

/**
 * Pantalla de Ajustes del Instalador, navegable con D-pad:
 *  - intervalo de revisión del manifest (guardado en SettingsStore y
 *    usado por MonitorService en cada ciclo),
 *  - estado de los tres permisos con botón para conceder cada uno,
 *  - última comprobación y versión de la app,
 *  - restablecer el primer uso.
 * Foco inicial en «Volver» para que siempre haya una salida visible;
 * también se vuelve con el botón Atrás del control (BackHandler en
 * MainActivity).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: InstaladorViewModel,
    onBack: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onRequestBatteryExclusion: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pollIntervalSeconds by viewModel.pollIntervalSeconds.collectAsState()
    val lastCheckMillis by viewModel.lastCheckMillis.collectAsState()

    // Releer permisos al volver de los ajustes del sistema.
    var resumeTick by remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }

    val notificationsGranted = remember(resumeTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            // Antes de Android 13 no hace falta pedirlo.
            true
        }
    }
    val installGranted = remember(resumeTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }
    val batteryExcluded = remember(resumeTick) {
        BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
    }

    val backFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { backFocusRequester.requestFocus() }
    }

    var confirmReset by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .padding(48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            TvButton(
                text = "Volver",
                onClick = onBack,
                modifier = Modifier.focusRequester(backFocusRequester)
            )
            Text(text = "Ajustes", style = MaterialTheme.typography.headlineLarge)
        }
        Spacer(modifier = Modifier.height(24.dp))

        TvLazyColumn(
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                SettingsSection(title = "Intervalo de revisión") {
                    Text(
                        text = "Cada cuánto se busca si hay apps nuevas o " +
                            "actualizaciones. Ahora: cada " +
                            pollIntervalLabel(pollIntervalSeconds) + ".",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        POLL_INTERVAL_OPTIONS.forEach { (seconds, label) ->
                            val selected = seconds == pollIntervalSeconds
                            TvButton(
                                text = if (selected) "✓ $label" else label,
                                onClick = { viewModel.setPollIntervalSeconds(seconds) }
                            )
                        }
                    }
                }
            }

            item {
                SettingsSection(title = "Permisos") {
                    PermissionRow(
                        name = "Notificaciones",
                        granted = notificationsGranted,
                        grantedText = "Concedido",
                        missingText = "Sin conceder: no verás avisos de apps nuevas",
                        onRequest = onRequestNotificationPermission
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    PermissionRow(
                        name = "Instalar apps desconocidas",
                        granted = installGranted,
                        grantedText = "Concedido",
                        missingText = "Sin conceder: no se podrán instalar apps",
                        onRequest = onRequestInstallPermission
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    PermissionRow(
                        name = "Batería sin optimizar",
                        granted = batteryExcluded,
                        grantedText = "Sin optimizar: el monitoreo no se detiene",
                        missingText = "Optimizada: el sistema puede detener el monitoreo",
                        onRequest = onRequestBatteryExclusion
                    )
                }
            }

            item {
                SettingsSection(title = "Información") {
                    Text(
                        text = "Última comprobación: " +
                            formatLastCheck(lastCheckMillis),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Versión de la app: " + appVersionLabel(context),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            item {
                SettingsSection(title = "Primer uso") {
                    Text(
                        text = "Vuelve a la pantalla inicial que instala " +
                            "automáticamente las apps que falten. Las que ya " +
                            "están al día no se reinstalan.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TvButton(
                        text = if (confirmReset) {
                            "¿Seguro? Pulsa de nuevo para restablecer"
                        } else {
                            "Restablecer primer uso"
                        },
                        onClick = {
                            if (confirmReset) {
                                viewModel.resetFirstRun()
                            } else {
                                confirmReset = true
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .padding(20.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PermissionRow(
    name: String,
    granted: Boolean,
    grantedText: String,
    missingText: String,
    onRequest: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (granted) "✓ $grantedText" else missingText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (granted) AccentGreen else AccentOrange
            )
        }
        Spacer(modifier = Modifier.width(24.dp))
        TvButton(
            text = if (granted) "Revisar" else "Conceder",
            onClick = onRequest
        )
    }
}

private fun pollIntervalLabel(seconds: Long): String =
    POLL_INTERVAL_OPTIONS.firstOrNull { it.first == seconds }?.second
        ?: "$seconds s"

private fun formatLastCheck(millis: Long): String {
    if (millis <= 0L) return "todavía no se ha comprobado"
    val format = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("es", "MX"))
    return format.format(Date(millis))
}

private fun appVersionLabel(context: android.content.Context): String {
    return try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        "v${info.versionName ?: "?"} ($code)"
    } catch (e: Exception) {
        "desconocida"
    }
}
