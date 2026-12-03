package com.stroks.instalador.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * Primer uso: descarga e instala TODAS las apps del repo automáticamente,
 * mostrando el progreso global y la app que se está instalando ahora.
 * Algunas instalaciones piden confirmación en pantalla (PackageInstaller):
 * en ese caso el usuario confirma con el control y el proceso sigue.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FirstRunScreen(
    viewModel: InstaladorViewModel,
    modifier: Modifier = Modifier
) {
    val progress by viewModel.firstRunProgress.collectAsState()
    val currentApp by viewModel.firstRunCurrentApp.collectAsState()
    val running by viewModel.firstRunRunning.collectAsState()
    val apps by viewModel.apps.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.startFirstRun()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .padding(48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Primera configuración",
            style = MaterialTheme.typography.headlineLarge
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Instalando todas tus apps automáticamente…",
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(modifier = Modifier.height(32.dp))
        TvProgressBar(
            progress = progress,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "${(progress * 100).toInt()} %  ·  ${apps.size} apps en total",
            style = MaterialTheme.typography.bodyMedium
        )
        if (currentApp.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Ahora: $currentApp",
                style = MaterialTheme.typography.bodyLarge
            )
        }
        if (!running && progress >= 1f) {
            Spacer(modifier = Modifier.height(32.dp))
            Text(
                text = "Listo. A partir de ahora recibirás avisos de apps nuevas y actualizaciones.",
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
        TvButton(
            text = "Saltar por ahora",
            onClick = { viewModel.markFirstRunSkipped() }
        )
    }
}
