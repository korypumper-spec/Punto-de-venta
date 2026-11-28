package com.comerciopos.app.inventory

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.ui.components.formatDateTime

@Composable
fun InventoryScreen(
    state: InventoryUiState,
    viewModel: InventoryViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var adjustTarget by remember { mutableStateOf<ProductEntity?>(null) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    adjustTarget?.let { product ->
        InventoryAdjustmentDialog(
            product = product,
            onConfirm = { type, qty, reason ->
                viewModel.adjustInventory(product.id, type, qty, reason)
                adjustTarget = null
            },
            onDismiss = { adjustTarget = null }
        )
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.accessibleBranches.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.accessibleBranches, key = { it.id }) { branch ->
                        FilterChip(
                            selected = branch.id == state.selectedBranchId,
                            onClick = { viewModel.selectBranch(branch.id) },
                            label = { Text("${branch.commercialName} (${branch.code})") }
                        )
                    }
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Existencias") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Alertas (${state.lowStockProducts.size})") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Movimientos") })
            }

            when (selectedTab) {
                0 -> StockProductList(
                    products = state.trackedProducts,
                    canAdjust = state.canModifyInventory,
                    onAdjustClick = { adjustTarget = it }
                )
                1 -> StockProductList(
                    products = state.lowStockProducts,
                    canAdjust = state.canModifyInventory,
                    onAdjustClick = { adjustTarget = it },
                    emptyText = "No hay productos con inventario bajo o agotado en esta sucursal."
                )
                2 -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.recentMovements, key = { it.id }) { m ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(m.productName, fontWeight = FontWeight.Bold)
                                    val sign = if (m.quantityDelta >= 0) "+" else ""
                                    Text(
                                        text = "$sign${m.quantityDelta}",
                                        fontWeight = FontWeight.Bold,
                                        color = if (m.quantityDelta >= 0) Color(0xFF16A34A) else MaterialTheme.colorScheme.error
                                    )
                                }
                                Text("${m.type.label} · Stock: ${m.previousStock} -> ${m.newStock}")
                                Text(
                                    text = "${formatDateTime(m.createdAtEpochMillis)} · ${m.username} · ${m.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StockProductList(
    products: List<ProductEntity>,
    canAdjust: Boolean,
    onAdjustClick: (ProductEntity) -> Unit,
    emptyText: String = "No hay productos con control de inventario."
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (products.isEmpty()) {
            item { Text(emptyText) }
        } else {
            items(products, key = { it.id }) { p ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Stock actual: ${p.stock} ${p.unitOfMeasure} · Mínimo: ${p.minStock}",
                                color = when {
                                    p.stock <= 0.0 -> MaterialTheme.colorScheme.error
                                    p.stock <= p.minStock -> Color(0xFFD97706)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (canAdjust) {
                            OutlinedButton(onClick = { onAdjustClick(p) }) {
                                Text("Ajustar")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InventoryAdjustmentDialog(
    product: ProductEntity,
    onConfirm: (InventoryMovementType, Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    val allowedTypes = listOf(
        InventoryMovementType.ENTRY,
        InventoryMovementType.EXIT,
        InventoryMovementType.ADJUSTMENT,
        InventoryMovementType.RETURN,
        InventoryMovementType.SHRINKAGE
    )
    var selectedType by remember { mutableStateOf(InventoryMovementType.ENTRY) }
    var quantityStr by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Movimiento: ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Existencia actual: ${product.stock} ${product.unitOfMeasure}")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(allowedTypes) { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = quantityStr,
                    onValueChange = { quantityStr = it },
                    label = {
                        Text(if (selectedType == InventoryMovementType.ADJUSTMENT) "Nueva existencia total" else "Cantidad")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Motivo del ajuste *") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val qty = quantityStr.toDoubleOrNull()
            Button(
                onClick = { if (qty != null) onConfirm(selectedType, qty, reason) },
                enabled = qty != null && qty >= 0.0 && reason.trim().isNotBlank()
            ) { Text("Aplicar") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
