package com.comerciopos.app.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.UserAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class InventoryUiState(
    val selectedBranchId: Long = 1L,
    val accessibleBranches: List<BranchEntity> = emptyList(),
    val trackedProducts: List<ProductEntity> = emptyList(),
    val lowStockProducts: List<ProductEntity> = emptyList(),
    val outOfStockProducts: List<ProductEntity> = emptyList(),
    val recentMovements: List<InventoryMovementEntity> = emptyList(),
    val canModifyInventory: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryViewModel @Inject constructor(
    private val repository: ProductAndInventoryRepository,
    organizationRepository: OrganizationRepository,
    private val activeContextHolder: ActiveContextHolder,
    sessionManager: SessionManager
) : ViewModel() {

    private val _selectedBranchOverrideId = MutableStateFlow<Long?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val branchesFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeActiveBranches(ctx.companyId)
    }

    private val effectiveBranchIdFlow = combine(
        activeContextHolder.activeContext,
        _selectedBranchOverrideId
    ) { ctx, overrideId -> overrideId ?: ctx.branchId }

    private val branchProductsFlow = effectiveBranchIdFlow.flatMapLatest { branchId ->
        repository.observeActiveProductsForBranch(branchId)
    }

    val uiState: StateFlow<InventoryUiState> = combine(
        effectiveBranchIdFlow,
        branchesFlow,
        branchProductsFlow,
        repository.observeCompanyMovements(300),
        sessionManager.currentUser,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val branchId = arr[0] as Long
        @Suppress("UNCHECKED_CAST")
        val allBranches = arr[1] as List<BranchEntity>
        @Suppress("UNCHECKED_CAST")
        val tracked = (arr[2] as List<ProductEntity>).filter { it.trackInventory }
        @Suppress("UNCHECKED_CAST")
        val companyMovements = arr[3] as List<InventoryMovementEntity>
        val user = arr[4] as UserAccount?
        val statusMsg = arr[5] as String?
        val errMsg = arr[6] as String?

        val accessibleBranches = if (user != null) {
            allBranches.filter { user.canAccessBranch(it.id) }
        } else {
            allBranches
        }
        val low = tracked.filter { it.stock <= it.minStock }.sortedBy { it.stock }
        val out = tracked.filter { it.stock <= 0.0 }
        val branchMovements = companyMovements.filter { it.branchId == branchId }

        InventoryUiState(
            selectedBranchId = branchId,
            accessibleBranches = accessibleBranches,
            trackedProducts = tracked,
            lowStockProducts = low,
            outOfStockProducts = out,
            recentMovements = branchMovements,
            canModifyInventory = user?.hasPermission(PosPermission.MODIFY_INVENTORY, branchId) == true,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = InventoryUiState()
    )

    fun selectBranch(branchId: Long) {
        _selectedBranchOverrideId.value = branchId
    }

    fun adjustInventory(productId: Long, type: InventoryMovementType, quantity: Double, reason: String) {
        val branchId = uiState.value.selectedBranchId
        viewModelScope.launch {
            repository.adjustInventory(productId, type, quantity, reason, branchIdOverride = branchId).fold(
                onSuccess = { _statusMessage.value = "Movimiento de inventario registrado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al ajustar inventario" }
            )
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
