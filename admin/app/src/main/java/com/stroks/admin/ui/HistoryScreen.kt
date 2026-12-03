package com.stroks.admin.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stroks.admin.model.ManifestCommit
import com.stroks.admin.model.VersionHistoryEntry

@Composable
fun HistoryScreen(
    commits: List<ManifestCommit>,
    localHistory: List<VersionHistoryEntry>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text("Historial de versiones", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text("Cambios de manifest.json en GitHub (últimos 20 commits):", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        if (commits.isEmpty()) {
            Text("Sin commits todavía o no se pudieron cargar.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(commits, key = { it.sha }) { commit ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(commit.message, style = MaterialTheme.typography.titleSmall)
                            Text("${commit.date} · ${commit.author}", style = MaterialTheme.typography.bodySmall)
                            Text(commit.sha.take(7), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Subidas desde este admin (local):", style = MaterialTheme.typography.titleMedium)
        if (localHistory.isEmpty()) {
            Text("Aún no hay subidas registradas en este dispositivo.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(localHistory, key = { it.packageName to it.versionCode }) { entry ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("${entry.appName} v${entry.versionName} (${entry.versionCode})", style = MaterialTheme.typography.titleSmall)
                            Text("${entry.packageName} · ${entry.updatedAt}", style = MaterialTheme.typography.bodySmall)
                            Text("SHA-256: ${entry.sha256.take(16)}…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        TextButton(onClick = onBack) { Text("Volver") }
    }
}
