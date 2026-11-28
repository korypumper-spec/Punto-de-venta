package com.comerciopos.app.central

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.AuthAndUserRepository
import com.comerciopos.app.data.repository.CashRegisterRepository
import com.comerciopos.app.data.repository.CentralAnalyticsReport
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.data.repository.ReportRepository
import com.comerciopos.app.data.repository.SalesRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.database.entity.SyncOutboxEntity
import com.comerciopos.app.database.entity.SyncStateEntity
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.domain.model.UserAccount
import com.comerciopos.app.reports.ReportPeriodFilter
import com.comerciopos.app.sync.SyncEngine
import com.comerciopos.app.sync.SyncUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class CentralAdminUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val periodFilter: ReportPeriodFilter = ReportPeriodFilter.MONTH,
    val branchFilterId: Long? = null,
    val terminalFilterId: Long? = null,
    val userFilterId: Long? = null,
    val categoryFilterId: Long? = null,
    val centralReport: CentralAnalyticsReport? = null,
    val branches: List<BranchEntity> = emptyList(),
    val terminals: List<PosTerminalEntity> = emptyList(),
    val users: List<UserAccount> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val syncOutbox: List<SyncOutboxEntity> = emptyList(),
    val syncStateRecord: SyncStateEntity? = null,
    val syncUiState: SyncUiState = SyncUiState(),
    val settings: StoreSettings = StoreSettings(),
    val canManageBranches: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CentralAdminViewModel @Inject constructor(
    private val organizationRepository: OrganizationRepository,
    private val reportRepository: ReportRepository,
    private val syncEngine: SyncEngine,
    private val activeContextHolder: ActiveContextHolder,
    salesRepository: SalesRepository,
    productRepository: ProductAndInventoryRepository,
    cashRegisterRepository: CashRegisterRepository,
    authRepository: AuthAndUserRepository,
    settingsDataStore: SettingsDataStore,
    sessionManager: SessionManager
) : ViewModel() {

    private val _periodFilter = MutableStateFlow(ReportPeriodFilter.MONTH)
    private val _branchFilterId = MutableStateFlow<Long?>(null)
    private val _terminalFilterId = MutableStateFlow<Long?>(null)
    private val _userFilterId = MutableStateFlow<Long?>(null)
    private val _categoryFilterId = MutableStateFlow<Long?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val branchesFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeBranches(ctx.companyId)
    }
    private val terminalsFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeTerminals(ctx.companyId)
    }
    private val outboxFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        syncEngine.observeOutbox(ctx.companyId)
    }
    private val syncStateFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        syncEngine.observeSyncState(ctx.companyId)
    }

    val uiState: StateFlow<CentralAdminUiState> = combine(
        activeContextHolder.activeContext,
        _periodFilter,
        _branchFilterId,
        _terminalFilterId,
        _userFilterId,
        _categoryFilterId,
        branchesFlow,
        terminalsFlow,
        salesRepository.observeRecentSalesForCompany(3000),
        productRepository.observeCompanyMovements(3000),
        productRepository.observeAllProductsForBranch(),
        productRepository.observeAllBranchInventories(),
        cashRegisterRepository.observeAllShiftsForCompany(),
        authRepository.observeUsers(),
        productRepository.observeAllCategories(),
        outboxFlow,
        syncStateFlow,
        syncEngine.syncUiState,
        settingsDataStore.settingsFlow,
        sessionManager.currentUser,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val ctx = arr[0] as ActivePosContext
        val period = arr[1] as ReportPeriodFilter
        val branchFilter = arr[2] as Long?
        val termFilter = arr[3] as Long?
        val userFilter = arr[4] as Long?
        val catFilter = arr[5] as Long?
        @Suppress("UNCHECKED_CAST")
        val branches = arr[6] as List<BranchEntity>
        @Suppress("UNCHECKED_CAST")
        val terminals = arr[7] as List<PosTerminalEntity>
        @Suppress("UNCHECKED_CAST")
        val allSales = arr[8] as List<SaleWithItems>
        @Suppress("UNCHECKED_CAST")
        val movements = arr[9] as List<InventoryMovementEntity>
        @Suppress("UNCHECKED_CAST")
        val products = arr[10] as List<ProductEntity>
        @Suppress("UNCHECKED_CAST")
        val branchInventories = arr[11] as List<BranchInventoryEntity>
        @Suppress("UNCHECKED_CAST")
        val shifts = arr[12] as List<CashShiftEntity>
        @Suppress("UNCHECKED_CAST")
        val users = arr[13] as List<UserAccount>
        @Suppress("UNCHECKED_CAST")
        val categories = arr[14] as List<CategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val outbox = arr[15] as List<SyncOutboxEntity>
        val syncRecord = arr[16] as SyncStateEntity?
        val syncUi = arr[17] as SyncUiState
        val settings = arr[18] as StoreSettings
        val currentUser = arr[19] as UserAccount?
        val statusMsg = arr[20] as String?
        val errMsg = arr[21] as String?

        val (startMs, endMs) = computePeriodBounds(period)
        val report = reportRepository.buildCentralReport(
            periodLabel = period.label,
            allSales = allSales,
            movements = movements,
            branches = branches,
            terminals = terminals,
            products = products,
            branchInventories = branchInventories,
            shifts = shifts,
            startMillis = startMs,
            endMillis = endMs,
            branchFilterId = branchFilter,
            terminalFilterId = termFilter,
            userFilterId = userFilter,
            categoryFilterId = catFilter
        )

        CentralAdminUiState(
            activeContext = ctx,
            periodFilter = period,
            branchFilterId = branchFilter,
            terminalFilterId = termFilter,
            userFilterId = userFilter,
            categoryFilterId = catFilter,
            centralReport = report,
            branches = branches,
            terminals = terminals,
            users = users,
            categories = categories,
            syncOutbox = outbox,
            syncStateRecord = syncRecord,
            syncUiState = syncUi,
            settings = settings,
            canManageBranches = currentUser?.hasPermission(PosPermission.MANAGE_BRANCHES) == true,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CentralAdminUiState()
    )

    fun setPeriodFilter(period: ReportPeriodFilter) {
        if (period != ReportPeriodFilter.CUSTOM) _periodFilter.value = period
    }

    fun setBranchFilter(branchId: Long?) {
        _branchFilterId.value = branchId
        _terminalFilterId.value = null
    }

    fun setTerminalFilter(terminalId: Long?) {
        _terminalFilterId.value = terminalId
    }

    fun setUserFilter(userId: Long?) {
        _userFilterId.value = userId
    }

    fun setCategoryFilter(categoryId: Long?) {
        _categoryFilterId.value = categoryId
    }

    fun saveBranch(branch: BranchEntity) {
        viewModelScope.launch {
            organizationRepository.saveBranch(branch).fold(
                onSuccess = { _statusMessage.value = "Sucursal '${branch.commercialName}' guardada" },
                onFailure = { _errorMessage.value = it.message ?: "Error al guardar sucursal" }
            )
        }
    }

    fun toggleBranchActive(branch: BranchEntity) {
        viewModelScope.launch {
            organizationRepository.setBranchActive(branch.id, !branch.isActive).fold(
                onSuccess = {
                    _statusMessage.value = if (!branch.isActive) "Sucursal activada" else "Sucursal desactivada"
                },
                onFailure = { _errorMessage.value = it.message ?: "Error al cambiar estado de sucursal" }
            )
        }
    }

    fun savePosTerminal(terminal: PosTerminalEntity) {
        viewModelScope.launch {
            organizationRepository.savePosTerminal(terminal).fold(
                onSuccess = { _statusMessage.value = "Punto de venta '${terminal.name}' guardado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al guardar punto de venta" }
            )
        }
    }

    fun triggerSyncNow() {
        viewModelScope.launch {
            syncEngine.syncNow(manual = true).fold(
                onSuccess = { _statusMessage.value = it },
                onFailure = { _errorMessage.value = it.message ?: "Error al sincronizar" }
            )
        }
    }

    fun switchActiveContext(branchId: Long, terminalId: Long?) {
        viewModelScope.launch {
            activeContextHolder.switchContext(branchId, terminalId).fold(
                onSuccess = { ctx -> _statusMessage.value = "Contexto cambiado a ${ctx.branchName} · ${ctx.posTerminalName}" },
                onFailure = { _errorMessage.value = it.message ?: "No se pudo cambiar de sucursal" }
            )
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    private fun computePeriodBounds(filter: ReportPeriodFilter): Pair<Long, Long> {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        return when (filter) {
            ReportPeriodFilter.TODAY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis to now
            }
            ReportPeriodFilter.WEEK -> (now - 7L * 86_400_000L) to now
            ReportPeriodFilter.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis to now
            }
            ReportPeriodFilter.CUSTOM -> (now - 30L * 86_400_000L) to now
        }
    }
}
