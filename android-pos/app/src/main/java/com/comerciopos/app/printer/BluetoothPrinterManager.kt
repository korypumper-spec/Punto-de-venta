package com.comerciopos.app.printer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.CashShiftEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class DiscoveredPrinterDevice(
    val name: String,
    val macAddress: String,
    val isBonded: Boolean
)

sealed interface PrinterConnectionState {
    data object Disconnected : PrinterConnectionState
    data class Connecting(val deviceName: String, val macAddress: String) : PrinterConnectionState
    data class Connected(val deviceName: String, val macAddress: String) : PrinterConnectionState
    data class Error(val message: String) : PrinterConnectionState
}

@Singleton
class BluetoothPrinterManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsDataStore: SettingsDataStore
) {
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val ioMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeSocket: BluetoothSocket? = null
    private var receiverRegistered = false

    private val _connectionState = MutableStateFlow<PrinterConnectionState>(PrinterConnectionState.Disconnected)
    val connectionState: StateFlow<PrinterConnectionState> = _connectionState.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredPrinterDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredPrinterDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null && hasConnectPermission()) {
                        val name = device.name ?: "Impresora Bluetooth"
                        val entry = DiscoveredPrinterDevice(
                            name = name,
                            macAddress = device.address,
                            isBonded = device.bondState == BluetoothDevice.BOND_BONDED
                        )
                        val current = _discoveredDevices.value.toMutableList()
                        if (current.none { it.macAddress == entry.macAddress }) {
                            current.add(entry)
                            _discoveredDevices.value = current
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
            }
        }
    }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(
                android.Manifest.permission.BLUETOOTH,
                android.Manifest.permission.BLUETOOTH_ADMIN,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
    }

    fun hasAllPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        if (!hasConnectPermission()) return
        val bonded = bluetoothAdapter?.bondedDevices.orEmpty().map {
            DiscoveredPrinterDevice(
                name = it.name ?: "Dispositivo Emparejado",
                macAddress = it.address,
                isBonded = true
            )
        }
        val merged = (bonded + _discoveredDevices.value)
            .distinctBy { it.macAddress }
            .sortedByDescending { it.isBonded }
        _discoveredDevices.value = merged
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(): Result<Unit> {
        val adapter = bluetoothAdapter
            ?: return Result.failure(IllegalStateException("Este dispositivo no cuenta con adaptador Bluetooth"))
        if (!hasAllPermissions()) {
            return Result.failure(SecurityException("Faltan permisos de Bluetooth"))
        }
        if (!adapter.isEnabled) {
            return Result.failure(IllegalStateException("Activa el Bluetooth en tu dispositivo"))
        }

        refreshBondedDevices()
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            context.registerReceiver(discoveryReceiver, filter)
            receiverRegistered = true
        }

        if (adapter.isDiscovering) {
            adapter.cancelDiscovery()
        }
        val started = adapter.startDiscovery()
        _isScanning.value = started
        return if (started) Result.success(Unit)
        else Result.failure(IOException("No se pudo iniciar la búsqueda de dispositivos Bluetooth"))
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        if (hasConnectPermission()) {
            bluetoothAdapter?.cancelDiscovery()
        }
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(macAddress: String, displayName: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                val adapter = bluetoothAdapter
                    ?: return@withLock Result.failure(IllegalStateException("Sin adaptador Bluetooth"))
                if (!hasConnectPermission()) {
                    return@withLock Result.failure(SecurityException("Sin permiso BLUETOOTH_CONNECT"))
                }
                if (!adapter.isEnabled) {
                    return@withLock Result.failure(IllegalStateException("El Bluetooth está apagado"))
                }

                stopDiscovery()
                closeSocketQuietly()

                val device = try {
                    adapter.getRemoteDevice(macAddress)
                } catch (_: IllegalArgumentException) {
                    _connectionState.value = PrinterConnectionState.Error("Dirección MAC inválida")
                    return@withLock Result.failure(IllegalArgumentException("Dirección MAC inválida"))
                }

                val resolvedName = displayName ?: device.name ?: "Impresora ESC/POS"
                _connectionState.value = PrinterConnectionState.Connecting(resolvedName, macAddress)

                if (device.bondState == BluetoothDevice.BOND_NONE) {
                    device.createBond()
                }

                val socket = createSppSocket(device)
                return@withLock try {
                    socket.connect()
                    activeSocket = socket
                    settingsDataStore.saveSelectedPrinter(resolvedName, macAddress)
                    _connectionState.value = PrinterConnectionState.Connected(resolvedName, macAddress)
                    Result.success(Unit)
                } catch (ex: Exception) {
                    closeSocketQuietly()
                    val msg = "No se pudo conectar con $resolvedName: ${ex.message ?: "Error de enlace"}"
                    _connectionState.value = PrinterConnectionState.Error(msg)
                    Result.failure(IOException(msg, ex))
                }
            }
        }

    suspend fun reconnectRememberedIfNeeded(): Result<Unit> {
        val current = _connectionState.value
        if (current is PrinterConnectionState.Connected && activeSocket?.isConnected == true) {
            return Result.success(Unit)
        }
        val settings = settingsDataStore.getCurrent()
        val mac = settings.printerMacAddress
            ?: return Result.failure(IllegalStateException("No hay impresora predeterminada configurada"))
        return connect(mac, settings.printerName)
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            closeSocketQuietly()
            _connectionState.value = PrinterConnectionState.Disconnected
        }
    }

    suspend fun printTestTicket(): Result<Unit> {
        val settings = settingsDataStore.getCurrent()
        val payload = EscPosCommandBuilder.buildTestTicket(settings)
        return sendBytes(payload)
    }

    suspend fun printSaleTicket(saleWithItems: SaleWithItems, isReprint: Boolean = false): Result<Unit> {
        val settings = settingsDataStore.getCurrent()
        val logoBitmap = settings.logoUri?.let { uriStr ->
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
        val payload = EscPosCommandBuilder.buildSaleTicket(
            saleWithItems = saleWithItems,
            settings = settings,
            logoBitmap = logoBitmap,
            isReprint = isReprint
        )
        return sendBytes(payload)
    }

    suspend fun printCashCutTicket(
        shift: CashShiftEntity,
        branchName: String? = null,
        terminalName: String? = null
    ): Result<Unit> {
        val settings = settingsDataStore.getCurrent()
        val payload = EscPosCommandBuilder.buildCashCutTicket(shift, settings, branchName, terminalName)
        return sendBytes(payload)
    }

    suspend fun sendBytes(bytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        if (activeSocket == null || activeSocket?.isConnected != true) {
            val reconnect = reconnectRememberedIfNeeded()
            if (reconnect.isFailure) return@withContext reconnect
        }

        ioMutex.withLock {
            val socket = activeSocket
            if (socket == null || !socket.isConnected) {
                _connectionState.value = PrinterConnectionState.Disconnected
                return@withLock Result.failure(IOException("Impresora desconectada"))
            }
            return@withLock try {
                val outStream = socket.outputStream
                var offset = 0
                val chunkSize = 512
                while (offset < bytes.size) {
                    val count = minOf(chunkSize, bytes.size - offset)
                    outStream.write(bytes, offset, count)
                    offset += count
                }
                outStream.flush()
                Result.success(Unit)
            } catch (ex: Exception) {
                closeSocketQuietly()
                _connectionState.value = PrinterConnectionState.Error("Error al transmitir ticket: ${ex.message}")
                Result.failure(IOException("Error de transmisión ESC/POS", ex))
            }
        }
    }

    fun tryAutoReconnectInBackground() {
        scope.launch {
            if (hasConnectPermission() && isBluetoothEnabled()) {
                reconnectRememberedIfNeeded()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createSppSocket(device: BluetoothDevice): BluetoothSocket {
        return try {
            device.createRfcommSocketToServiceRecord(SPP_UUID)
        } catch (_: Exception) {
            val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
            method.invoke(device, 1) as BluetoothSocket
        }
    }

    private fun closeSocketQuietly() {
        try {
            activeSocket?.close()
        } catch (_: Exception) {
        } finally {
            activeSocket = null
        }
    }

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FD")
    }
}
