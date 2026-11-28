package com.comerciopos.app.transfers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.data.repository.TransferItemRequest
import com.comerciopos.app.data.repository.TransferRepository
import com.comerciopos.app.database.dao.TransferWithItems
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.ActivePosContext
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

data class TransfersUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val transfers: List<TransferWithItems> = emptyList(),
    val branches: List<BranchEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val canCreate: Boolean = false,
    val canAuthorize: Boolean = false,
    val canReceive: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransfersViewModel @Inject constructor(
    private val transferRepository: TransferRepository,
    organizationRepository: OrganizationRepository,
    productRepository: ProductAndInventoryRepository,
    activeContextHolder: ActiveContextHolder,
    sessionManager: SessionManager
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val branchesFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeActiveBranches(ctx.companyId)
    }

    val uiState: StateFlow<TransfersUiState> = combine(
        activeContextHolder.activeContext,
        transferRepository.observeTransfers(),
        branchesFlow,
        productRepository.observeActiveProductsForBranch(),
        sessionManager.currentUser,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val ctx = arr[0] as ActivePosContext
        @Suppress("UNCHECKED_CAST")
        val transfers = arr[1] as List<TransferWithItems>
        @Suppress("UNCHECKED_CAST")
        val branches = arr[2] as List<BranchEntity>
        @Suppress("UNCHECKED_CAST")
        val products = (arr[3] as List<ProductEntity>).filter { it.trackInventory }
        val user = arr[4] as UserAccount?
        val statusMsg = arr[5] as String?
        val errMsg = arr[6] as String?

        TransfersUiState(
            activeContext = ctx,
            transfers = transfers,
            branches = branches,
            products = products,
            canCreate = user?.hasPermission(PosPermission.CREATE_TRANSFERS) == true,
            canAuthorize = user?.hasPermission(PosPermission.AUTHORIZE_TRANSFERS) == true,
            canReceive = user?.hasPermission(PosPermission.AUTHORIZE_TRANSFERS) == true ||
                user?.hasPermission(PosPermission.MODIFY_INVENTORY) == true,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TransfersUiState()
    )

    fun createTransfer(
        sourceBranchId: Long,
        targetBranchId: Long,
        items: List<TransferItemRequest>,
        notes: String
    ) {
        viewModelScope.launch {
            transferRepository.createTransfer(
                sourceBranchId = sourceBranchId,
                targetBranchId = targetBranchId,
                items = items,
                notes = notes,
                submitForAuth = true
            ).fold(
                onSuccess = { created -> _statusMessage.value = "Traspaso ${created.transfer.folio} creado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al crear traspaso" }
            )
        }
    }

    fun authorizeTransfer(transferId: Long) {
        viewModelScope.launch {
            transferRepository.authorizeTransfer(transferId).fold(
                onSuccess = { _statusMessage.value = "Traspaso autorizado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al autorizar traspaso" }
            )
        }
    }

    fun dispatchTransfer(transferId: Long) {
        viewModelScope.launch {
            transferRepository.dispatchTransfer(transferId).fold(
                onSuccess = { _statusMessage.value = "Traspaso despachado (existencia descontada de origen)" },
                onFailure = { _errorMessage.value = it.message ?: "Error al despachar traspaso" }
            )
        }
    }

    fun receiveTransfer(
        transferId: Long,
        receivedQuantitiesByItemId: Map<Long, Double>,
        discrepancyNotes: String
    ) {
        viewModelScope.launch {
            transferRepository.receiveTransfer(transferId, receivedQuantitiesByItemId, discrepancyNotes).fold(
                onSuccess = { _statusMessage.value = "Mercancía recibida en destino" },
                onFailure = { _errorMessage.value = it.message ?: "Error al recibir traspaso" }
            )
        }
    }

    fun cancelTransfer(transferId: Long, reason: String) {
        viewModelScope.launch {
            transferRepository.cancelTransfer(transferId, reason).fold(
                onSuccess = { _statusMessage.value = "Traspaso cancelado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al cancelar traspaso" }
            )
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
