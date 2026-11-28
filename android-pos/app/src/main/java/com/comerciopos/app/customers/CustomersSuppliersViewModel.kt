package com.comerciopos.app.customers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.data.repository.CustomerSupplierRepository
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.CustomerEntity
import com.comerciopos.app.database.entity.SupplierEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CustomersSuppliersUiState(
    val customers: List<CustomerEntity> = emptyList(),
    val suppliers: List<SupplierEntity> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class CustomersSuppliersViewModel @Inject constructor(
    private val repository: CustomerSupplierRepository
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CustomersSuppliersUiState> = combine(
        repository.observeCustomers(),
        repository.observeSuppliers(),
        _statusMessage,
        _errorMessage
    ) { customers, suppliers, statusMsg, errMsg ->
        CustomersSuppliersUiState(
            customers = customers,
            suppliers = suppliers,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CustomersSuppliersUiState()
    )

    fun observeCustomerPurchases(customerId: Long): Flow<List<SaleWithItems>> =
        repository.observeCustomerPurchases(customerId)

    fun saveCustomer(customer: CustomerEntity) {
        viewModelScope.launch {
            repository.saveCustomer(customer).fold(
                onSuccess = { _statusMessage.value = "Cliente guardado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al guardar cliente" }
            )
        }
    }

    fun saveSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            repository.saveSupplier(supplier).fold(
                onSuccess = { _statusMessage.value = "Proveedor guardado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al guardar proveedor" }
            )
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
