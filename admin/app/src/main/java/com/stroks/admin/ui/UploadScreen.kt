package com.stroks.admin.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.stroks.admin.model.AppEntry
import com.stroks.admin.model.UploadTarget
import com.stroks.admin.repository.UploadState
import com.stroks.admin.util.SignatureCheck
import com.stroks.admin.util.SignatureChecker
import com.stroks.admin.viewmodel.UploadUiState

@Composable
fun UploadScreen(
    state: UploadUiState,
    onPickApk: () -> Unit,
    onSetIsUpdate: (Boolean) -> Unit,
    onSelectExisting: (AppEntry) -> Unit,
    onConfirmSignature: () -> Unit,
    onUpload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSignatureDialog by remember { mutableStateOf(false) }
    val info = state.apkInfo
    val signatureBlocked = state.signatureCheck is SignatureCheck.Different && !state.signatureConfirmed

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Text("Subir APK", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))

        OutlinedButton(onClick = onPickApk, modifier = Modifier.fillMaxWidth()) {
            Text(if (info == null) "Seleccionar APK…" else "Elegir otra APK…")
        }
        if (state.parsing) {
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator()
            Text("Leyendo APK…")
        }
        state.error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        if (info != null) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                info.iconBitmap?.let {
                    Image(bitmap = it.asImageBitmap(), contentDescription = "Icono", modifier = Modifier.size(64.dp))
                    Spacer(Modifier.width(12.dp))
                }
                Column {
                    Text(info.appName, style = MaterialTheme.typography.titleLarge)
                    Text(info.packageName, style = MaterialTheme.typography.bodyMedium)
                    Text("v${info.versionName} (${info.versionCode})", style = MaterialTheme.typography.bodyMedium)
                    Text("Tamaño: ${formatSizeMb(info.sizeBytes)} · ${info.fileName}", style = MaterialTheme.typography.bodySmall)
                    Text("SHA-256: ${info.sha256.take(24)}…", style = MaterialTheme.typography.bodySmall)
                    info.signatureSha256?.let { Text("Firma: ${it.take(24)}…", style = MaterialTheme.typography.bodySmall) }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("¿Es actualización de una app existente o app nueva?", style = MaterialTheme.typography.titleMedium)
            // Detección automática
            when (val target = state.target) {
                is UploadTarget.Update -> Text(
                    "Detectado automáticamente: el packageName coincide con «${target.existing.appName}». Se propone actualizarla.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                UploadTarget.NewApp -> Text(
                    "PackageName nuevo: se registrará como app nueva.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                null -> Unit
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = state.isUpdate, onClick = { onSetIsUpdate(true) })
                Text("Actualizar app existente", modifier = Modifier.padding(end = 16.dp))
                RadioButton(selected = !state.isUpdate, onClick = { onSetIsUpdate(false) })
                Text("App nueva")
            }
            if (state.isUpdate) {
                val apps = state.manifest?.apps.orEmpty()
                if (apps.isEmpty()) {
                    Text("No hay apps en el manifest todavía.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Actualizar:", style = MaterialTheme.typography.bodyMedium)
                    apps.forEach { app ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = state.selectedExisting?.packageName == app.packageName,
                                onClick = { onSelectExisting(app) },
                            )
                            Text("${app.appName} (v${app.versionName})")
                        }
                    }
                    if (state.selectedExisting != null && state.selectedExisting.packageName != info.packageName) {
                        Text(
                            "Nota: la APK elegida tiene packageName ${info.packageName}, distinto de ${state.selectedExisting.packageName}. " +
                                "La identidad es el packageName: se actualizará/creará la entrada de ${info.packageName}, no la de la app elegida.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            // Advertencia de firma distinta
            if (state.signatureCheck is SignatureCheck.Different) {
                Spacer(Modifier.height(12.dp))
                Text(
                    SignatureChecker.DIFFERENT_SIGNATURE_WARNING,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!state.signatureConfirmed) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showSignatureDialog = true }) {
                        Text("Entiendo el riesgo, continuar")
                    }
                } else {
                    Text("Confirmado: se subirá aunque la firma sea distinta.", style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(16.dp))
            when (val upload = state.uploadState) {
                is UploadState.Running -> {
                    Text(upload.step)
                    Spacer(Modifier.height(8.dp))
                    // Sin porcentaje inventado: la subida va en un solo
                    // PUT con la APK en base64 y Retrofit no reporta los
                    // bytes enviados, así que la barra es indeterminada
                    // y el paso actual dice en qué punto va.
                    upload.progress?.let {
                        LinearProgressIndicator(progress = { it.fraction }, modifier = Modifier.fillMaxWidth())
                        Text("${it.percent}%")
                    } ?: LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is UploadState.Success -> {
                    Text("✓ Subido: ${upload.entry.appName} v${upload.entry.versionName}. Ya aparece en el cliente.", color = MaterialTheme.colorScheme.primary)
                }
                is UploadState.Error -> Text("Error: ${upload.message}", color = MaterialTheme.colorScheme.error)
                UploadState.Idle -> Unit
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onUpload,
                enabled = !signatureBlocked && state.uploadState !is UploadState.Running,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (state.isUpdate) "Actualizar app" else "Subir como app nueva") }
        }
    }

    if (showSignatureDialog) {
        AlertDialog(
            onDismissRequest = { showSignatureDialog = false },
            title = { Text("Firma distinta") },
            text = { Text(SignatureChecker.DIFFERENT_SIGNATURE_WARNING + "\n\nSi continúas, los usuarios con la versión anterior instalada NO podrán actualizar: tendrán que desinstalar la app y volver a instalarla.") },
            confirmButton = {
                TextButton(onClick = { onConfirmSignature(); showSignatureDialog = false }) { Text("Confirmar y continuar") }
            },
            dismissButton = {
                TextButton(onClick = { showSignatureDialog = false }) { Text("Cancelar") }
            },
        )
    }
}
