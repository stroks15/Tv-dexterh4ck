package com.stroks.admin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.stroks.admin.auth.AuthManager

@Composable
fun LoginScreen(
    authManager: AuthManager,
    onLoginPat: (String, (Result<String>) -> Unit) -> Unit,
    onRequestDeviceCode: ((AuthManager.DeviceCodeResponse) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deviceCode by remember { mutableStateOf<AuthManager.DeviceCodeResponse?>(null) }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Panel Admin", style = MaterialTheme.typography.headlineMedium)
        Text("stroks15 / Apk-instalacion", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))

        Text("Opción 1 — Personal Access Token", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Crea uno en GitHub: Settings → Developer settings → " +
                "Personal access tokens → Tokens (classic) → scope «repo».",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it; error = null },
            label = { Text("Personal Access Token") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                busy = true
                onLoginPat(token) { result ->
                    busy = false
                    result.onFailure { error = it.message }
                }
            },
            enabled = token.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Entrar con token") }


        // OAuth Device Flow solo si hay un Client ID real configurado:
        // con el placeholder el botón no puede funcionar y solo confunde.
        // El código del flujo se conserva en AuthManager.
        if (!AuthManager.DEVICE_FLOW_CLIENT_ID.contains("PLACEHOLDER")) {
            Spacer(Modifier.height(32.dp))
            Text("Opción 2 — OAuth Device Flow", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "Te dará un código para autorizar en github.com/device. " +
                    "Requiere configurar el Client ID de una OAuth App (ver README).",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { onRequestDeviceCode { deviceCode = it } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Autorizar con GitHub (código)") }

            deviceCode?.let { dc ->
                Spacer(Modifier.height(16.dp))
                Text("Abre github.com/device e introduce:", style = MaterialTheme.typography.bodyMedium)
                Text(dc.user_code, style = MaterialTheme.typography.headlineMedium)
                Text("Esperando autorización…", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (busy) {
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator()
        }
        error?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
    }
}
