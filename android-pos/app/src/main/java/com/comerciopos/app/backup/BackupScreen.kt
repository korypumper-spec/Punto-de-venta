package com.comerciopos.app.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.comerciopos.app.domain.model.BackupScope
import com.comerciopos.app.ui.components.formatDateTime

@Composable
fun BackupScreen(
    state: BackupUiState,
    viewModel: BackupViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var encryptZip by remember(state.settings.encryptBackupsByDefault) {
        mutableStateOf(state.settings.encryptBackupsByDefault)
    }
    var zipPassword by remember { mutableStateOf("") }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportJson(it) } }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let { viewModel.exportCsvBundle(it) } }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> uri?.let { viewModel.exportFullZip(it, if (encryptZip) zipPassword else null) } }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.inspectBackupFile(it) } }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    state.pendingEncryptedUri?.let { encUri ->
        var pwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = viewModel::dismissEncryptedPrompt,
            title = { Text("Respaldo protegido con contraseña") },
            text = {
                OutlinedTextField(
                    value = pwd,
                    onValueChange = { pwd = it },
                    label = { Text("Ingresa la contraseña del respaldo") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.inspectBackupFile(encUri, pwd) },
                    enabled = pwd.isNotEmpty()
                ) { Text("Desbloquear") }
            },
            dismissButton = {
                OutlinedButton(onClick = viewModel::dismissEncryptedPrompt) { Text("Cancelar") }
            }
        )
    }

    state.pendingPreview?.let { preview ->
        var restoreMode by remember { mutableStateOf(RestoreMode.FULL) }
        var restoreCatalog by remember { mutableStateOf(true) }
        var restoreCustomers by remember { mutableStateOf(true) }
        var restoreSettings by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = viewModel::dismissPreview,
            title = { Text("Resumen del respaldo a restaurar", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Fecha: ${formatDateTime(preview.metadata.createdAtEpochMillis)}")
                    Text("Alcance: ${preview.metadata.scope.label}${preview.metadata.branchName?.let { " · $it" }.orEmpty()}")
                    Text("Creado por: ${preview.metadata.createdByUsername} · Formato v${preview.metadata.formatVersion}")
                    Text("Sucursales: ${preview.branchCount} · Cajas: ${preview.terminalCount} · Traspasos: ${preview.transferCount}")
                    Text("Productos: ${preview.productCount} · Categorías: ${preview.categoryCount}")
                    Text("Ventas: ${preview.saleCount} · Cortes: ${preview.cashShiftCount}")
                    Text("Clientes: ${preview.customerCount} · Proveedores: ${preview.supplierCount} · Usuarios: ${preview.userCount}")
                    Text("Antes de restaurar se creará un respaldo automático de seguridad.", style = MaterialTheme.typography.bodySmall)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = restoreMode == RestoreMode.FULL,
                            onClick = { restoreMode = RestoreMode.FULL },
                            label = { Text("Completa") }
                        )
                        FilterChip(
                            selected = restoreMode == RestoreMode.SELECTIVE_MERGE,
                            onClick = { restoreMode = RestoreMode.SELECTIVE_MERGE },
                            label = { Text("Selectiva sin duplicar") }
                        )
                    }

                    if (restoreMode == RestoreMode.SELECTIVE_MERGE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreCatalog, onCheckedChange = { restoreCatalog = it })
                            Text("Catálogo y productos")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreCustomers, onCheckedChange = { restoreCustomers = it })
                            Text("Clientes y proveedores")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restoreSettings, onCheckedChange = { restoreSettings = it })
                            Text("Configuración del negocio")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.confirmRestore(
                            mode = restoreMode,
                            selectiveOptions = SelectiveRestoreOptions(
                                restoreCatalog = restoreCatalog,
                                restoreCustomersAndSuppliers = restoreCustomers,
                                restoreSettings = restoreSettings
                            )
                        )
                    }
                ) { Text("Confirmar restauración") }
            },
            dismissButton = {
                OutlinedButton(onClick = viewModel::dismissPreview) { Text("Cancelar") }
            }
        )
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.isBusy) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            if (state.canExport) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Exportar respaldo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Alcance del respaldo (${state.activeContext.branchName} · ${state.activeContext.posTerminalName}):",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(BackupScope.entries) { scope ->
                                    FilterChip(
                                        selected = state.selectedScope == scope,
                                        onClick = { viewModel.selectScope(scope) },
                                        label = { Text(scope.label) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Cifrar respaldo completo ZIP con contraseña")
                                Switch(checked = encryptZip, onCheckedChange = { encryptZip = it })
                            }
                            if (encryptZip) {
                                OutlinedTextField(
                                    value = zipPassword,
                                    onValueChange = { zipPassword = it },
                                    label = { Text("Contraseña de cifrado AES-256") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Button(
                                onClick = {
                                    val ext = if (encryptZip) "cpos" else "zip"
                                    exportZipLauncher.launch("respaldo_comerciopos_${state.selectedScope.name.lowercase()}_${System.currentTimeMillis()}.$ext")
                                },
                                enabled = !state.isBusy && (!encryptZip || zipPassword.length >= 4),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Exportar respaldo completo ZIP")
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { exportJsonLauncher.launch("respaldo_comerciopos_${System.currentTimeMillis()}.json") },
                                    enabled = !state.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Exportar JSON")
                                }
                                OutlinedButton(
                                    onClick = { exportCsvLauncher.launch("tablas_csv_comerciopos_${System.currentTimeMillis()}.zip") },
                                    enabled = !state.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Exportar CSV")
                                }
                            }
                        }
                    }
                }
            }

            if (state.canImport) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Importar y restaurar respaldo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Antes de restaurar se valida la integridad SHA-256, el aislamiento multiempresa, se muestra un resumen previo y se genera un respaldo de seguridad automático.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = { importBackupLauncher.launch(arrayOf("*/*")) },
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Seleccionar archivo de respaldo (.zip / .json / .cpos)")
                            }
                        }
                    }
                }
            }
        }
    }
}
