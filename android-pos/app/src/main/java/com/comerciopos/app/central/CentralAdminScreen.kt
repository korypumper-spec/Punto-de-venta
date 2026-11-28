package com.comerciopos.app.central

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.reports.ReportPeriodFilter
import com.comerciopos.app.ui.components.PosMetricCard
import com.comerciopos.app.ui.components.formatCents
import com.comerciopos.app.ui.components.formatDateTime

@Composable
fun CentralAdminScreen(
    state: CentralAdminUiState,
    viewModel: CentralAdminViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val sym = state.settings.currencySymbol
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingBranch by remember { mutableStateOf<BranchEntity?>(null) }
    var editingTerminal by remember { mutableStateOf<PosTerminalEntity?>(null) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    editingBranch?.let { target ->
        BranchFormDialog(
            initial = target,
            onSave = {
                viewModel.saveBranch(it)
                editingBranch = null
            },
            onDismiss = { editingBranch = null }
        )
    }

    editingTerminal?.let { target ->
        TerminalFormDialog(
            initial = target,
            branches = state.branches,
            onSave = {
                viewModel.savePosTerminal(it)
                editingTerminal = null
            },
            onDismiss = { editingTerminal = null }
        )
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Consolidado") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Sucursales y Cajas") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Sincronización") })
            }

            when (selectedTab) {
                0 -> ConsolidatedDashboardTab(state, sym, viewModel)
                1 -> BranchesAndTerminalsTab(
                    state = state,
                    onNewBranch = {
                        editingBranch = BranchEntity(
                            companyId = state.activeContext.companyId,
                            code = "SUC-${state.branches.size + 1}",
                            commercialName = ""
                        )
                    },
                    onEditBranch = { editingBranch = it },
                    onToggleBranchActive = viewModel::toggleBranchActive,
                    onNewTerminal = { branchId ->
                        val count = state.terminals.count { it.branchId == branchId } + 1
                        editingTerminal = PosTerminalEntity(
                            companyId = state.activeContext.companyId,
                            branchId = branchId,
                            terminalCode = "CAJA-$count",
                            name = "Caja $count"
                        )
                    },
                    onEditTerminal = { editingTerminal = it },
                    onActivateContext = viewModel::switchActiveContext
                )
                2 -> SyncQueueTab(state, viewModel::triggerSyncNow)
            }
        }
    }
}

@Composable
private fun ConsolidatedDashboardTab(
    state: CentralAdminUiState,
    sym: String,
    viewModel: CentralAdminViewModel
) {
    val report = state.centralReport
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Filtros multidimensionales", fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(ReportPeriodFilter.TODAY, ReportPeriodFilter.WEEK, ReportPeriodFilter.MONTH)) { p ->
                    FilterChip(
                        selected = state.periodFilter == p,
                        onClick = { viewModel.setPeriodFilter(p) },
                        label = { Text(p.label) }
                    )
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = state.branchFilterId == null,
                        onClick = { viewModel.setBranchFilter(null) },
                        label = { Text("Todas las sucursales") }
                    )
                }
                items(state.branches, key = { it.id }) { b ->
                    FilterChip(
                        selected = state.branchFilterId == b.id,
                        onClick = { viewModel.setBranchFilter(b.id) },
                        label = { Text(b.commercialName) }
                    )
                }
            }
            val visibleTerminals = state.terminals.filter { state.branchFilterId == null || it.branchId == state.branchFilterId }
            if (visibleTerminals.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = state.terminalFilterId == null,
                            onClick = { viewModel.setTerminalFilter(null) },
                            label = { Text("Todas las cajas") }
                        )
                    }
                    items(visibleTerminals, key = { it.id }) { t ->
                        FilterChip(
                            selected = state.terminalFilterId == t.id,
                            onClick = { viewModel.setTerminalFilter(t.id) },
                            label = { Text(t.name) }
                        )
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = state.userFilterId == null,
                        onClick = { viewModel.setUserFilter(null) },
                        label = { Text("Todos los cajeros") }
                    )
                }
                items(state.users, key = { it.id }) { u ->
                    FilterChip(
                        selected = state.userFilterId == u.id,
                        onClick = { viewModel.setUserFilter(u.id) },
                        label = { Text(u.fullName) }
                    )
                }
            }
            if (state.categories.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = state.categoryFilterId == null,
                            onClick = { viewModel.setCategoryFilter(null) },
                            label = { Text("Todas las categorías") }
                        )
                    }
                    items(state.categories, key = { it.id }) { c ->
                        FilterChip(
                            selected = state.categoryFilterId == c.id,
                            onClick = { viewModel.setCategoryFilter(c.id) },
                            label = { Text(c.name) }
                        )
                    }
                }
            }
        }

        if (report != null) {
            val base = report.baseReport
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val growthSign = if (report.growthPercent >= 0.0) "+" else ""
                    PosMetricCard(
                        title = "Ventas globales",
                        value = formatCents(base.totalRevenueCents, sym),
                        subtitle = "${base.totalSalesCount} ventas ($growthSign${"%.1f".format(report.growthPercent)}% vs periodo ant.)",
                        modifier = Modifier.weight(1f)
                    )
                    PosMetricCard(
                        title = "Ganancia estimada",
                        value = formatCents(base.estimatedProfitCents, sym),
                        subtitle = "${base.cancelledCount} cancelaciones",
                        accentColor = Color(0xFF0F766E),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PosMetricCard(
                        title = "Valuación inventario",
                        value = formatCents(report.totalConsolidatedInventoryValuationCents, sym),
                        subtitle = "${"%.0f".format(report.totalConsolidatedInventoryUnits)} unidades en stock",
                        modifier = Modifier.weight(1f)
                    )
                    PosMetricCard(
                        title = "Diferencias en cortes",
                        value = formatCents(report.totalCashDifferencesCents, sym),
                        subtitle = "Acumulado de cajas",
                        accentColor = if (report.totalCashDifferencesCents == 0L) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Text("Comparativa entre sucursales", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(report.branchComparisons, key = { it.branchId }) { b ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(b.branchName, fontWeight = FontWeight.Bold)
                            Text(formatCents(b.revenueCents, sym), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            text = "Ops: ${b.salesCount} (Cancel: ${b.cancelledCount}) · Periodo ant.: ${formatCents(b.previousPeriodRevenueCents, sym)} · Ganancia: ${formatCents(b.estimatedProfitCents, sym)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Inventario: ${"%.0f".format(b.inventoryUnits)} u. (${formatCents(b.inventoryValuationCents, sym)}) · Dif. corte: ${formatCents(b.cashDifferenceCents, sym)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Producto líder: ${b.topProductName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Text("Desempeño por punto de venta (caja)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(report.terminalStats, key = { it.terminalId }) { t ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${t.branchName} · ${t.terminalName}", fontWeight = FontWeight.SemiBold)
                            Text("${t.salesCount} ventas · Dif. corte: ${formatCents(t.cashDifferenceCents, sym)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatCents(t.revenueCents, sym), fontWeight = FontWeight.Bold)
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Productos más vendidos (Global)", fontWeight = FontWeight.Bold)
                        if (base.topProducts.isEmpty()) {
                            Text("Sin ventas en el periodo.")
                        } else {
                            base.topProducts.take(8).forEach { p ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${p.productName} (${p.unitsSold} u.)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text(formatCents(p.revenueCents, sym), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Cajeros destacados", fontWeight = FontWeight.Bold)
                        base.cashierStats.forEach { c ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${c.cashierName} (${c.salesCount})", style = MaterialTheme.typography.bodySmall)
                                Text(formatCents(c.totalRevenueCents, sym), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BranchesAndTerminalsTab(
    state: CentralAdminUiState,
    onNewBranch: () -> Unit,
    onEditBranch: (BranchEntity) -> Unit,
    onToggleBranchActive: (BranchEntity) -> Unit,
    onNewTerminal: (Long) -> Unit,
    onEditTerminal: (PosTerminalEntity) -> Unit,
    onActivateContext: (Long, Long?) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.canManageBranches) {
            item {
                Button(onClick = onNewBranch, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("  Crear nueva sucursal")
                }
            }
        }
        items(state.branches, key = { it.id }) { branch ->
            val branchTerminals = state.terminals.filter { it.branchId == branch.id }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${branch.commercialName} (${branch.code})", fontWeight = FontWeight.Bold)
                            Text(
                                text = "Resp: ${branch.managerName.ifBlank { "Sin asignar" }} · Horario: ${branch.schedule}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (branch.address.isNotBlank()) {
                                Text(branch.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (state.canManageBranches) {
                            IconButton(onClick = { onEditBranch(branch) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Editar sucursal")
                            }
                            Switch(checked = branch.isActive, onCheckedChange = { onToggleBranchActive(branch) })
                        }
                    }
                    HorizontalDivider()
                    Text("Puntos de venta / Cajas (${branchTerminals.size})", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                    branchTerminals.forEach { term ->
                        val isActiveCtx = state.activeContext.branchId == branch.id && state.activeContext.posTerminalId == term.id
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${term.name} (${term.terminalCode})" + if (isActiveCtx) " · ACTIVA" else "",
                                    fontWeight = if (isActiveCtx) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isActiveCtx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = term.printerName?.let { "Impresora: $it" } ?: "Sin impresora asignada",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row {
                                OutlinedButton(onClick = { onActivateContext(branch.id, term.id) }) {
                                    Text(if (isActiveCtx) "En uso" else "Operar aquí")
                                }
                                if (state.canManageBranches) {
                                    IconButton(onClick = { onEditTerminal(term) }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Editar caja")
                                    }
                                }
                            }
                        }
                    }
                    if (state.canManageBranches) {
                        OutlinedButton(onClick = { onNewTerminal(branch.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text("+ Agregar caja / POS en ${branch.commercialName}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncQueueTab(
    state: CentralAdminUiState,
    onManualSync: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Motor de sincronización central", fontWeight = FontWeight.Bold)
                    Text("Servidor: ${state.settings.syncServerUrl.ifBlank { "No configurado (100% local)" }}")
                    Text("Última versión servidor: #${state.syncStateRecord?.lastServerVersion ?: 0L}")
                    Text(
                        text = "Última sincronización: ${state.syncStateRecord?.lastSuccessEpochMillis?.let { formatDateTime(it) } ?: "Sin registros"}"
                    )
                    state.syncStateRecord?.lastErrorMessage?.let { err ->
                        Text("Último aviso: $err", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = onManualSync,
                        enabled = !state.syncUiState.isSyncing,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudSync, contentDescription = null)
                        Text(if (state.syncUiState.isSyncing) "  Sincronizando..." else "  Sincronizar ahora")
                    }
                }
            }
        }
        item {
            Text("Cola local pendiente (Outbox: ${state.syncOutbox.size})", fontWeight = FontWeight.Bold)
        }
        if (state.syncOutbox.isEmpty()) {
            item { Text("No hay mutaciones pendientes por enviar.") }
        } else {
            items(state.syncOutbox, key = { it.id }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${item.entityType} · ${item.operation}", fontWeight = FontWeight.Bold)
                            Text(item.syncStatus.label, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                        Text("ID global: ${item.entityGlobalId.take(12)}... · v${item.version}", style = MaterialTheme.typography.labelSmall)
                        item.lastError?.let { Text("Detalle: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BranchFormDialog(
    initial: BranchEntity,
    onSave: (BranchEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var code by remember { mutableStateOf(initial.code) }
    var name by remember { mutableStateOf(initial.commercialName) }
    var address by remember { mutableStateOf(initial.address) }
    var phone by remember { mutableStateOf(initial.phone) }
    var manager by remember { mutableStateOf(initial.managerName) }
    var schedule by remember { mutableStateOf(initial.schedule) }
    var fiscalData by remember { mutableStateOf(initial.fiscalData) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Nueva sucursal" else "Editar sucursal") },
        text = {
            Column(modifier = Modifier.height(360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Código / clave *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre comercial *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = manager, onValueChange = { manager = it }, label = { Text("Responsable / encargado") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Dirección") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Teléfono") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = schedule, onValueChange = { schedule = it }, label = { Text("Horario") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = fiscalData, onValueChange = { fiscalData = it }, label = { Text("Datos fiscales / ticket") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            code = code,
                            commercialName = name,
                            address = address,
                            phone = phone,
                            managerName = manager,
                            schedule = schedule,
                            fiscalData = fiscalData
                        )
                    )
                },
                enabled = code.trim().isNotBlank() && name.trim().isNotBlank()
            ) { Text("Guardar") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun TerminalFormDialog(
    initial: PosTerminalEntity,
    branches: List<BranchEntity>,
    onSave: (PosTerminalEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var code by remember { mutableStateOf(initial.terminalCode) }
    var name by remember { mutableStateOf(initial.name) }
    val branchName = branches.firstOrNull { it.id == initial.branchId }?.commercialName ?: "Sucursal"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Nueva caja en $branchName" else "Editar caja") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Código caja *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre de caja / punto de venta *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(initial.copy(terminalCode = code, name = name)) },
                enabled = code.trim().isNotBlank() && name.trim().isNotBlank()
            ) { Text("Guardar") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
