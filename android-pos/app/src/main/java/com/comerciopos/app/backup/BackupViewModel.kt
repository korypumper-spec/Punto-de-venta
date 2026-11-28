package com.comerciopos.app.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.BackupScope
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.domain.model.UserAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BackupUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val selectedScope: BackupScope = BackupScope.FULL_COMPANY,
    val settings: StoreSettings = StoreSettings(),
    val canExport: Boolean = false,
    val canImport: Boolean = false,
    val isBusy: Boolean = false,
    val pendingPreview: BackupPreviewSummary? = null,
    val pendingEncryptedUri: Uri? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupManager: BackupManager,
    activeContextHolder: ActiveContextHolder,
    settingsDataStore: SettingsDataStore,
    sessionManager: SessionManager
) : ViewModel() {

    private val _selectedScope = MutableStateFlow(BackupScope.FULL_COMPANY)
    private val _isBusy = MutableStateFlow(false)
    private val _pendingPreview = MutableStateFlow<BackupPreviewSummary?>(null)
    private val _pendingEncryptedUri = MutableStateFlow<Uri?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<BackupUiState> = combine(
        activeContextHolder.activeContext,
        _selectedScope,
        settingsDataStore.settingsFlow,
        sessionManager.currentUser,
        _isBusy,
        _pendingPreview,
        _pendingEncryptedUri,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val ctx = arr[0] as ActivePosContext
        val scope = arr[1] as BackupScope
        val settings = arr[2] as StoreSettings
        val user = arr[3] as UserAccount?
        val busy = arr[4] as Boolean
        val preview = arr[5] as BackupPreviewSummary?
        val encUri = arr[6] as Uri?
        val statusMsg = arr[7] as String?
        val errMsg = arr[8] as String?

        BackupUiState(
            activeContext = ctx,
            selectedScope = scope,
            settings = settings,
            canExport = user?.hasPermission(PosPermission.EXPORT_BACKUPS) == true,
            canImport = user?.hasPermission(PosPermission.IMPORT_BACKUPS) == true,
            isBusy = busy,
            pendingPreview = preview,
            pendingEncryptedUri = encUri,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BackupUiState()
    )

    fun selectScope(scope: BackupScope) {
        _selectedScope.value = scope
    }

    fun exportJson(uri: Uri) {
        val scope = _selectedScope.value
        viewModelScope.launch {
            _isBusy.value = true
            backupManager.exportJsonToUri(uri, scope).fold(
                onSuccess = { _statusMessage.value = "Respaldo JSON (${scope.label}) exportado correctamente" },
                onFailure = { _errorMessage.value = it.message ?: "Error al exportar JSON" }
            )
            _isBusy.value = false
        }
    }

    fun exportCsvBundle(uri: Uri) {
        val scope = _selectedScope.value
        viewModelScope.launch {
            _isBusy.value = true
            backupManager.exportCsvBundleToUri(uri, scope).fold(
                onSuccess = { _statusMessage.value = "Tablas CSV (${scope.label}) exportadas correctamente" },
                onFailure = { _errorMessage.value = it.message ?: "Error al exportar CSV" }
            )
            _isBusy.value = false
        }
    }

    fun exportFullZip(uri: Uri, password: String?) {
        val scope = _selectedScope.value
        viewModelScope.launch {
            _isBusy.value = true
            val chars = password?.takeIf { it.isNotBlank() }?.toCharArray()
            backupManager.exportFullZipToUri(uri, chars, scope).fold(
                onSuccess = { _statusMessage.value = "Respaldo ZIP (${scope.label}) generado correctamente" },
                onFailure = { _errorMessage.value = it.message ?: "Error al generar respaldo ZIP" }
            )
            _isBusy.value = false
        }
    }

    fun inspectBackupFile(uri: Uri, password: String? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            val chars = password?.takeIf { it.isNotBlank() }?.toCharArray()
            backupManager.inspectBackupUri(uri, chars).fold(
                onSuccess = { preview ->
                    _pendingEncryptedUri.value = null
                    _pendingPreview.value = preview
                },
                onFailure = { err ->
                    if (err is EncryptedBackupNeedsPasswordException) {
                        _pendingEncryptedUri.value = uri
                    } else {
                        _pendingEncryptedUri.value = null
                        _errorMessage.value = err.message ?: "Archivo de respaldo inválido o dañado"
                    }
                }
            )
            _isBusy.value = false
        }
    }

    fun confirmRestore(mode: RestoreMode, selectiveOptions: SelectiveRestoreOptions) {
        val preview = _pendingPreview.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            backupManager.restoreFromPreview(preview, mode, selectiveOptions).fold(
                onSuccess = {
                    _pendingPreview.value = null
                    _statusMessage.value = "Información restaurada correctamente (se creó respaldo previo automático)"
                },
                onFailure = { err ->
                    _errorMessage.value = "Restauración revertida: ${err.message}"
                }
            )
            _isBusy.value = false
        }
    }

    fun dismissPreview() {
        _pendingPreview.value = null
    }

    fun dismissEncryptedPrompt() {
        _pendingEncryptedUri.value = null
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
