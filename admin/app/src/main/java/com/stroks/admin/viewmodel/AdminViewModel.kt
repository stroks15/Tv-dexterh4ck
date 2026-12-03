package com.stroks.admin.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stroks.admin.auth.AuthManager
import com.stroks.admin.data.HistoryStore
import com.stroks.admin.model.AppEntry
import com.stroks.admin.model.ManifestCommit
import com.stroks.admin.model.ManifestFile
import com.stroks.admin.model.VersionHistoryEntry
import com.stroks.admin.repository.GitHubRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AdminUiState(
    val loading: Boolean = false,
    val apps: List<AppEntry> = emptyList(),
    val error: String? = null,
    val message: String? = null,
    val canWrite: Boolean? = null,
    val commits: List<ManifestCommit> = emptyList(),
    val localHistory: List<VersionHistoryEntry> = emptyList(),
)

class AdminViewModel(
    private val repository: GitHubRepository,
    private val authManager: AuthManager,
    private val historyStore: HistoryStore,
) : ViewModel() {

    private val _state = MutableStateFlow(AdminUiState(loading = true))
    val state: StateFlow<AdminUiState> = _state.asStateFlow()

    val localHistory: StateFlow<List<VersionHistoryEntry>> =
        historyStore.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refresh()
        viewModelScope.launch {
            localHistory.collect { list ->
                _state.value = _state.value.copy(localHistory = list)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            repository.listApps()
                .onSuccess { manifest ->
                    _state.value = _state.value.copy(loading = false, apps = manifest.apps)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, error = e.message ?: "Error al cargar las apps")
                }
            repository.checkWriteAccess()
                .onSuccess { canWrite -> _state.value = _state.value.copy(canWrite = canWrite) }
        }
    }

    fun loadCommits() {
        viewModelScope.launch {
            repository.getManifestCommits()
                .onSuccess { commits -> _state.value = _state.value.copy(commits = commits) }
                .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
        }
    }

    fun deleteApp(entry: AppEntry, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true)
            repository.deleteApp(entry)
                .onSuccess {
                    _state.value = _state.value.copy(loading = false, message = "Eliminada: ${entry.appName}")
                    refresh()
                    onDone(true)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, error = e.message ?: "No se pudo eliminar")
                    onDone(false)
                }
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }

    fun logout() = authManager.logout()
}
