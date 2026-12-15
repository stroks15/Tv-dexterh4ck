package com.stroks.admin

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stroks.admin.api.GitHubApi
import com.stroks.admin.auth.AuthManager
import com.stroks.admin.data.HistoryStore
import com.stroks.admin.parser.ApkParser
import com.stroks.admin.repository.GitHubRepository
import com.stroks.admin.ui.AppsListScreen
import com.stroks.admin.ui.HistoryScreen
import com.stroks.admin.ui.LoginScreen
import com.stroks.admin.ui.PanelAdminTheme
import com.stroks.admin.ui.SettingsScreen
import com.stroks.admin.ui.UploadScreen
import com.stroks.admin.viewmodel.AdminViewModel
import com.stroks.admin.viewmodel.UploadViewModel
import kotlinx.coroutines.launch

sealed class Screen {
    object List : Screen()
    object Upload : Screen()
    object History : Screen()
    object Settings : Screen()
}

class MainActivity : ComponentActivity() {

    private lateinit var authManager: AuthManager
    private lateinit var repository: GitHubRepository
    private lateinit var historyStore: HistoryStore
    private lateinit var apkParser: ApkParser

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authManager = AuthManager(applicationContext)
        repository = GitHubRepository(GitHubApi.create { authManager.getToken() })
        historyStore = HistoryStore(applicationContext)
        apkParser = ApkParser(applicationContext)

        // Sin petición de notificaciones: la app no envía avisos propios
        // y el permiso ya no está declarado en el manifest.

        setContent {
            PanelAdminTheme {
                Surface(Modifier.fillMaxSize()) {
                    AdminApp(
                        authManager = authManager,
                        onQueryDisplayName = { uri -> queryDisplayName(uri) },
                        adminViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                AdminViewModel(repository, authManager, historyStore) as T
                        }),
                        uploadViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                UploadViewModel(apkParser, repository, historyStore) as T
                        }),
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminApp(
    authManager: AuthManager,
    onQueryDisplayName: (Uri) -> String?,
    adminViewModel: AdminViewModel,
    uploadViewModel: UploadViewModel,
) {
    val isLoggedIn by authManager.isLoggedIn.collectAsState()
    val login by authManager.login.collectAsState()
    val adminState by adminViewModel.state.collectAsState()
    val uploadState by uploadViewModel.state.collectAsState()
    var screen by remember { mutableStateOf<Screen>(Screen.List) }
    val scope = rememberCoroutineScope()

    if (!isLoggedIn) {
        LoginScreen(
            authManager = authManager,
            onLoginPat = { token, done ->
                scope.launch {
                    val api = GitHubApi.create { authManager.getToken() }
                    done(authManager.loginWithPat(token, api))
                    if (authManager.isLoggedIn.value) adminViewModel.refresh()
                }
            },
            onRequestDeviceCode = { onCode ->
                scope.launch {
                    authManager.requestDeviceCode()
                        .onSuccess { dc ->
                            onCode(dc)
                            // Polling en segundo plano hasta autorizar.
                            authManager.pollDeviceToken(dc.device_code, dc.interval)
                                .onSuccess { token ->
                                    val api = GitHubApi.create { token }
                                    val user = runCatching { api.getUser() }.getOrNull()
                                        ?.takeIf { it.isSuccessful }?.body()?.login
                                    authManager.saveToken(token, user)
                                    adminViewModel.refresh()
                                }
                        }
                        .onFailure { /* El error se muestra en LoginScreen vía callback: sin token no hay login */ }
                }
            },
        )
        return
    }

    // Atrás vuelve a Lista desde cualquier otra pestaña; solo desde
    // Lista el botón Atrás sale de la app.
    BackHandler(enabled = screen != Screen.List) { screen = Screen.List }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = screen == Screen.List,
                    onClick = { screen = Screen.List },
                    icon = { Icon(Icons.Default.Apps, contentDescription = "Lista") },
                    label = { Text("Lista") }
                )
                NavigationBarItem(
                    selected = screen == Screen.Upload,
                    onClick = {
                        if (screen != Screen.Upload) uploadViewModel.reset()
                        screen = Screen.Upload
                    },
                    icon = { Icon(Icons.Default.Upload, contentDescription = "Subir") },
                    label = { Text("Subir") }
                )
                NavigationBarItem(
                    selected = screen == Screen.History,
                    onClick = {
                        adminViewModel.loadCommits()
                        screen = Screen.History
                    },
                    icon = { Icon(Icons.Default.History, contentDescription = "Historial") },
                    label = { Text("Historial") }
                )
                NavigationBarItem(
                    selected = screen == Screen.Settings,
                    onClick = { screen = Screen.Settings },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Ajustes") },
                    label = { Text("Ajustes") }
                )
            }
        }
    ) { padding ->
    when (screen) {
        Screen.List -> AppsListScreen(
            state = adminState,
            login = login,
            onRefresh = { adminViewModel.refresh() },
            onDelete = { adminViewModel.deleteApp(it) },
            modifier = Modifier.padding(padding),
        )
        Screen.History -> HistoryScreen(
            commits = adminState.commits,
            localHistory = adminState.localHistory,
            modifier = Modifier.padding(padding),
        )
        Screen.Settings -> SettingsScreen(
            login = login,
            canWrite = adminState.canWrite,
            onLogout = {
                adminViewModel.logout()
                screen = Screen.List
            },
            modifier = Modifier.padding(padding),
        )
        Screen.Upload -> {
            val pickApk = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    val displayName = onQueryDisplayName(uri)
                    uploadViewModel.selectApk(uri, displayName)
                }
            }
            UploadScreen(
                state = uploadState,
                onPickApk = { pickApk.launch(arrayOf("application/vnd.android.package-archive")) },
                onSetIsUpdate = { uploadViewModel.setIsUpdate(it) },
                onSelectExisting = { uploadViewModel.setSelectedExisting(it) },
                onConfirmSignature = { uploadViewModel.confirmSignature() },
                onUpload = { uploadViewModel.upload { adminViewModel.refresh() } },
                modifier = Modifier.padding(padding),
            )
        }
    }
    }
}

private fun MainActivity.queryDisplayName(uri: Uri): String? {
    return contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
    }
}
