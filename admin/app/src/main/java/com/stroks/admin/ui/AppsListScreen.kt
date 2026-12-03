package com.stroks.admin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.stroks.admin.model.AppEntry
import com.stroks.admin.viewmodel.AdminUiState

@Composable
fun AppsListScreen(
    state: AdminUiState,
    login: String?,
    onRefresh: () -> Unit,
    onUpload: () -> Unit,
    onHistory: () -> Unit,
    onDelete: (AppEntry) -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var toDelete by remember { mutableStateOf<AppEntry?>(null) }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Apps del repo", style = MaterialTheme.typography.headlineSmall)
                Text(login?.let { "Sesión: $it" } ?: "", style = MaterialTheme.typography.bodySmall)
                state.canWrite?.let { canWrite ->
                    if (!canWrite) Text("⚠ Tu token no tiene permiso de escritura (push).", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row {
                IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, contentDescription = "Actualizar") }
                IconButton(onClick = onHistory) { Icon(Icons.Default.History, contentDescription = "Historial") }
                IconButton(onClick = onLogout) { Text("Salir") }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onUpload, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Upload, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Subir APK")
        }
        Spacer(Modifier.height(12.dp))

        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        if (state.loading && state.apps.isEmpty()) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        } else if (state.apps.isEmpty()) {
            Text("Aún no hay apps en el manifest. Sube la primera APK.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.apps, key = { it.packageName }) { app ->
                    AppRow(app = app, onDelete = { toDelete = app })
                }
            }
        }
    }

    toDelete?.let { app ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Eliminar ${app.appName}?") },
            text = { Text("Se borrará ${app.fileName} y su icono del repo y se quitará del manifest.json. Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = { onDelete(app); toDelete = null }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun AppRow(app: AppEntry, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (app.iconUrl.isNotBlank()) {
                AsyncImage(
                    model = app.iconUrl,
                    contentDescription = "Icono de ${app.appName}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(56.dp),
                )
            } else {
                Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(56.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.appName, style = MaterialTheme.typography.titleMedium)
                Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                Text("v${app.versionName} (${app.versionCode})", style = MaterialTheme.typography.bodyMedium)
                Text("Actualizada: ${app.updatedAt}", style = MaterialTheme.typography.bodySmall)
                Text("SHA-256: ${app.sha256.take(16)}…", style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Eliminar ${app.appName}")
            }
        }
    }
}
