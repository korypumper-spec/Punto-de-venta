package com.comerciopos.app.sales

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.CartTotals
import com.comerciopos.app.data.repository.CustomerSupplierRepository
import com.comerciopos.app.data.repository.PaymentBreakdown
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.data.repository.SalesCalculator
import com.comerciopos.app.data.repository.SalesRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.CustomerEntity
import com.comerciopos.app.database.entity.ProductBarcodeEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.CartItem
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.SaleMode
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.printer.BluetoothPrinterManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class SalesUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val searchQuery: String = "",
    val selectedCategoryId: Long? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val selectedCustomer: CustomerEntity? = null,
    val cart: List<CartItem> = emptyList(),
    val globalDiscountCents: Long = 0L,
    val totals: CartTotals = CartTotals(0, 0, 0, 0, 0, 0),
    val recentSales: List<SaleWithItems> = emptyList(),
    val settings: StoreSettings = StoreSettings(),
    val canApplyDiscounts: Boolean = false,
    val canCancelSales: Boolean = false,
    val canRegisterProducts: Boolean = false,
    val isSubmitting: Boolean = false,
    val unregisteredScannedCode: String? = null,
    val variablePriceProductPrompt: ProductEntity? = null,
    val lastCompletedSale: SaleWithItems? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class SalesViewModel @Inject constructor(
    private val salesRepository: SalesRepository,
    private val productRepository: ProductAndInventoryRepository,
    customerRepository: CustomerSupplierRepository,
    settingsDataStore: SettingsDataStore,
    private val sessionManager: SessionManager,
    activeContextHolder: ActiveContextHolder,
    private val printerManager: BluetoothPrinterManager
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategoryId = MutableStateFlow<Long?>(null)
    private val _selectedCustomer = MutableStateFlow<CustomerEntity?>(null)
    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    private val _globalDiscountCents = MutableStateFlow(0L)
    private val _isSubmitting = MutableStateFlow(false)
    private val _unregisteredScannedCode = MutableStateFlow<String?>(null)
    private val _variablePriceProductPrompt = MutableStateFlow<ProductEntity?>(null)
    private val _lastCompletedSale = MutableStateFlow<SaleWithItems?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private var pendingIdempotencyKey: String = UUID.randomUUID().toString()

    val uiState: StateFlow<SalesUiState> = combine(
        activeContextHolder.activeContext,
        _searchQuery,
        _selectedCategoryId,
        productRepository.observeCategories(),
        productRepository.observeActiveProductsForBranch(),
        productRepository.observeAllBarcodes(),
        customerRepository.observeCustomers(),
        _selectedCustomer,
        _cart,
        _globalDiscountCents,
        salesRepository.observeRecentSalesForActiveBranch(100),
        settingsDataStore.settingsFlow,
        sessionManager.currentUser,
        _isSubmitting,
        _unregisteredScannedCode,
        _variablePriceProductPrompt,
        _lastCompletedSale,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val activeCtx = arr[0] as ActivePosContext
        val query = arr[1] as String
        val catId = arr[2] as Long?
        @Suppress("UNCHECKED_CAST")
        val categories = arr[3] as List<CategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val allProducts = arr[4] as List<ProductEntity>
        @Suppress("UNCHECKED_CAST")
        val barcodes = arr[5] as List<ProductBarcodeEntity>
        @Suppress("UNCHECKED_CAST")
        val customers = arr[6] as List<CustomerEntity>
        val customer = arr[7] as CustomerEntity?
        @Suppress("UNCHECKED_CAST")
        val cart = arr[8] as List<CartItem>
        val globalDiscount = arr[9] as Long
        @Suppress("UNCHECKED_CAST")
        val recentSales = arr[10] as List<SaleWithItems>
        val settings = arr[11] as StoreSettings
        val user = arr[12] as com.comerciopos.app.domain.model.UserAccount?
        val isSubmitting = arr[13] as Boolean
        val unregisteredCode = arr[14] as String?
        val variablePrompt = arr[15] as ProductEntity?
        val lastSale = arr[16] as SaleWithItems?
        val statusMsg = arr[17] as String?
        val errMsg = arr[18] as String?

        val aliasMap = barcodes.groupBy { it.productId }
        val filtered = allProducts.filter { p ->
            val matchesCategory = catId == null || p.categoryId == catId
            val q = query.trim().lowercase()
            val matchesAlias = aliasMap[p.id]?.any { it.barcode.lowercase().contains(q) } == true
            val matchesQuery = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                p.internalCode.lowercase().contains(q) ||
                (p.barcode?.lowercase()?.contains(q) == true) ||
                matchesAlias
            matchesCategory && matchesQuery
        }

        val totals = SalesCalculator.calculateTotals(
            items = cart,
            globalDiscountCents = globalDiscount,
            taxRatePercent = settings.taxRatePercent,
            taxIncludedInPrice = settings.taxIncludedInPrice
        )

        SalesUiState(
            activeContext = activeCtx,
            searchQuery = query,
            selectedCategoryId = catId,
            categories = categories,
            products = filtered,
            customers = customers,
            selectedCustomer = customer,
            cart = cart,
            globalDiscountCents = globalDiscount,
            totals = totals,
            recentSales = recentSales,
            settings = settings,
            canApplyDiscounts = user?.hasPermission(PosPermission.APPLY_DISCOUNTS, activeCtx.branchId) == true,
            canCancelSales = user?.hasPermission(PosPermission.CANCEL_SALES, activeCtx.branchId) == true,
            canRegisterProducts = user?.hasPermission(PosPermission.REGISTER_PRODUCTS, activeCtx.branchId) == true,
            isSubmitting = isSubmitting,
            unregisteredScannedCode = unregisteredCode,
            variablePriceProductPrompt = variablePrompt,
            lastCompletedSale = lastSale,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SalesUiState()
    )

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun selectCategory(categoryId: Long?) {
        _selectedCategoryId.value = categoryId
    }

    fun selectCustomer(customer: CustomerEntity?) {
        _selectedCustomer.value = customer
    }

    fun addProductToCart(product: ProductEntity, overrideUnitPriceCents: Long? = null, quantityToAdd: Double = 1.0) {
        if ((product.allowVariablePrice || product.saleMode == SaleMode.VARIABLE_SERVICE) && overrideUnitPriceCents == null) {
            _variablePriceProductPrompt.value = product
            return
        }
        if (product.trackInventory && product.stock <= 0.0) {
            _errorMessage.value = "El producto '${product.name}' está agotado en esta sucursal"
            return
        }
        val finalPrice = overrideUnitPriceCents ?: product.salePriceCents
        val variantDesc = listOf(product.sizeLabel, product.colorLabel, product.variantsSummary)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .takeIf { it.isNotBlank() }

        _cart.update { list ->
            val idx = list.indexOfFirst { it.productId == product.id && it.unitPriceCents == finalPrice }
            if (idx >= 0) {
                val existing = list[idx]
                val nextQty = existing.quantity + quantityToAdd
                if (product.trackInventory && nextQty > product.stock) {
                    _errorMessage.value = "Stock máximo alcanzado para '${product.name}' (${product.stock})"
                    return@update list
                }
                list.toMutableList().apply { set(idx, existing.copy(quantity = nextQty)) }
            } else {
                list + CartItem(
                    productId = product.id,
                    name = product.name,
                    sku = product.internalCode,
                    barcode = product.barcode,
                    unitPriceCents = finalPrice,
                    costPriceCents = product.purchasePriceCents,
                    quantity = quantityToAdd,
                    trackInventory = product.trackInventory,
                    availableStock = product.stock,
                    unitOfMeasure = product.unitOfMeasure,
                    saleMode = product.saleMode,
                    variantLabel = variantDesc
                )
            }
        }
    }

    fun confirmVariablePriceAdd(product: ProductEntity, priceCents: Long, qty: Double) {
        _variablePriceProductPrompt.value = null
        if (priceCents <= 0L || qty <= 0.0) {
            _errorMessage.value = "Ingresa un precio y cantidad válidos"
            return
        }
        addProductToCart(product, overrideUnitPriceCents = priceCents, quantityToAdd = qty)
    }

    fun dismissVariablePricePrompt() {
        _variablePriceProductPrompt.value = null
    }

    fun addByBarcode(barcode: String) {
        val clean = barcode.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val found = productRepository.findByBarcodeOrAlias(clean)
            if (found != null) {
                addProductToCart(found)
                _statusMessage.value = "Agregado: ${found.name}"
            } else {
                _unregisteredScannedCode.value = clean
            }
        }
    }

    fun dismissUnregisteredCodeAlert() {
        _unregisteredScannedCode.value = null
    }

    fun quickRegisterProductFromScannedCode(
        barcode: String,
        name: String,
        salePriceCents: Long,
        purchasePriceCents: Long,
        initialStock: Double,
        unitOfMeasure: String,
        trackInventory: Boolean
    ) {
        viewModelScope.launch {
            val newProduct = ProductEntity(
                name = name.trim(),
                internalCode = "SKU-${barcode.takeLast(8)}-${(10..99).random()}",
                barcode = barcode.trim(),
                purchasePriceCents = purchasePriceCents,
                salePriceCents = salePriceCents,
                stock = initialStock,
                minStock = 2.0,
                unitOfMeasure = unitOfMeasure.ifBlank { "PZA" },
                trackInventory = trackInventory
            )
            productRepository.saveProduct(newProduct).fold(
                onSuccess = {
                    _unregisteredScannedCode.value = null
                    val created = productRepository.findByBarcodeOrAlias(barcode)
                    if (created != null) {
                        addProductToCart(created)
                    }
                    _statusMessage.value = "Producto '${newProduct.name}' registrado y agregado al ticket"
                },
                onFailure = { err ->
                    _errorMessage.value = err.message ?: "No se pudo registrar el producto"
                }
            )
        }
    }

    fun updateCartItemQuantity(productId: Long, newQuantity: Double) {
        if (newQuantity <= 0.0) {
            removeFromCart(productId)
            return
        }
        _cart.update { list ->
            list.map { item ->
                if (item.productId == productId) {
                    if (item.trackInventory && newQuantity > item.availableStock) {
                        _errorMessage.value = "Stock disponible: ${item.availableStock}"
                        item
                    } else {
                        item.copy(quantity = newQuantity)
                    }
                } else {
                    item
                }
            }
        }
    }

    fun applyLineDiscount(productId: Long, discountCents: Long) {
        val branchId = uiState.value.activeContext.branchId
        if (!sessionManager.hasPermission(PosPermission.APPLY_DISCOUNTS, branchId)) {
            _errorMessage.value = "No tienes permiso para aplicar descuentos"
            return
        }
        _cart.update { list ->
            list.map { item ->
                if (item.productId == productId) {
                    item.copy(discountCents = discountCents.coerceIn(0L, item.grossCents))
                } else {
                    item
                }
            }
        }
    }

    fun setGlobalDiscount(discountCents: Long) {
        val branchId = uiState.value.activeContext.branchId
        if (!sessionManager.hasPermission(PosPermission.APPLY_DISCOUNTS, branchId)) {
            _errorMessage.value = "No tienes permiso para aplicar descuentos"
            return
        }
        _globalDiscountCents.value = discountCents.coerceAtLeast(0L)
    }

    fun removeFromCart(productId: Long) {
        _cart.update { list -> list.filterNot { it.productId == productId } }
    }

    fun clearCart() {
        _cart.value = emptyList()
        _globalDiscountCents.value = 0L
        _selectedCustomer.value = null
        pendingIdempotencyKey = UUID.randomUUID().toString()
    }

    fun completeSale(payment: PaymentBreakdown, autoPrint: Boolean) {
        if (_isSubmitting.value) return
        val currentState = uiState.value
        viewModelScope.launch {
            _isSubmitting.value = true
            _errorMessage.value = null
            val result = salesRepository.registerSale(
                idempotencyKey = pendingIdempotencyKey,
                items = currentState.cart,
                globalDiscountCents = currentState.globalDiscountCents,
                taxRatePercent = currentState.settings.taxRatePercent,
                taxIncludedInPrice = currentState.settings.taxIncludedInPrice,
                payment = payment,
                customerId = currentState.selectedCustomer?.id,
                customerName = currentState.selectedCustomer?.name
            )
            _isSubmitting.value = false
            result.fold(
                onSuccess = { saleWithItems ->
                    _lastCompletedSale.value = saleWithItems
                    clearCart()
                    _statusMessage.value = "Venta ${saleWithItems.sale.ticketNumber} registrada"
                    if (autoPrint) {
                        printerManager.printSaleTicket(saleWithItems, isReprint = false).onFailure { err ->
                            _errorMessage.value = "Venta guardada, pero no se pudo imprimir: ${err.message}"
                        }
                    }
                },
                onFailure = { err ->
                    _errorMessage.value = err.message ?: "No se pudo registrar la venta"
                }
            )
        }
    }

    fun reprintTicket(saleWithItems: SaleWithItems) {
        viewModelScope.launch {
            printerManager.printSaleTicket(saleWithItems, isReprint = true).fold(
                onSuccess = { _statusMessage.value = "Ticket ${saleWithItems.sale.ticketNumber} reimpreso" },
                onFailure = { err -> _errorMessage.value = err.message ?: "Error al reimprimir ticket" }
            )
        }
    }

    fun cancelSale(saleId: Long, reason: String) {
        viewModelScope.launch {
            salesRepository.cancelSale(saleId, reason).fold(
                onSuccess = { _statusMessage.value = "Venta cancelada y stock revertido" },
                onFailure = { err -> _errorMessage.value = err.message ?: "Error al cancelar venta" }
            )
        }
    }

    fun dismissLastCompletedSale() {
        _lastCompletedSale.value = null
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
