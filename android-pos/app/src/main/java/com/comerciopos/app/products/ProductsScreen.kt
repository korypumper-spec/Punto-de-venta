package com.comerciopos.app.products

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.ProductBarcodeEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.SaleMode
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.ui.components.BarcodeScannerDialog
import com.comerciopos.app.ui.components.formatCents
import com.comerciopos.app.ui.components.formatDateTime
import com.comerciopos.app.ui.components.parseDecimalToCents

@Composable
fun ProductsScreen(
    state: ProductsUiState,
    viewModel: ProductsViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var historyProduct by remember { mutableStateOf<ProductEntity?>(null) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    editingProduct?.let { target ->
        val existingAliases = state.barcodesByProductId[target.id].orEmpty()
        ProductFormDialog(
            initial = target,
            existingAliases = existingAliases,
            categories = state.categories,
            settings = state.settings,
            canEditPrice = state.canModifyPrices || target.id == 0L,
            canViewCost = state.canViewCosts || target.id == 0L,
            onRemoveExistingAlias = { aliasId -> viewModel.removeAlternativeBarcode(aliasId) },
            onSave = { saved, pendingAliases ->
                viewModel.saveProduct(saved, pendingAliases)
                editingProduct = null
            },
            onDismiss = { editingProduct = null }
        )
    }

    if (showNewCategoryDialog) {
        NewCategoryDialog(
            onCreate = { name ->
                viewModel.createCategory(name)
                showNewCategoryDialog = false
            },
            onDismiss = { showNewCategoryDialog = false }
        )
    }

    historyProduct?.let { prod ->
        val movements by viewModel.observeProductHistory(prod.id).collectAsState(initial = emptyList())
        AlertDialog(
            onDismissRequest = { historyProduct = null },
            title = { Text("Movimientos: ${prod.name}") },
            text = {
                if (movements.isEmpty()) {
                    Text("Sin movimientos registrados.")
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(movements, key = { it.id }) { m ->
                            Column {
                                Text("${m.type.label} (${if (m.quantityDelta >= 0) "+" else ""}${m.quantityDelta})", fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${formatDateTime(m.createdAtEpochMillis)} · ${m.username} · ${m.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { historyProduct = null }) { Text("Cerrar") }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (state.canRegisterProducts) {
                FloatingActionButton(
                    onClick = {
                        editingProduct = ProductEntity(
                            name = "",
                            internalCode = "SKU-${System.currentTimeMillis() % 100000}",
                            purchasePriceCents = 0L,
                            salePriceCents = 0L,
                            minStock = state.settings.lowStockAlertThresholdDefault,
                            unitOfMeasure = state.settings.vertical.defaultUnits.firstOrNull() ?: "PZA",
                            saleMode = state.settings.vertical.defaultSaleMode,
                            trackInventory = state.settings.vertical.defaultTrackInventory
                        )
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Agregar producto")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Buscar nombre, SKU, barras o ${state.settings.customVerticalExtraFieldLabel}...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                if (state.canRegisterProducts) {
                    OutlinedButton(onClick = { showNewCategoryDialog = true }) {
                        Text("+ Categoría")
                    }
                }
            }

            LazyRow(
                modifier = Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = state.selectedCategoryId == null,
                        onClick = { viewModel.selectCategory(null) },
                        label = { Text("Todas (${state.products.size})") }
                    )
                }
                items(state.categories, key = { it.id }) { cat ->
                    FilterChip(
                        selected = state.selectedCategoryId == cat.id,
                        onClick = { viewModel.selectCategory(cat.id) },
                        label = { Text(cat.name) }
                    )
                }
            }

            if (state.products.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No hay productos registrados todavía.")
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    items(state.products, key = { it.id }) { product ->
                        val aliases = state.barcodesByProductId[product.id].orEmpty()
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = product.name + if (!product.isActive) " (Inactivo)" else "",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val aliasInfo = if (aliases.isNotEmpty()) " (+${aliases.size} alt.)" else ""
                                        Text(
                                            text = "Código: ${product.internalCode}${product.barcode?.let { " · Barras: $it" }.orEmpty()}$aliasInfo",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val variantParts = listOfNotNull(
                                            product.saleMode.label,
                                            product.sizeLabel.takeIf { it.isNotBlank() }?.let { "Talla: $it" },
                                            product.colorLabel.takeIf { it.isNotBlank() }?.let { "Color: $it" },
                                            product.extraFieldValue.takeIf { it.isNotBlank() }?.let { "${state.settings.customVerticalExtraFieldLabel}: $it" }
                                        )
                                        Text(
                                            text = variantParts.joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = if (product.allowVariablePrice) "Variable" else formatCents(product.salePriceCents, state.settings.currencySymbol),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val stockText = if (product.trackInventory) {
                                        "Stock sucursal: ${product.stock} ${product.unitOfMeasure} (Mín: ${product.minStock})"
                                    } else {
                                        "Servicio / Sin control de stock"
                                    }
                                    val costText = if (state.canViewCosts) {
                                        " · Costo: ${formatCents(product.purchasePriceCents, state.settings.currencySymbol)}"
                                    } else ""
                                    Text(
                                        text = stockText + costText,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row {
                                        IconButton(onClick = { historyProduct = product }) {
                                            Icon(Icons.Default.History, contentDescription = "Historial")
                                        }
                                        if (state.canRegisterProducts) {
                                            IconButton(onClick = { viewModel.duplicateProduct(product.id) }) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicar")
                                            }
                                            IconButton(onClick = { editingProduct = product }) {
                                                Icon(Icons.Default.Edit, contentDescription = "Editar")
                                            }
                                            Switch(
                                                checked = product.isActive,
                                                onCheckedChange = { viewModel.toggleProductActive(product) }
                                            )
                                        } else if (state.canModifyPrices) {
                                            IconButton(onClick = { editingProduct = product }) {
                                                Icon(Icons.Default.Edit, contentDescription = "Editar precio")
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductFormDialog(
    initial: ProductEntity,
    existingAliases: List<ProductBarcodeEntity>,
    categories: List<CategoryEntity>,
    settings: StoreSettings,
    canEditPrice: Boolean,
    canViewCost: Boolean,
    onRemoveExistingAlias: (Long) -> Unit,
    onSave: (ProductEntity, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var internalCode by remember { mutableStateOf(initial.internalCode) }
    var barcode by remember { mutableStateOf(initial.barcode.orEmpty()) }
    var newAliasInput by remember { mutableStateOf("") }
    var pendingAliases by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedCategoryId by remember { mutableStateOf(initial.categoryId ?: categories.firstOrNull()?.id) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var selectedSaleMode by remember { mutableStateOf(initial.saleMode) }
    var saleModeExpanded by remember { mutableStateOf(false) }
    var allowVariablePrice by remember { mutableStateOf(initial.allowVariablePrice) }
    var purchasePrice by remember { mutableStateOf("%.2f".format(initial.purchasePriceCents / 100.0)) }
    var salePrice by remember { mutableStateOf("%.2f".format(initial.salePriceCents / 100.0)) }
    var stock by remember { mutableStateOf(initial.stock.toString()) }
    var minStock by remember { mutableStateOf((if (initial.id == 0L) settings.lowStockAlertThresholdDefault else initial.minStock).toString()) }
    var unit by remember { mutableStateOf(initial.unitOfMeasure) }
    var sizeLabel by remember { mutableStateOf(initial.sizeLabel) }
    var colorLabel by remember { mutableStateOf(initial.colorLabel) }
    var variantsSummary by remember { mutableStateOf(initial.variantsSummary) }
    var extraFieldValue by remember { mutableStateOf(initial.extraFieldValue) }
    var trackInventory by remember { mutableStateOf(initial.trackInventory) }
    var scanTarget by remember { mutableStateOf<String?>(null) } // "PRIMARY" | "ALIAS"

    scanTarget?.let { target ->
        BarcodeScannerDialog(
            onBarcodeDetected = { code ->
                if (target == "PRIMARY") {
                    barcode = code
                } else {
                    if (code.isNotBlank() && code != barcode && !pendingAliases.contains(code)) {
                        pendingAliases = pendingAliases + code
                    }
                }
                scanTarget = null
            },
            onDismiss = { scanTarget = null }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Nuevo producto / servicio" else "Editar producto") },
        text = {
            Column(
                modifier = Modifier.height(440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descripción") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = internalCode,
                    onValueChange = { internalCode = it },
                    label = { Text("Código interno / SKU *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it },
                        label = { Text("Código de barras principal") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { scanTarget = "PRIMARY" }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Escanear barras")
                    }
                }

                // Códigos de barras alternativos múltiples
                Text("Códigos alternativos", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newAliasInput,
                        onValueChange = { newAliasInput = it },
                        label = { Text("Agregar código alternativo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { scanTarget = "ALIAS" }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Escanear alternativo")
                    }
                    OutlinedButton(
                        onClick = {
                            val clean = newAliasInput.trim()
                            if (clean.isNotBlank() && clean != barcode && !pendingAliases.contains(clean)) {
                                pendingAliases = pendingAliases + clean
                                newAliasInput = ""
                            }
                        }
                    ) { Text("+") }
                }
                if (existingAliases.isNotEmpty() || pendingAliases.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(existingAliases, key = { it.id }) { alias ->
                            InputChip(
                                selected = true,
                                onClick = { onRemoveExistingAlias(alias.id) },
                                label = { Text(alias.barcode) },
                                trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Eliminar") }
                            )
                        }
                        items(pendingAliases) { pending ->
                            InputChip(
                                selected = false,
                                onClick = { pendingAliases = pendingAliases - pending },
                                label = { Text("$pending (nuevo)") },
                                trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Quitar") }
                            )
                        }
                    }
                }

                HorizontalDivider()

                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = !categoryExpanded }
                ) {
                    val selectedName = categories.firstOrNull { it.id == selectedCategoryId }?.name ?: "Sin categoría"
                    OutlinedTextField(
                        value = selectedName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Categoría") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.name) },
                                onClick = {
                                    selectedCategoryId = cat.id
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = saleModeExpanded,
                    onExpandedChange = { saleModeExpanded = !saleModeExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedSaleMode.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Modo de venta (${settings.vertical.displayName})") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = saleModeExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = saleModeExpanded,
                        onDismissRequest = { saleModeExpanded = false }
                    ) {
                        SaleMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label) },
                                onClick = {
                                    selectedSaleMode = mode
                                    if (mode == SaleMode.VARIABLE_SERVICE) allowVariablePrice = true
                                    if (mode == SaleMode.FIXED_SERVICE || mode == SaleMode.VARIABLE_SERVICE) {
                                        trackInventory = false
                                    }
                                    saleModeExpanded = false
                                }
                            )
                        }
                    }
                }

                if (canViewCost) {
                    OutlinedTextField(
                        value = purchasePrice,
                        onValueChange = { purchasePrice = it },
                        label = { Text("Precio de compra / costo") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = salePrice,
                    onValueChange = { salePrice = it },
                    enabled = canEditPrice,
                    label = { Text("Precio de venta *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowVariablePrice, onCheckedChange = { allowVariablePrice = it })
                    Text("Permitir precio variable al cobrar")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = trackInventory, onCheckedChange = { trackInventory = it })
                    Text("Controlar existencias en inventario")
                }

                if (trackInventory) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = stock,
                            onValueChange = { stock = it },
                            enabled = initial.id == 0L,
                            label = { Text("Existencia inicial") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minStock,
                            onValueChange = { minStock = it },
                            label = { Text("Mínimo") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("Unidad de medida (${settings.vertical.defaultUnits.joinToString(", ")})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedSaleMode == SaleMode.VARIANT || settings.vertical.supportsVariants) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sizeLabel,
                            onValueChange = { sizeLabel = it },
                            label = { Text("Talla / Tamaño") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = colorLabel,
                            onValueChange = { colorLabel = it },
                            label = { Text("Color / Sabor") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = variantsSummary,
                        onValueChange = { variantsSummary = it },
                        label = { Text("Variantes (separadas por coma)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = extraFieldValue,
                    onValueChange = { extraFieldValue = it },
                    label = { Text(settings.customVerticalExtraFieldLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val costCents = parseDecimalToCents(purchasePrice) ?: initial.purchasePriceCents
                    val priceCents = parseDecimalToCents(salePrice) ?: 0L
                    onSave(
                        initial.copy(
                            name = name,
                            description = description,
                            internalCode = internalCode,
                            barcode = barcode.takeIf { it.isNotBlank() },
                            categoryId = selectedCategoryId,
                            purchasePriceCents = costCents,
                            salePriceCents = priceCents,
                            stock = stock.toDoubleOrNull() ?: initial.stock,
                            minStock = minStock.toDoubleOrNull() ?: initial.minStock,
                            unitOfMeasure = unit,
                            saleMode = selectedSaleMode,
                            allowVariablePrice = allowVariablePrice,
                            sizeLabel = sizeLabel,
                            colorLabel = colorLabel,
                            variantsSummary = variantsSummary,
                            extraFieldValue = extraFieldValue,
                            trackInventory = trackInventory
                        ),
                        pendingAliases
                    )
                },
                enabled = name.isNotBlank() && internalCode.isNotBlank()
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun NewCategoryDialog(
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva categoría") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nombre de categoría") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onCreate(name) }, enabled = name.trim().isNotBlank()) {
                Text("Crear")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
