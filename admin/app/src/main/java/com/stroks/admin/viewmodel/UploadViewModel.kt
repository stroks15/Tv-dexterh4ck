package com.stroks.admin.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stroks.admin.data.HistoryStore
import com.stroks.admin.model.ApkInfo
import com.stroks.admin.model.AppEntry
import com.stroks.admin.model.ManifestFile
import com.stroks.admin.model.UploadTarget
import com.stroks.admin.model.VersionHistoryEntry
import com.stroks.admin.parser.ApkParser
import com.stroks.admin.repository.GitHubRepository
import com.stroks.admin.repository.UploadState
import com.stroks.admin.repository.nowIsoUtc
import com.stroks.admin.util.SignatureCheck
import com.stroks.admin.util.SignatureChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class UploadUiState(
    val parsing: Boolean = false,
    val apkInfo: ApkInfo? = null,
    val apkFile: File? = null,
    val manifest: ManifestFile? = null,
    /** Detección automática: Update(existing) o NewApp. */
    val target: UploadTarget? = null,
    /** Elección del admin: true = actualizar existente, false = app nueva. */
    val isUpdate: Boolean = false,
    /** Si es update, a qué app existente (por defecto la detectada). */
    val selectedExisting: AppEntry? = null,
    val signatureCheck: SignatureCheck = SignatureCheck.NoPreviousSignature,
    val signatureConfirmed: Boolean = false,
    val uploadState: UploadState = UploadState.Idle,
    val error: String? = null,
)

class UploadViewModel(
    private val parser: ApkParser,
    private val repository: GitHubRepository,
    private val historyStore: HistoryStore,
) : ViewModel() {

    private val _state = MutableStateFlow(UploadUiState())
    val state: StateFlow<UploadUiState> = _state.asStateFlow()

    fun selectApk(uri: Uri, displayName: String?) {
        viewModelScope.launch {
            _state.value = _state.value.copy(parsing = true, error = null)
            val manifest = repository.listApps().getOrNull()
            val result = parser.parse(uri, displayName)
            result.onSuccess { info ->
                val file = parser.copyToTempFile(uri)
                // Re-parsear sobre el archivo temporal ya copiado es innecesario:
                // parse() ya copió; usamos ese archivo. Si parse() devolvió
                // info, el temporal existe en cacheDir con el mismo contenido.
                val target = manifest?.let { parser.detectUpdateOrNew(info, it) }
                val existing = (target as? UploadTarget.Update)?.existing
                _state.value = _state.value.copy(
                    parsing = false,
                    apkInfo = info,
                    apkFile = file,
                    manifest = manifest,
                    target = target,
                    isUpdate = existing != null,
                    selectedExisting = existing,
                    signatureCheck = SignatureChecker.check(info, existing),
                    signatureConfirmed = false,
                    uploadState = UploadState.Idle,
                )
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    parsing = false,
                    error = "No se pudo leer la APK: ${e.message}",
                )
            }
        }
    }

    fun setIsUpdate(isUpdate: Boolean) {
        val current = _state.value
        val existing = if (isUpdate) {
            current.selectedExisting
                ?: (current.target as? UploadTarget.Update)?.existing
                ?: current.manifest?.apps?.firstOrNull()
        } else null
        _state.value = current.copy(
            isUpdate = isUpdate,
            selectedExisting = existing,
            signatureCheck = SignatureChecker.check(current.apkInfo!!, existing),
            signatureConfirmed = false,
        )
    }

    fun setSelectedExisting(entry: AppEntry) {
        val current = _state.value
        _state.value = current.copy(
            selectedExisting = entry,
            signatureCheck = current.apkInfo?.let { SignatureChecker.check(it, entry) }
                ?: SignatureCheck.NoPreviousSignature,
            signatureConfirmed = false,
        )
    }

    fun confirmSignature() {
        _state.value = _state.value.copy(signatureConfirmed = true)
    }

    fun upload(onDone: (AppEntry?) -> Unit = {}) {
        val current = _state.value
        val info = current.apkInfo ?: return
        val file = current.apkFile ?: return
        // Si es update pero el admin eligió otra app existente, el packageName
        // de la APK manda: se actualiza la entrada de ESE packageName. Si el
        // admin eligió una app con distinto packageName, se registra como
        // actualización de la app elegida solo si coincide el packageName;
        // en caso contrario se trata como app nueva con el packageName real.
        val effectiveIsUpdate = current.isUpdate &&
            (current.selectedExisting?.packageName == info.packageName ||
                (current.target as? UploadTarget.Update)?.existing?.packageName == info.packageName)
        viewModelScope.launch {
            _state.value = current.copy(uploadState = UploadState.Running("Subiendo…"))
            repository.uploadApk(file, info, effectiveIsUpdate)
                .onSuccess { entry ->
                    historyStore.record(
                        VersionHistoryEntry(
                            packageName = entry.packageName,
                            appName = entry.appName,
                            versionName = entry.versionName,
                            versionCode = entry.versionCode,
                            updatedAt = entry.updatedAt,
                            sha256 = entry.sha256,
                        ),
                    )
                    _state.value = _state.value.copy(uploadState = UploadState.Success(entry))
                    onDone(entry)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        uploadState = UploadState.Error(e.message ?: "Error al subir"),
                    )
                    onDone(null)
                }
        }
    }

    fun reset() {
        _state.value.apkFile?.delete()
        _state.value = UploadUiState()
        repository.resetUploadState()
    }

    override fun onCleared() {
        _state.value.apkFile?.delete()
        super.onCleared()
    }
}
