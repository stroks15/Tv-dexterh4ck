package com.stroks.instalador.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.items
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.stroks.instalador.data.AppUiModel
import com.stroks.instalador.install.InstallStatus
import com.stroks.instalador.model.AppStatus

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: InstaladorViewModel,
    onRequestBatteryExclusion: () -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Foco inicial al abrir: primer botón de la fila superior, para que
    // el D-pad tenga un punto de partida visible sin buscar el foco.
    val initialFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { initialFocusRequester.requestFocus() }
    }
    val apps by viewModel.apps.collectAsState()
    val screenState by viewModel.screenState.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val installStates by viewModel.installStates.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .padding(48.dp)
    ) {
        Text(
            text = "Instalador",
            style = MaterialTheme.typography.headlineLarge
        )
        Text(
            text = "Tus apps se mantienen actualizadas automáticamente",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvButton(
                text = "Actualizar lista",
                onClick = { viewModel.refresh() },
                modifier = Modifier.focusRequester(initialFocusRequester)
            )
            TvButton(text = "Batería: no optimizar", onClick = onRequestBatteryExclusion)
            TvButton(text = "Ajustes", onClick = onOpenSettings)
        }
        Spacer(modifier = Modifier.height(24.dp))

        when (val state = screenState) {
            is ScreenState.Loading -> {
                Text(text = "Cargando apps…", style = MaterialTheme.typography.bodyLarge)
                Spacer(modifier = Modifier.height(16.dp))
                TvProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
            }
            is ScreenState.ErrorNoInternet -> {
                Text(
                    text = "Sin conexión a internet",
                    style = MaterialTheme.typography.titleLarge,
                    color = AccentRed
                )
                Text(text = state.message, style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(16.dp))
                TvButton(text = "Reintentar", onClick = { viewModel.refresh() })
            }
            is ScreenState.Ready -> {
                if (apps.isEmpty()) {
                    Text(
                        text = "No hay apps en el repositorio todavía.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                } else {
                    TvLazyColumn(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(apps, key = { it.entry.packageName }) { model ->
                            AppRow(
                                model = model,
                                progress = downloadProgress[model.entry.packageName],
                                installStatus = installStates[model.entry.packageName]?.status
                                    ?: InstallStatus.IDLE,
                                installMessage = installStates[model.entry.packageName]?.message
                                    ?: "",
                                statusLabel = viewModel.statusLabel(model),
                                onInstall = { viewModel.installApp(model.entry) },
                                onOpen = { viewModel.openApp(model.entry.packageName) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AppRow(
    model: AppUiModel,
    progress: Float?,
    installStatus: InstallStatus,
    installMessage: String,
    statusLabel: String,
    onInstall: () -> Unit,
    onOpen: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val entry = model.entry
    val badgeText = when (model.status) {
        AppStatus.NEW_APP -> "NUEVA"
        AppStatus.UPDATE_AVAILABLE -> "ACTUALIZACIÓN"
        AppStatus.INSTALLED_UP_TO_DATE -> null
        AppStatus.NOT_INSTALLED -> "NUEVA"
    }
    val badgeColor = when (model.status) {
        AppStatus.NEW_APP, AppStatus.NOT_INSTALLED -> AccentGreen
        AppStatus.UPDATE_AVAILABLE -> AccentOrange
        AppStatus.INSTALLED_UP_TO_DATE -> Color.Transparent
    }
    val isBusy = installStatus == InstallStatus.DOWNLOADING ||
        installStatus == InstallStatus.VERIFYING ||
        installStatus == InstallStatus.INSTALLING ||
        installStatus == InstallStatus.WAITING_USER

    // La fila completa es enfocable y pulsable con el control: al
    // recibir foco (ella o su botón) se marca con borde y escala, y
    // OK ejecuta la acción principal (instalar/actualizar/abrir).
    val rowInteractionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .tvFocusable(isFocused)
            .onFocusChanged { isFocused = it.hasFocus }
            .clickable(
                interactionSource = rowInteractionSource,
                indication = null
            ) {
                when (model.status) {
                    AppStatus.INSTALLED_UP_TO_DATE -> onOpen()
                    else -> if (!isBusy) onInstall()
                }
            }
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            var iconFailed by remember(entry.iconUrl) { mutableStateOf(false) }
            if (entry.iconUrl.isNotBlank() && !iconFailed) {
                // Placeholder SurfaceMuted mientras carga; si la carga
                // falla, se muestra el fallback con la inicial de abajo.
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceMuted),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = entry.appName.take(1).uppercase(),
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextSecondary
                    )
                    AsyncImage(
                        model = entry.iconUrl,
                        contentDescription = entry.appName,
                        contentScale = ContentScale.Fit,
                        onError = { iconFailed = true },
                        modifier = Modifier.size(96.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceMuted),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = entry.appName.take(1).uppercase(),
                        style = MaterialTheme.typography.headlineLarge
                    )
                }
            }
            Spacer(modifier = Modifier.width(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = entry.appName, style = MaterialTheme.typography.titleLarge)
                    if (badgeText != null) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeColor)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = Color.Black,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = statusLabel, style = MaterialTheme.typography.bodyMedium)
                if (installMessage.isNotBlank() && installStatus != InstallStatus.IDLE) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = installMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (installStatus == InstallStatus.FAILED) AccentRed else TextSecondary
                    )
                }
                if (isBusy && progress != null && progress >= 0f) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TvProgressBar(progress = progress, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "${(progress * 100).toInt()} %",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else if (isBusy) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TvProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(modifier = Modifier.width(24.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when (model.status) {
                    AppStatus.INSTALLED_UP_TO_DATE -> {
                        TvButton(text = "Abrir", onClick = onOpen)
                    }
                    AppStatus.UPDATE_AVAILABLE -> {
                        TvButton(
                            text = if (isBusy) "Actualizando…" else "Actualizar",
                            onClick = onInstall,
                            enabled = !isBusy
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TvButton(text = "Abrir", onClick = onOpen)
                    }
                    AppStatus.NEW_APP, AppStatus.NOT_INSTALLED -> {
                        TvButton(
                            text = if (isBusy) "Instalando…" else "Instalar",
                            onClick = onInstall,
                            enabled = !isBusy
                        )
                    }
                }
            }
        }
    }
}
