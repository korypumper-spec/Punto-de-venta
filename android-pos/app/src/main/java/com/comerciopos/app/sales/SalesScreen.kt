package com.comerciopos.app.sales

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comerciopos.app.data.repository.PaymentBreakdown
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.SaleMode
import com.comerciopos.app.domain.model.SaleStatus
import com.comerciopos.app.ui.components.BarcodeScannerDialog
import com.comerciopos.app.ui.components.PosSoundPlayer
import com.comerciopos.app.ui.components.formatCents
import com.comerciopos.app.ui.components.formatDateTime
import com.comerciopos.app.ui.components.parseDecimalToCents

@Composable
fun SalesScreen(
    state: SalesUiState,
    viewModel: SalesViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showScanner by remember { mutableStateOf(false) }
    var showManualCodeDialog by remember { mutableStateOf(false) }
    var showQuickRegisterDialog by remember { mutableStateOf<String?>(null) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showDiscountDialog by remember { mutableStateOf(false) }
    var cancelTargetSale by remember { mutableStateOf<SaleWithItems?>(null) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            onBarcodeDetected = { code ->
                PosSoundPlayer.playBeep(state.settings.enableSounds)
                viewModel.addByBarcode(code)
            },
            onDismiss = { showScanner = false }
        )
    }

    if (showManualCodeDialog) {
        ManualBarcodeDialog(
            onSubmit = { code ->
                showManualCodeDialog = false
                viewModel.addByBarcode(code)
            },
            onDismiss = { showManualCodeDialog = false }
        )
    }

    state.unregisteredScannedCode?.let { missingCode ->
        UnregisteredBarcodeAlertDialog(
            barcode = missingCode,
            canRegisterProducts = state.canRegisterProducts,
            onRegisterProduct = {
                viewModel.dismissUnregisteredCodeAlert()
                showQuickRegisterDialog = missingCode
            },
            onDismiss = { viewModel.dismissUnregisteredCodeAlert() }
        )
    }

    showQuickRegisterDialog?.let { code ->
        QuickRegisterProductDialog(
            barcode = code,
            defaultUnit = state.settings.vertical.defaultUnits.firstOrNull() ?: "PZA",
            onConfirm = { name, saleCents, costCents, stock, unit, trackInv ->
                showQuickRegisterDialog = null
                viewModel.quickRegisterProductFromScannedCode(
                    barcode = code,
                    name = name,
                    salePriceCents = saleCents,
                    purchasePriceCents = costCents,
                    initialStock = stock,
                    unitOfMeasure = unit,
                    trackInventory = trackInv
                )
            },
            onDismiss = { showQuickRegisterDialog = null }
        )
    }

    state.variablePriceProductPrompt?.let { prod ->
        VariablePriceQuantityDialog(
            product = prod,
            currencySymbol = state.settings.currencySymbol,
            onConfirm = { priceCents, qty ->
                viewModel.confirmVariablePriceAdd(prod, priceCents, qty)
            },
            onDismiss = viewModel::dismissVariablePricePrompt
        )
    }

    if (showCheckoutDialog) {
        CheckoutPaymentDialog(
            totalCents = state.totals.totalCents,
            currencySymbol = state.settings.currencySymbol,
            customPaymentLabel = state.settings.customPaymentMethodLabel,
            isSubmitting = state.isSubmitting,
            onConfirmPayment = { payment, printTicket ->
                showCheckoutDialog = false
                viewModel.completeSale(payment, printTicket)
            },
            onDismiss = { showCheckoutDialog = false }
        )
    }

    if (showDiscountDialog) {
        GlobalDiscountDialog(
            currentDiscountCents = state.globalDiscountCents,
            onApply = { cents ->
                viewModel.setGlobalDiscount(cents)
                showDiscountDialog = false
            },
            onDismiss = { showDiscountDialog = false }
        )
    }

    cancelTargetSale?.let { target ->
        CancelSaleDialog(
            ticketNumber = target.sale.ticketNumber,
            onConfirm = { reason ->
                viewModel.cancelSale(target.sale.id, reason)
                cancelTargetSale = null
            },
            onDismiss = { cancelTargetSale = null }
        )
    }

    state.lastCompletedSale?.let { completed ->
        SaleCompletedReceiptDialog(
            saleWithItems = completed,
            currencySymbol = state.settings.currencySymbol,
            onReprint = { viewModel.reprintTicket(completed) },
            onDismiss = { viewModel.dismissLastCompletedSale() }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Caja rápida (${state.cart.sumOf { it.quantity }.let { if (it % 1.0 == 0.0) it.toInt().toString() else "%.2f".format(it) }})") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Historial de sucursal") }
                )
            }

            if (selectedTab == 0) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 760.dp
                    if (isWide) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            ProductCatalogPane(
                                state = state,
                                onSearchChange = viewModel::setSearchQuery,
                                onSelectCategory = viewModel::selectCategory,
                                onScanClick = { showScanner = true },
                                onManualCodeClick = { showManualCodeDialog = true },
                                onProductClick = {
                                    PosSoundPlayer.playBeep(state.settings.enableSounds)
                                    viewModel.addProductToCart(it)
                                },
                                modifier = Modifier.weight(1.2f).fillMaxHeight()
                            )
                            CartSummaryPane(
                                state = state,
                                onUpdateQty = viewModel::updateCartItemQuantity,
                                onRemoveItem = viewModel::removeFromCart,
                                onClearCart = viewModel::clearCart,
                                onOpenDiscount = { showDiscountDialog = true },
                                onCheckout = { showCheckoutDialog = true },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ProductCatalogPane(
                                state = state,
                                onSearchChange = viewModel::setSearchQuery,
                                onSelectCategory = viewModel::selectCategory,
                                onScanClick = { showScanner = true },
                                onManualCodeClick = { showManualCodeDialog = true },
                                onProductClick = {
                                    PosSoundPlayer.playBeep(state.settings.enableSounds)
                                    viewModel.addProductToCart(it)
                                },
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                            HorizontalDivider()
                            CartSummaryPane(
                                state = state,
                                onUpdateQty = viewModel::updateCartItemQuantity,
                                onRemoveItem = viewModel::removeFromCart,
                                onClearCart = viewModel::clearCart,
                                onOpenDiscount = { showDiscountDialog = true },
                                onCheckout = { showCheckoutDialog = true },
                                modifier = Modifier.weight(0.95f).fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                SalesHistoryList(
                    sales = state.recentSales,
                    currencySymbol = state.settings.currencySymbol,
                    dateFormat = state.settings.dateFormatPattern,
                    canCancel = state.canCancelSales,
                    onReprint = viewModel::reprintTicket,
                    onCancelClick = { cancelTargetSale = it }
                )
            }
        }
    }
}

@Composable
private fun ProductCatalogPane(
    state: SalesUiState,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (Long?) -> Unit,
    onScanClick: () -> Unit,
    onManualCodeClick: () -> Unit,
    onProductClick: (ProductEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Buscar nombre, SKU o código...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onManualCodeClick,
                modifier = Modifier.height(54.dp)
            ) {
                Icon(Icons.Default.Keyboard, contentDescription = "Código manual")
            }
            Button(
                onClick = onScanClick,
                modifier = Modifier.height(54.dp)
            ) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = "Escanear cámara")
            }
        }

        LazyRow(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = state.selectedCategoryId == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text("Todos") }
                )
            }
            items(state.categories, key = { it.id }) { cat ->
                FilterChip(
                    selected = state.selectedCategoryId == cat.id,
                    onClick = { onSelectCategory(cat.id) },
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
                Text("No hay productos que coincidan con la búsqueda.")
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(state.products, key = { it.id }) { product ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onProductClick(product) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = product.name,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val stockInfo = if (product.trackInventory) {
                                    "Stock ${state.activeContext.branchName}: ${product.stock} ${product.unitOfMeasure}"
                                } else {
                                    product.saleMode.label
                                }
                                Text(
                                    text = "${product.internalCode} · $stockInfo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = if (product.allowVariablePrice || product.saleMode == SaleMode.VARIABLE_SERVICE) {
                                    "Variable"
                                } else {
                                    formatCents(product.salePriceCents, state.settings.currencySymbol)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CartSummaryPane(
    state: SalesUiState,
    onUpdateQty: (Long, Double) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onClearCart: () -> Unit,
    onOpenDiscount: () -> Unit,
    onCheckout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sym = state.settings.currencySymbol
    Column(modifier = modifier.padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Ticket (${state.activeContext.posTerminalName})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (state.cart.isNotEmpty()) {
                OutlinedButton(onClick = onClearCart) {
                    Text("Vaciar")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.cart.isEmpty()) {
                item {
                    Text(
                        text = "Agrega productos tocando el catálogo o escaneando su código de barras.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else {
                items(state.cart, key = { "${it.productId}_${it.unitPriceCents}" }) { item ->
                    val step = if (item.saleMode == SaleMode.WEIGHT || item.saleMode == SaleMode.VOLUME) 0.5 else 1.0
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val variantTxt = item.variantLabel?.let { " · $it" }.orEmpty()
                                Text(
                                    text = "${formatCents(item.unitPriceCents, sym)} / ${item.unitOfMeasure}$variantTxt",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onUpdateQty(item.productId, item.quantity - step) }) {
                                Icon(Icons.Default.Remove, contentDescription = "Restar")
                            }
                            Text(
                                text = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else "%.2f".format(item.quantity),
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { onUpdateQty(item.productId, item.quantity + step) }) {
                                Icon(Icons.Default.Add, contentDescription = "Sumar")
                            }
                            Text(
                                text = formatCents(item.lineTotalCents, sym),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(onClick = { onRemoveItem(item.productId) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Subtotal:")
            Text(formatCents(state.totals.subtotalCents, sym))
        }
        if (state.totals.totalDiscountCents > 0L) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Descuento:")
                Text("-${formatCents(state.totals.totalDiscountCents, sym)}", color = MaterialTheme.colorScheme.error)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Impuesto (${state.settings.taxRatePercent}%):")
            Text(formatCents(state.totals.taxCents, sym))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("TOTAL", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = formatCents(state.totals.totalCents, sym),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.canApplyDiscounts) {
                OutlinedButton(
                    onClick = onOpenDiscount,
                    enabled = state.cart.isNotEmpty(),
                    modifier = Modifier.weight(0.45f).height(52.dp)
                ) {
                    Text("Descuento")
                }
            }
            Button(
                onClick = onCheckout,
                enabled = state.cart.isNotEmpty() && !state.isSubmitting,
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text("COBRAR", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ManualBarcodeDialog(
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buscar por código", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("Código de barras o SKU") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onSubmit(code) }, enabled = code.trim().isNotBlank()) {
                Text("Agregar")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun UnregisteredBarcodeAlertDialog(
    barcode: String,
    canRegisterProducts: Boolean,
    onRegisterProduct: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Código no registrado", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("El código escaneado ($barcode) no está registrado en el catálogo.")
                if (canRegisterProducts) {
                    Text("¿Deseas registrarlo ahora mismo y agregarlo al carrito?")
                }
            }
        },
        confirmButton = {
            if (canRegisterProducts) {
                Button(onClick = onRegisterProduct) {
                    Text("Registrar producto")
                }
            } else {
                Button(onClick = onDismiss) { Text("Entendido") }
            }
        },
        dismissButton = {
            if (canRegisterProducts) {
                OutlinedButton(onClick = onDismiss) { Text("Cerrar") }
            }
        }
    )
}

@Composable
private fun QuickRegisterProductDialog(
    barcode: String,
    defaultUnit: String,
    onConfirm: (name: String, saleCents: Long, costCents: Long, stock: Double, unit: String, trackInv: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var salePrice by remember { mutableStateOf("") }
    var costPrice by remember { mutableStateOf("0.00") }
    var stock by remember { mutableStateOf("10") }
    var unit by remember { mutableStateOf(defaultUnit) }
    var trackInv by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registro rápido ($barcode)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre del producto") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = salePrice,
                        onValueChange = { salePrice = it },
                        label = { Text("Precio venta") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = costPrice,
                        onValueChange = { costPrice = it },
                        label = { Text("Costo") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stock,
                        onValueChange = { stock = it },
                        label = { Text("Stock inicial") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Unidad") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = trackInv, onCheckedChange = { trackInv = it })
                    Text("Controlar inventario")
                }
            }
        },
        confirmButton = {
            val sCents = parseDecimalToCents(salePrice)
            Button(
                onClick = {
                    onConfirm(
                        name,
                        sCents ?: 0L,
                        parseDecimalToCents(costPrice) ?: 0L,
                        stock.toDoubleOrNull() ?: 0.0,
                        unit,
                        trackInv
                    )
                },
                enabled = name.trim().isNotBlank() && sCents != null && sCents > 0L
            ) {
                Text("Guardar y agregar")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun VariablePriceQuantityDialog(
    product: ProductEntity,
    currencySymbol: String,
    onConfirm: (priceCents: Long, qty: Double) -> Unit,
    onDismiss: () -> Unit
) {
    var priceStr by remember { mutableStateOf("%.2f".format(product.salePriceCents / 100.0)) }
    var qtyStr by remember { mutableStateOf("1") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(product.name, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Artículo con precio variable o servicio (${product.unitOfMeasure})")
                OutlinedTextField(
                    value = priceStr,
                    onValueChange = { priceStr = it },
                    label = { Text("Precio unitario ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = qtyStr,
                    onValueChange = { qtyStr = it },
                    label = { Text("Cantidad (${product.unitOfMeasure})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val pCents = parseDecimalToCents(priceStr) ?: 0L
            val qty = qtyStr.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onConfirm(pCents, qty) },
                enabled = pCents > 0L && qty > 0.0
            ) { Text("Agregar al ticket") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun CheckoutPaymentDialog(
    totalCents: Long,
    currencySymbol: String,
    customPaymentLabel: String,
    isSubmitting: Boolean,
    onConfirmPayment: (PaymentBreakdown, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
    var cashInput by remember { mutableStateOf("%.2f".format(totalCents / 100.0)) }
    var cardInput by remember { mutableStateOf("0.00") }
    var transferInput by remember { mutableStateOf("0.00") }
    var otherInput by remember { mutableStateOf("0.00") }
    var printTicket by remember { mutableStateOf(true) }

    val cashCents = parseDecimalToCents(cashInput) ?: 0L
    val cardCents = parseDecimalToCents(cardInput) ?: 0L
    val transferCents = parseDecimalToCents(transferInput) ?: 0L
    val otherCents = parseDecimalToCents(otherInput) ?: 0L

    val paidTotal = when (selectedMethod) {
        PaymentMethod.CASH -> cashCents
        PaymentMethod.CARD -> totalCents
        PaymentMethod.TRANSFER -> totalCents
        PaymentMethod.OTHER -> totalCents
        PaymentMethod.MIXED -> cashCents + cardCents + transferCents + otherCents
    }
    val changeCents = (paidTotal - totalCents).coerceAtLeast(0L)
    val isValid = paidTotal >= totalCents && totalCents > 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cobrar ${formatCents(totalCents, currencySymbol)}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PaymentMethod.entries) { method ->
                        val label = if (method == PaymentMethod.OTHER) customPaymentLabel else method.label
                        FilterChip(
                            selected = selectedMethod == method,
                            onClick = { selectedMethod = method },
                            label = { Text(label) }
                        )
                    }
                }

                when (selectedMethod) {
                    PaymentMethod.CASH -> {
                        OutlinedTextField(
                            value = cashInput,
                            onValueChange = { cashInput = it },
                            label = { Text("Efectivo recibido") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    PaymentMethod.MIXED -> {
                        OutlinedTextField(
                            value = cashInput,
                            onValueChange = { cashInput = it },
                            label = { Text("Efectivo") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = cardInput,
                            onValueChange = { cardInput = it },
                            label = { Text("Tarjeta") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = transferInput,
                            onValueChange = { transferInput = it },
                            label = { Text("Transferencia") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = otherInput,
                            onValueChange = { otherInput = it },
                            label = { Text(customPaymentLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> {
                        Text("Importe exacto por ${selectedMethod.label}: ${formatCents(totalCents, currencySymbol)}")
                    }
                }

                Text(
                    text = "Cambio: ${formatCents(changeCents, currencySymbol)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = printTicket, onCheckedChange = { printTicket = it })
                    Text("Imprimir ticket por Bluetooth")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val breakdown = PaymentBreakdown(
                        method = selectedMethod,
                        cashAmountCents = if (selectedMethod == PaymentMethod.CASH || selectedMethod == PaymentMethod.MIXED) cashCents else 0L,
                        cardAmountCents = if (selectedMethod == PaymentMethod.MIXED) cardCents else if (selectedMethod == PaymentMethod.CARD) totalCents else 0L,
                        transferAmountCents = if (selectedMethod == PaymentMethod.MIXED) transferCents else if (selectedMethod == PaymentMethod.TRANSFER) totalCents else 0L,
                        otherAmountCents = if (selectedMethod == PaymentMethod.MIXED) otherCents else if (selectedMethod == PaymentMethod.OTHER) totalCents else 0L,
                        amountReceivedCents = paidTotal
                    )
                    onConfirmPayment(breakdown, printTicket)
                },
                enabled = isValid && !isSubmitting
            ) {
                Text("Registrar venta")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun GlobalDiscountDialog(
    currentDiscountCents: Long,
    onApply: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var amountStr by remember { mutableStateOf("%.2f".format(currentDiscountCents / 100.0)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Descuento global de venta") },
        text = {
            OutlinedTextField(
                value = amountStr,
                onValueChange = { amountStr = it },
                label = { Text("Monto de descuento") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onApply(parseDecimalToCents(amountStr) ?: 0L) }) {
                Text("Aplicar")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun CancelSaleDialog(
    ticketNumber: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cancelar venta $ticketNumber") },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text("Motivo de cancelación") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason) },
                enabled = reason.trim().isNotBlank()
            ) { Text("Confirmar cancelación") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Volver") }
        }
    )
}

@Composable
private fun SaleCompletedReceiptDialog(
    saleWithItems: SaleWithItems,
    currencySymbol: String,
    onReprint: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Venta completada", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sucursal: ${saleWithItems.sale.branchName} · ${saleWithItems.sale.posTerminalName}")
                Text("Ticket: ${saleWithItems.sale.ticketNumber}")
                Text("Total: ${formatCents(saleWithItems.sale.totalCents, currencySymbol)}")
                Text("Método: ${saleWithItems.sale.paymentMethod.label}")
                Text("Cambio: ${formatCents(saleWithItems.sale.changeCents, currencySymbol)}")
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Nueva venta") }
        },
        dismissButton = {
            OutlinedButton(onClick = onReprint) {
                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Reimprimir")
            }
        }
    )
}

@Composable
private fun SalesHistoryList(
    sales: List<SaleWithItems>,
    currencySymbol: String,
    dateFormat: String,
    canCancel: Boolean,
    onReprint: (SaleWithItems) -> Unit,
    onCancelClick: (SaleWithItems) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (sales.isEmpty()) {
            item {
                Text("No hay ventas registradas todavía en esta sucursal.")
            }
        } else {
            items(sales, key = { it.sale.id }) { entry ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.sale.ticketNumber, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${formatDateTime(entry.sale.createdAtEpochMillis, dateFormat)} · ${entry.sale.posTerminalName} · ${entry.sale.cashierName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${entry.sale.paymentMethod.label} · ${entry.sale.status.label} · ${entry.items.size} partidas",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatCents(entry.sale.totalCents, currencySymbol),
                                fontWeight = FontWeight.Bold
                            )
                            Row {
                                IconButton(onClick = { onReprint(entry) }) {
                                    Icon(Icons.Default.Print, contentDescription = "Reimprimir")
                                }
                                if (canCancel && entry.sale.status == SaleStatus.COMPLETED) {
                                    IconButton(onClick = { onCancelClick(entry) }) {
                                        Icon(Icons.Default.Cancel, contentDescription = "Cancelar venta", tint = MaterialTheme.colorScheme.error)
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
