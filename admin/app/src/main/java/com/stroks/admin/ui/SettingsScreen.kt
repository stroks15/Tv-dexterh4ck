package com.stroks.admin.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stroks.admin.api.GITHUB_BRANCH
import com.stroks.admin.api.GITHUB_OWNER
import com.stroks.admin.api.GITHUB_REPO

/**
 * Ajustes del Panel Admin: sesión de GitHub, almacén configurado,
 * estado del token (nunca se muestra el token) y cerrar sesión con
 * confirmación.
 */
@Composable
fun SettingsScreen(
    login: String?,
    canWrite: Boolean?,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var confirmLogout by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Sesión de GitHub", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    login?.let { "Usuario conectado: $it" }
                        ?: "Usuario conectado: no disponible",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Token guardado de forma cifrada en este teléfono. " +
                        "Nunca se muestra en pantalla.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    when (canWrite) {
                        true -> "Permiso de escritura en el almacén: sí"
                        false -> "Permiso de escritura en el almacén: no. " +
                            "El token no puede subir ni borrar apps."
                        null -> "Permiso de escritura en el almacén: sin comprobar"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (canWrite == false) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Almacén de apps", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Repositorio: $GITHUB_OWNER/$GITHUB_REPO",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Rama: $GITHUB_BRANCH",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Las APK se suben a apks/, los iconos a icons/ y la " +
                        "lista vive en manifest.json.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Aplicación", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Panel Admin " + appVersionLabel(context),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(24.dp))

        Button(
            onClick = { confirmLogout = true },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Cerrar sesión")
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("¿Cerrar sesión?") },
            text = {
                Text(
                    "Se borrará el token guardado en este teléfono y " +
                        "tendrás que iniciar sesión otra vez para subir o " +
                        "borrar apps. Las apps del almacén no se tocan."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLogout = false
                        onLogout()
                    }
                ) {
                    Text("Cerrar sesión", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) {
                    Text("Cancelar")
                }
            },
        )
    }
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
        ""
    }
}
