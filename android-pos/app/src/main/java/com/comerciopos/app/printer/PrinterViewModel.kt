package com.comerciopos.app.printer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.PaperWidth
import com.comerciopos.app.domain.model.StoreSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PrinterUiState(
    val connectionState: PrinterConnectionState = PrinterConnectionState.Disconnected,
    val devices: List<DiscoveredPrinterDevice> = emptyList(),
    val isScanning: Boolean = false,
    val settings: StoreSettings = StoreSettings(),
    val activeContext: ActivePosContext = ActivePosContext(),
    val hasPermissions: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class PrinterViewModel @Inject constructor(
    private val printerManager: BluetoothPrinterManager,
    private val settingsDataStore: SettingsDataStore,
    private val organizationRepository: OrganizationRepository,
    private val activeContextHolder: ActiveContextHolder
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _permissionRefreshTick = MutableStateFlow(0)

    val uiState: StateFlow<PrinterUiState> = combine(
        printerManager.connectionState,
        printerManager.discoveredDevices,
        printerManager.isScanning,
        settingsDataStore.settingsFlow,
        activeContextHolder.activeContext,
        _statusMessage,
        _errorMessage,
        _permissionRefreshTick
    ) { arr ->
        val conn = arr[0] as PrinterConnectionState
        @Suppress("UNCHECKED_CAST")
        val devices = arr[1] as List<DiscoveredPrinterDevice>
        val scanning = arr[2] as Boolean
        val settings = arr[3] as StoreSettings
        val ctx = arr[4] as ActivePosContext
        val statusMsg = arr[5] as String?
        val errMsg = arr[6] as String?

        PrinterUiState(
            connectionState = conn,
            devices = devices,
            isScanning = scanning,
            settings = settings,
            activeContext = ctx,
            hasPermissions = printerManager.hasAllPermissions(),
            isBluetoothEnabled = printerManager.isBluetoothEnabled(),
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PrinterUiState()
    )

    fun requiredPermissions(): Array<String> = printerManager.requiredPermissions()

    fun onPermissionsResult() {
        _permissionRefreshTick.value++
        if (printerManager.hasAllPermissions()) {
            printerManager.refreshBondedDevices()
        }
    }

    fun startScan() {
        printerManager.startDiscovery().onFailure { err ->
            _errorMessage.value = err.message ?: "No se pudo buscar dispositivos"
        }
    }

    fun stopScan() {
        printerManager.stopDiscovery()
    }

    fun connectToDevice(device: DiscoveredPrinterDevice) {
        viewModelScope.launch {
            printerManager.connect(device.macAddress, device.name).fold(
                onSuccess = {
                    val ctx = activeContextHolder.current
                    organizationRepository.assignPrinterToTerminal(ctx.posTerminalId, device.name, device.macAddress)
                    _statusMessage.value = "Conectado a ${device.name} y asignado a ${ctx.posTerminalName}"
                },
                onFailure = { _errorMessage.value = it.message ?: "Error de conexión" }
            )
        }
    }

    fun assignCurrentPrinterToTerminal() {
        val settings = uiState.value.settings
        val mac = settings.printerMacAddress
        val name = settings.printerName
        if (mac.isNullOrBlank() || name.isNullOrBlank()) {
            _errorMessage.value = "Primero conecta una impresora Bluetooth"
            return
        }
        viewModelScope.launch {
            val ctx = activeContextHolder.current
            organizationRepository.assignPrinterToTerminal(ctx.posTerminalId, name, mac).fold(
                onSuccess = { _statusMessage.value = "Impresora asignada a ${ctx.posTerminalName}" },
                onFailure = { _errorMessage.value = it.message ?: "Error al asignar impresora" }
            )
        }
    }

    fun reconnectRemembered() {
        viewModelScope.launch {
            printerManager.reconnectRememberedIfNeeded().fold(
                onSuccess = { _statusMessage.value = "Impresora reconectada" },
                onFailure = { _errorMessage.value = it.message ?: "No se pudo reconectar" }
            )
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            printerManager.disconnect()
            _statusMessage.value = "Impresora desconectada"
        }
    }

    fun printTestTicket() {
        viewModelScope.launch {
            printerManager.printTestTicket().fold(
                onSuccess = { _statusMessage.value = "Ticket de prueba enviado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al imprimir ticket de prueba" }
            )
        }
    }

    fun updatePaperWidth(width: PaperWidth) {
        viewModelScope.launch {
            settingsDataStore.updateSettings { it.copy(paperWidth = width) }
        }
    }

    fun updateDensity(density: Int) {
        viewModelScope.launch {
            settingsDataStore.updateSettings { it.copy(printerDensity = density) }
        }
    }

    fun updateFontScale(scale: Int) {
        viewModelScope.launch {
            settingsDataStore.updateSettings { it.copy(printerFontScale = scale) }
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
