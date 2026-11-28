package com.comerciopos.app.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.data.repository.AuthAndUserRepository
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.PaperWidth
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.domain.model.ThemeMode
import com.comerciopos.app.sync.SyncEngine
import com.comerciopos.app.sync.SyncUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: StoreSettings = StoreSettings(),
    val syncState: SyncUiState = SyncUiState(),
    val statusMessage: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val authRepository: AuthAndUserRepository,
    private val organizationRepository: OrganizationRepository,
    private val syncEngine: SyncEngine
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsDataStore.settingsFlow,
        syncEngine.syncUiState,
        _statusMessage
    ) { settings, syncState, msg ->
        SettingsUiState(settings = settings, syncState = syncState, statusMessage = msg)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun saveSettings(updated: StoreSettings) {
        viewModelScope.launch {
            settingsDataStore.updateSettings { updated }
            authRepository.logAction("SETTINGS_UPDATED", "SETTINGS", "Actualizó configuración general")
            _statusMessage.value = "Configuración guardada"
        }
    }

    fun applyVertical(
        vertical: BusinessVertical,
        businessName: String,
        extraFieldLabel: String,
        seedCategories: Boolean
    ) {
        viewModelScope.launch {
            organizationRepository.applyBusinessVertical(
                vertical = vertical,
                businessName = businessName,
                customExtraFieldLabel = extraFieldLabel,
                seedDefaultCategories = seedCategories
            ).fold(
                onSuccess = { _statusMessage.value = "Giro comercial actualizado a ${vertical.displayName}" },
                onFailure = { _statusMessage.value = it.message ?: "Error al aplicar giro" }
            )
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            syncEngine.syncNow(manual = true).fold(
                onSuccess = { _statusMessage.value = it },
                onFailure = { _statusMessage.value = it.message ?: "Error al sincronizar" }
            )
        }
    }

    fun updateTheme(mode: ThemeMode) {
        viewModelScope.launch {
            settingsDataStore.updateSettings { it.copy(themeMode = mode) }
        }
    }

    fun updatePaperWidth(width: PaperWidth) {
        viewModelScope.launch {
            settingsDataStore.updateSettings { it.copy(paperWidth = width) }
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }
}
