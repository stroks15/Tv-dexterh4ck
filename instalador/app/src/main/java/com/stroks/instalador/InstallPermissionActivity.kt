package com.stroks.instalador

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.stroks.instalador.ui.InstaladorTheme
import com.stroks.instalador.ui.TvButton

/**
 * Pantalla que guía al usuario para conceder "Instalar apps desconocidas"
 * (REQUEST_INSTALL_PACKAGES, Android 8+). Sin este permiso, PackageInstaller
 * no puede instalar nada. Al volver de Ajustes, la actividad termina con
 * RESULT_OK si ya está concedido.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
class InstallPermissionActivity : ComponentActivity() {

    private var granted by mutableStateOf(false)

    private val settingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        checkPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkPermission()
        setContent {
            InstaladorTheme {
                Column(
                    modifier = Modifier.fillMaxSize().padding(48.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = getString(R.string.install_permission_title),
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = getString(R.string.install_permission_body),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    TvButton(
                        text = getString(R.string.open_settings),
                        onClick = { openSettings() }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    TvButton(
                        text = getString(R.string.action_close),
                        onClick = { finish() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        checkPermission()
    }

    private fun checkPermission() {
        granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }
        if (granted) {
            setResult(RESULT_OK)
            finish()
        }
    }

    private fun openSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:$packageName")
        }
        settingsLauncher.launch(intent)
    }
}
