package com.comerciopos.app.printer

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comerciopos.app.domain.model.PaperWidth

@Composable
fun PrinterScreen(
    state: PrinterUiState,
    viewModel: PrinterViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsResult()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onPermissionsResult()
    }

    LaunchedEffect(Unit) {
        if (state.hasPermissions) {
            viewModel.onPermissionsResult()
        }
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                imageVector = if (state.connectionState is PrinterConnectionState.Connected)
                                    Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = if (state.connectionState is PrinterConnectionState.Connected)
                                    Color(0xFF16A34A) else MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Estado de impresora térmica", fontWeight = FontWeight.Bold)
                                val statusText = when (val cs = state.connectionState) {
                                    is PrinterConnectionState.Connected -> "Conectada a ${cs.deviceName} (${cs.macAddress})"
                                    is PrinterConnectionState.Connecting -> "Conectando a ${cs.deviceName}..."
                                    is PrinterConnectionState.Error -> cs.message
                                    PrinterConnectionState.Disconnected -> "Desconectada"
                                }
                                Text(statusText, style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        if (!state.settings.printerMacAddress.isNullOrBlank()) {
                            Text(
                                text = "Impresora para ${state.activeContext.posTerminalName}: ${state.settings.printerName} (${state.settings.printerMacAddress})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = viewModel::printTestTicket,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null)
                                Spacer(modifier = Modifier.padding(4.dp))
                                Text("Ticket de prueba")
                            }
                            if (state.connectionState is PrinterConnectionState.Connected) {
                                OutlinedButton(onClick = viewModel::disconnect) {
                                    Text("Desconectar")
                                }
                            } else if (!state.settings.printerMacAddress.isNullOrBlank()) {
                                OutlinedButton(onClick = viewModel::reconnectRemembered) {
                                    Text("Reconectar")
                                }
                            }
                        }
                        if (!state.settings.printerMacAddress.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = viewModel::assignCurrentPrinterToTerminal,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Vincular impresora a ${state.activeContext.posTerminalName}")
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Configuración ESC/POS", fontWeight = FontWeight.Bold)
                        Text("Ancho de papel", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaperWidth.entries.forEach { width ->
                                FilterChip(
                                    selected = state.settings.paperWidth == width,
                                    onClick = { viewModel.updatePaperWidth(width) },
                                    label = { Text(width.label) }
                                )
                            }
                        }

                        Text("Densidad de impresión: ${state.settings.printerDensity + 1}/5", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = state.settings.printerDensity.toFloat(),
                            onValueChange = { viewModel.updateDensity(it.toInt()) },
                            valueRange = 0f..4f,
                            steps = 3
                        )

                        Text("Tamaño de letra en ticket", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = state.settings.printerFontScale == 1,
                                onClick = { viewModel.updateFontScale(1) },
                                label = { Text("Normal") }
                            )
                            FilterChip(
                                selected = state.settings.printerFontScale == 2,
                                onClick = { viewModel.updateFontScale(2) },
                                label = { Text("Doble altura") }
                            )
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Dispositivos Bluetooth", fontWeight = FontWeight.Bold)
                        if (!state.hasPermissions) {
                            Text("Se requieren permisos de dispositivos cercanos / Bluetooth para buscar y conectar impresoras.")
                            Button(onClick = { permissionsLauncher.launch(viewModel.requiredPermissions()) }) {
                                Text("Solicitar permisos Bluetooth")
                            }
                        } else if (!state.isBluetoothEnabled) {
                            Text("El Bluetooth del dispositivo está apagado.")
                            Button(onClick = { enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }) {
                                Text("Activar Bluetooth")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { if (state.isScanning) viewModel.stopScan() else viewModel.startScan() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(modifier = Modifier.padding(4.dp))
                                    Text(if (state.isScanning) "Detener búsqueda" else "Buscar impresoras")
                                }
                                if (state.isScanning) {
                                    CircularProgressIndicator(modifier = Modifier.height(24.dp))
                                }
                            }
                        }
                    }
                }
            }

            items(state.devices, key = { it.macAddress }) { device ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(device.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${device.macAddress}${if (device.isBonded) " · Emparejado" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = { viewModel.connectToDevice(device) }) {
                            Text("Conectar")
                        }
                    }
                }
            }
        }
    }
}
