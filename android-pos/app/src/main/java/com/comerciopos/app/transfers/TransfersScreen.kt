package com.comerciopos.app.transfers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.comerciopos.app.data.repository.TransferItemRequest
import com.comerciopos.app.database.dao.TransferWithItems
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.TransferStatus
import com.comerciopos.app.ui.components.formatDateTime

@Composable
fun TransfersScreen(
    state: TransfersUiState,
    viewModel: TransfersViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateDialog by remember { mutableStateOf(false) }
    var receiveTarget by remember { mutableStateOf<TransferWithItems?>(null) }
    var cancelTarget by remember { mutableStateOf<TransferWithItems?>(null) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    if (showCreateDialog) {
        CreateTransferDialog(
            branches = state.branches,
            products = state.products,
            defaultSourceId = state.activeContext.branchId,
            onCreate = { srcId, dstId, items, notes ->
                viewModel.createTransfer(srcId, dstId, items, notes)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    receiveTarget?.let { bundle ->
        ReceiveTransferDialog(
            bundle = bundle,
            onConfirm = { qtyMap, notes ->
                viewModel.receiveTransfer(bundle.transfer.id, qtyMap, notes)
                receiveTarget = null
            },
            onDismiss = { receiveTarget = null }
        )
    }

    cancelTarget?.let { bundle ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("Cancelar traspaso ${bundle.transfer.folio}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bundle.transfer.status == TransferStatus.IN_TRANSIT) {
                        Text(
                            text = "Este traspaso ya está en tránsito: se revertirá el inventario a ${bundle.transfer.sourceBranchName}.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Motivo de cancelación *") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.cancelTransfer(bundle.transfer.id, reason)
                        cancelTarget = null
                    },
                    enabled = reason.trim().isNotBlank()
                ) { Text("Confirmar") }
            },
            dismissButton = {
                OutlinedButton(onClick = { cancelTarget = null }) { Text("Volver") }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (state.canCreate && state.branches.size >= 2) {
                FloatingActionButton(onClick = { showCreateDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Nuevo traspaso")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.branches.size < 2) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Requiere al menos 2 sucursales activas", fontWeight = FontWeight.Bold)
                            Text(
                                text = "Crea una segunda sucursal en Administración Central para realizar traspasos de mercancía entre sucursales.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (state.transfers.isEmpty()) {
                item {
                    Text("No hay traspasos entre sucursales registrados.")
                }
            } else {
                items(state.transfers, key = { it.transfer.id }) { bundle ->
                    val t = bundle.transfer
                    val statusColor = when (t.status) {
                        TransferStatus.RECEIVED -> Color(0xFF16A34A)
                        TransferStatus.IN_TRANSIT -> Color(0xFF2563EB)
                        TransferStatus.AUTHORIZED -> Color(0xFF0F766E)
                        TransferStatus.CANCELLED -> MaterialTheme.colorScheme.error
                        else -> Color(0xFFD97706)
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(t.folio, fontWeight = FontWeight.Bold)
                                Text(t.status.label, color = statusColor, fontWeight = FontWeight.Bold)
                            }
                            Text("${t.sourceBranchName} -> ${t.targetBranchName}", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Solicitó: ${t.responsibleUsername} · ${formatDateTime(t.createdAtEpochMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (t.authorizedByUsername != null) {
                                Text("Autorizó: ${t.authorizedByUsername}", style = MaterialTheme.typography.labelSmall)
                            }
                            if (t.receivedByUsername != null) {
                                Text("Recibió: ${t.receivedByUsername}", style = MaterialTheme.typography.labelSmall)
                            }
                            if (t.notes.isNotBlank()) {
                                Text("Notas: ${t.notes}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (t.discrepancyNotes.isNotBlank()) {
                                Text(
                                    text = "Observaciones/Diferencias: ${t.discrepancyNotes}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            HorizontalDivider()
                            bundle.items.forEach { item ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${item.productName} (${item.internalCode})", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "Sol: ${item.requestedQty} | Env: ${item.dispatchedQty} | Rec: ${item.receivedQty}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if ((t.status == TransferStatus.DRAFT || t.status == TransferStatus.PENDING_AUTH) && state.canAuthorize) {
                                    Button(onClick = { viewModel.authorizeTransfer(t.id) }) {
                                        Text("Autorizar")
                                    }
                                }
                                if (t.status == TransferStatus.AUTHORIZED && state.canReceive) {
                                    Button(onClick = { viewModel.dispatchTransfer(t.id) }) {
                                        Text("Enviar")
                                    }
                                }
                                if (t.status == TransferStatus.IN_TRANSIT && state.canReceive) {
                                    Button(onClick = { receiveTarget = bundle }) {
                                        Text("Recibir")
                                    }
                                }
                                if (t.status != TransferStatus.RECEIVED && t.status != TransferStatus.CANCELLED && state.canAuthorize) {
                                    OutlinedButton(onClick = { cancelTarget = bundle }) {
                                        Text("Cancelar")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateTransferDialog(
    branches: List<BranchEntity>,
    products: List<ProductEntity>,
    defaultSourceId: Long,
    onCreate: (Long, Long, List<TransferItemRequest>, String) -> Unit,
    onDismiss: () -> Unit
) {
    var sourceId by remember { mutableStateOf(branches.firstOrNull { it.id == defaultSourceId }?.id ?: branches.firstOrNull()?.id ?: 1L) }
    var targetId by remember { mutableStateOf(branches.firstOrNull { it.id != sourceId }?.id ?: sourceId) }
    var notes by remember { mutableStateOf("") }
    val selectedQtys = remember { mutableStateMapOf<Long, String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nuevo traspaso entre sucursales") },
        text = {
            Column(
                modifier = Modifier.height(420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Sucursal origen", fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(branches, key = { it.id }) { b ->
                        FilterChip(
                            selected = sourceId == b.id,
                            onClick = {
                                sourceId = b.id
                                if (targetId == b.id) {
                                    targetId = branches.firstOrNull { it.id != b.id }?.id ?: b.id
                                }
                            },
                            label = { Text(b.commercialName) }
                        )
                    }
                }

                Text("Sucursal destino", fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(branches.filter { it.id != sourceId }, key = { it.id }) { b ->
                        FilterChip(
                            selected = targetId == b.id,
                            onClick = { targetId = b.id },
                            label = { Text(b.commercialName) }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notas / referencia") },
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Productos a traspasar (ingresa cantidad):", fontWeight = FontWeight.SemiBold)
                products.forEach { prod ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prod.name, fontWeight = FontWeight.Medium)
                            Text("Disp: ${prod.stock} ${prod.unitOfMeasure}", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedTextField(
                            value = selectedQtys[prod.id].orEmpty(),
                            onValueChange = { selectedQtys[prod.id] = it },
                            label = { Text("Cant.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.55f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            val itemReqs = selectedQtys.entries.mapNotNull { (pid, raw) ->
                val qty = raw.toDoubleOrNull()
                if (qty != null && qty > 0.0) TransferItemRequest(pid, qty) else null
            }
            Button(
                onClick = { onCreate(sourceId, targetId, itemReqs, notes) },
                enabled = sourceId != targetId && itemReqs.isNotEmpty()
            ) { Text("Crear traspaso") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun ReceiveTransferDialog(
    bundle: TransferWithItems,
    onConfirm: (Map<Long, Double>, String) -> Unit,
    onDismiss: () -> Unit
) {
    val qtyInputs = remember {
        mutableStateMapOf<Long, String>().apply {
            bundle.items.forEach { put(it.id, it.dispatchedQty.toString()) }
        }
    }
    var discrepancyNotes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recibir traspaso ${bundle.transfer.folio}") },
        text = {
            Column(
                modifier = Modifier.height(340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Verifica las cantidades reales recibidas en ${bundle.transfer.targetBranchName}:")
                bundle.items.forEach { item ->
                    OutlinedTextField(
                        value = qtyInputs[item.id].orEmpty(),
                        onValueChange = { qtyInputs[item.id] = it },
                        label = { Text("${item.productName} (enviado: ${item.dispatchedQty})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = discrepancyNotes,
                    onValueChange = { discrepancyNotes = it },
                    label = { Text("Observaciones / diferencias") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val map = bundle.items.associate { item ->
                        item.id to (qtyInputs[item.id]?.toDoubleOrNull() ?: item.dispatchedQty).coerceAtLeast(0.0)
                    }
                    onConfirm(map, discrepancyNotes)
                }
            ) { Text("Confirmar recepción") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
