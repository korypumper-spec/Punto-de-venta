package com.comerciopos.app.products

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.ProductBarcodeEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.domain.model.UserAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProductsUiState(
    val searchQuery: String = "",
    val selectedCategoryId: Long? = null,
    val products: List<ProductEntity> = emptyList(),
    val barcodesByProductId: Map<Long, List<ProductBarcodeEntity>> = emptyMap(),
    val categories: List<CategoryEntity> = emptyList(),
    val settings: StoreSettings = StoreSettings(),
    val canRegisterProducts: Boolean = false,
    val canModifyPrices: Boolean = false,
    val canViewCosts: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class ProductsViewModel @Inject constructor(
    private val repository: ProductAndInventoryRepository,
    settingsDataStore: SettingsDataStore,
    sessionManager: SessionManager
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategoryId = MutableStateFlow<Long?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProductsUiState> = combine(
        _searchQuery,
        _selectedCategoryId,
        repository.observeAllProductsForBranch(),
        repository.observeAllBarcodes(),
        repository.observeAllCategories(),
        settingsDataStore.settingsFlow,
        sessionManager.currentUser,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val query = arr[0] as String
        val catId = arr[1] as Long?
        @Suppress("UNCHECKED_CAST")
        val allProducts = arr[2] as List<ProductEntity>
        @Suppress("UNCHECKED_CAST")
        val allBarcodes = arr[3] as List<ProductBarcodeEntity>
        @Suppress("UNCHECKED_CAST")
        val categories = arr[4] as List<CategoryEntity>
        val settings = arr[5] as StoreSettings
        val user = arr[6] as UserAccount?
        val statusMsg = arr[7] as String?
        val errMsg = arr[8] as String?

        val barcodeMap = allBarcodes.groupBy { it.productId }
        val q = query.trim().lowercase()
        val filtered = allProducts.filter { p ->
            val catOk = catId == null || p.categoryId == catId
            val aliases = barcodeMap[p.id].orEmpty()
            val qOk = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                p.internalCode.lowercase().contains(q) ||
                (p.barcode?.lowercase()?.contains(q) == true) ||
                aliases.any { it.barcode.lowercase().contains(q) } ||
                p.extraFieldValue.lowercase().contains(q)
            catOk && qOk
        }

        ProductsUiState(
            searchQuery = query,
            selectedCategoryId = catId,
            products = filtered,
            barcodesByProductId = barcodeMap,
            categories = categories,
            settings = settings,
            canRegisterProducts = user?.hasPermission(PosPermission.REGISTER_PRODUCTS) == true,
            canModifyPrices = user?.hasPermission(PosPermission.MODIFY_PRICES) == true,
            canViewCosts = user?.hasPermission(PosPermission.VIEW_COSTS) == true,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProductsUiState()
    )

    fun observeProductHistory(productId: Long) = repository.observeMovementsForProduct(productId)

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun selectCategory(id: Long?) {
        _selectedCategoryId.value = id
    }

    fun createCategory(name: String) {
        viewModelScope.launch {
            repository.createCategory(name).fold(
                onSuccess = { _statusMessage.value = "Categoría '$name' creada" },
                onFailure = { _errorMessage.value = it.message ?: "Error al crear categoría" }
            )
        }
    }

    fun saveProduct(product: ProductEntity, alternativeBarcodes: List<String> = emptyList()) {
        viewModelScope.launch {
            repository.saveProduct(product, alternativeBarcodes).fold(
                onSuccess = { _statusMessage.value = "Producto guardado correctamente" },
                onFailure = { _errorMessage.value = it.message ?: "Error al guardar producto" }
            )
        }
    }

    fun addAlternativeBarcode(productId: Long, barcode: String, label: String = "Alternativo") {
        viewModelScope.launch {
            repository.addAlternativeBarcode(productId, barcode, label).fold(
                onSuccess = { _statusMessage.value = "Código alternativo agregado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al agregar código" }
            )
        }
    }

    fun removeAlternativeBarcode(barcodeEntryId: Long) {
        viewModelScope.launch {
            repository.removeAlternativeBarcode(barcodeEntryId).fold(
                onSuccess = { _statusMessage.value = "Código alternativo eliminado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al eliminar código" }
            )
        }
    }

    fun duplicateProduct(productId: Long) {
        viewModelScope.launch {
            repository.duplicateProduct(productId).fold(
                onSuccess = { _statusMessage.value = "Producto duplicado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al duplicar" }
            )
        }
    }

    fun toggleProductActive(product: ProductEntity) {
        viewModelScope.launch {
            repository.setProductActive(product.id, !product.isActive).fold(
                onSuccess = {
                    _statusMessage.value = if (!product.isActive) "Producto activado" else "Producto desactivado"
                },
                onFailure = { _errorMessage.value = it.message ?: "Error al cambiar estado" }
            )
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
