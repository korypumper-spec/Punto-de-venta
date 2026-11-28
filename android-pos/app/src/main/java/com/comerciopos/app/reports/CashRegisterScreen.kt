package com.comerciopos.app.reports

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.comerciopos.app.domain.model.CashMovementType
import com.comerciopos.app.domain.model.CashShiftStatus
import com.comerciopos.app.ui.components.formatCents
import com.comerciopos.app.ui.components.formatDateTime
import com.comerciopos.app.ui.components.parseDecimalToCents

@Composable
fun CashRegisterScreen(
    state: CashRegisterUiState,
    viewModel: CashCutAndReportsViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val sym = state.settings.currencySymbol
    var showOpenDialog by remember { mutableStateOf(false) }
    var showMovementDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var showCloseDialog by remember { mutableStateOf(false) }
    var showConsolidated by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    if (showOpenDialog) {
        var fundInput by remember { mutableStateOf("500.00") }
        AlertDialog(
            onDismissRequest = { showOpenDialog = false },
            title = { Text("Apertura: ${state.activeContext.posTerminalName}") },
            text = {
                OutlinedTextField(
                    value = fundInput,
                    onValueChange = { fundInput = it },
                    label = { Text("Fondo inicial en efectivo") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                val cents = parseDecimalToCents(fundInput)
                Button(
                    onClick = {
                        if (cents != null) {
                            viewModel.openCashShift(cents)
                            showOpenDialog = false
                        }
                    },
                    enabled = cents != null
                ) { Text("Abrir caja") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showOpenDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showMovementDialog && state.openShift != null) {
        val manualTypes = listOf(CashMovementType.INFLOW, CashMovementType.WITHDRAWAL, CashMovementType.RETURN)
        var selectedType by remember { mutableStateOf(CashMovementType.INFLOW) }
        var amountStr by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMovementDialog = false },
            title = { Text("Movimiento de caja") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(manualTypes) { t ->
                            FilterChip(
                                selected = selectedType == t,
                                onClick = { selectedType = t },
                                label = { Text(t.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("Importe") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Concepto / Motivo *") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val cents = parseDecimalToCents(amountStr)
                Button(
                    onClick = {
                        if (cents != null) {
                            viewModel.recordCashMovement(state.openShift.id, selectedType, cents, reason)
                            showMovementDialog = false
                        }
                    },
                    enabled = cents != null && cents > 0L && reason.trim().isNotBlank()
                ) { Text("Registrar") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showMovementDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showTransferDialog && state.openShift != null) {
        var targetTerminalId by remember { mutableStateOf(state.otherBranchTerminals.firstOrNull()?.id) }
        var amountStr by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("Dotación / retiro entre cajas") }

        AlertDialog(
            onDismissRequest = { showTransferDialog = false },
            title = { Text("Trasladar efectivo a otra caja") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Origen: ${state.activeContext.posTerminalName}", fontWeight = FontWeight.SemiBold)
                    Text("Selecciona caja destino (debe tener turno abierto):", style = MaterialTheme.typography.bodySmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.otherBranchTerminals, key = { it.id }) { term ->
                            FilterChip(
                                selected = targetTerminalId == term.id,
                                onClick = { targetTerminalId = term.id },
                                label = { Text(term.name) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("Monto a trasladar") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Motivo") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val cents = parseDecimalToCents(amountStr)
                Button(
                    onClick = {
                        val dest = targetTerminalId
                        if (dest != null && cents != null && cents > 0L) {
                            viewModel.transferCashBetweenTerminals(state.openShift.id, dest, cents, reason)
                            showTransferDialog = false
                        }
                    },
                    enabled = targetTerminalId != null && (parseDecimalToCents(amountStr) ?: 0L) > 0L
                ) { Text("Trasladar") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTransferDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showCloseDialog && state.liveSummary != null) {
        var countedStr by remember { mutableStateOf("%.2f".format(state.liveSummary.expectedCashCents / 100.0)) }
        var notes by remember { mutableStateOf("") }
        var printCut by remember { mutableStateOf(true) }
        val countedCents = parseDecimalToCents(countedStr) ?: 0L
        val diffCents = countedCents - state.liveSummary.expectedCashCents

        AlertDialog(
            onDismissRequest = { showCloseDialog = false },
            title = { Text("Cierre de ${state.activeContext.posTerminalName} (#${state.liveSummary.shift.id})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Efectivo esperado: ${formatCents(state.liveSummary.expectedCashCents, sym)}", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = countedStr,
                        onValueChange = { countedStr = it },
                        label = { Text("Efectivo contado físico") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Diferencia: ${formatCents(diffCents, sym)}",
                        color = if (diffCents == 0L) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Observaciones") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = printCut, onCheckedChange = { printCut = it })
                        Text("Imprimir ticket de corte")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.closeCashShift(countedCents, notes, printCut)
                        showCloseDialog = false
                    }
                ) { Text("Confirmar cierre") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCloseDialog = false }) { Text("Cancelar") }
            }
        )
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
                        Text(
                            text = "${state.activeContext.branchName} · ${state.activeContext.posTerminalName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        val summary = state.liveSummary
                        if (summary == null) {
                            Text("Caja cerrada", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Abre un nuevo turno en este punto de venta indicando el fondo inicial.")
                            Button(onClick = { showOpenDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Abrir caja")
                            }
                        } else {
                            Text(
                                text = "Turno abierto #${summary.shift.id}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF16A34A)
                            )
                            Text("Abrió: ${summary.shift.openingUsername} · ${formatDateTime(summary.shift.openedAtEpochMillis, state.settings.dateFormatPattern)}")
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            SummaryRow("Fondo inicial", formatCents(summary.shift.initialFundCents, sym))
                            SummaryRow("Ventas en efectivo", formatCents(summary.cashSalesCents, sym))
                            SummaryRow("Ventas con tarjeta", formatCents(summary.cardSalesCents, sym))
                            SummaryRow("Transferencias", formatCents(summary.transferSalesCents, sym))
                            SummaryRow("Otros pagos", formatCents(summary.otherSalesCents, sym))
                            SummaryRow("Ingresos / recepciones", formatCents(summary.inflowsCents, sym))
                            SummaryRow("Retiros / envíos", "-${formatCents(summary.withdrawalsCents, sym)}")
                            SummaryRow("Devoluciones", "-${formatCents(summary.returnsCents, sym)}")
                            SummaryRow("Cancelaciones", formatCents(summary.cancelledSalesCents, sym))
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            SummaryRow("EFECTIVO ESPERADO EN CAJA", formatCents(summary.expectedCashCents, sym), bold = true)

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { showMovementDialog = true }, modifier = Modifier.weight(1f)) {
                                    Text("Ingreso / Retiro")
                                }
                                Button(onClick = { showCloseDialog = true }, modifier = Modifier.weight(1f)) {
                                    Text("Realizar corte")
                                }
                            }
                            if (state.otherBranchTerminals.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showTransferDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Trasladar efectivo a otra caja de la sucursal")
                                }
                            }
                        }
                    }
                }
            }

            if (state.openShiftMovements.isNotEmpty()) {
                item {
                    Text("Movimientos del turno actual", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                items(state.openShiftMovements, key = { it.id }) { m ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${m.type.label}: ${m.reason}", fontWeight = FontWeight.Medium)
                                Text(
                                    text = "${formatDateTime(m.createdAtEpochMillis)} · ${m.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(formatCents(m.amountCents, sym), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Historial de cortes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (state.canViewConsolidatedShifts) {
                        FilterChip(
                            selected = showConsolidated,
                            onClick = { showConsolidated = !showConsolidated },
                            label = { Text(if (showConsolidated) "Todas las sucursales" else "Esta sucursal") }
                        )
                    }
                }
            }
            val shiftList = (if (showConsolidated) state.companyShiftHistory else state.branchShiftHistory)
                .filter { it.status == CashShiftStatus.CLOSED }
            items(shiftList, key = { it.id }) { shift ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Corte #${shift.id} · Sucursal #${shift.branchId} · Caja #${shift.posTerminalId}", fontWeight = FontWeight.Bold)
                            Text(
                                text = "Abrió: ${shift.openingUsername} · Cerró: ${shift.closingUsername.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Esperado: ${formatCents(shift.expectedCashCents, sym)} · Contado: ${formatCents(shift.countedCashCents ?: 0L, sym)} · Dif: ${formatCents(shift.differenceCents ?: 0L, sym)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(onClick = { viewModel.printShiftTicket(shift) }) {
                            Icon(Icons.Default.Print, contentDescription = "Imprimir corte")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
    }
}
