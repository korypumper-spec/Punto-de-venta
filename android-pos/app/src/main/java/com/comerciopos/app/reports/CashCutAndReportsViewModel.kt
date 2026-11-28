package com.comerciopos.app.reports

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.CashRegisterRepository
import com.comerciopos.app.data.repository.LiveShiftSummary
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.data.repository.ReportRepository
import com.comerciopos.app.data.repository.SalesAnalyticsReport
import com.comerciopos.app.data.repository.SalesRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.CashMovementEntity
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.CashMovementType
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.domain.model.UserAccount
import com.comerciopos.app.printer.BluetoothPrinterManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

enum class ReportPeriodFilter(val label: String) {
    TODAY("Hoy"),
    WEEK("Últimos 7 días"),
    MONTH("Este mes"),
    CUSTOM("Personalizado")
}

data class CashRegisterUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val openShift: CashShiftEntity? = null,
    val liveSummary: LiveShiftSummary? = null,
    val openShiftMovements: List<CashMovementEntity> = emptyList(),
    val branchShiftHistory: List<CashShiftEntity> = emptyList(),
    val companyShiftHistory: List<CashShiftEntity> = emptyList(),
    val otherBranchTerminals: List<PosTerminalEntity> = emptyList(),
    val canViewConsolidatedShifts: Boolean = false,
    val settings: StoreSettings = StoreSettings(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class ReportsUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val periodFilter: ReportPeriodFilter = ReportPeriodFilter.TODAY,
    val customStartMillis: Long = System.currentTimeMillis() - 7L * 86_400_000L,
    val customEndMillis: Long = System.currentTimeMillis(),
    val report: SalesAnalyticsReport? = null,
    val availableInventoryProducts: List<ProductEntity> = emptyList(),
    val outOfStockProducts: List<ProductEntity> = emptyList(),
    val shiftHistory: List<CashShiftEntity> = emptyList(),
    val settings: StoreSettings = StoreSettings(),
    val canViewProfits: Boolean = false,
    val exportedFileUri: Uri? = null,
    val exportedMimeType: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CashCutAndReportsViewModel @Inject constructor(
    private val cashRegisterRepository: CashRegisterRepository,
    private val reportRepository: ReportRepository,
    private val organizationRepository: OrganizationRepository,
    private val activeContextHolder: ActiveContextHolder,
    salesRepository: SalesRepository,
    productRepository: ProductAndInventoryRepository,
    settingsDataStore: SettingsDataStore,
    sessionManager: SessionManager,
    private val printerManager: BluetoothPrinterManager
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _periodFilter = MutableStateFlow(ReportPeriodFilter.TODAY)
    private val _customRange = MutableStateFlow(
        (System.currentTimeMillis() - 7L * 86_400_000L) to System.currentTimeMillis()
    )
    private val _exportedFile = MutableStateFlow<Pair<Uri, String>?>(null)

    private val openShiftMovementsFlow = cashRegisterRepository.observeOpenShift()
        .flatMapLatest { shift ->
            if (shift == null) flowOf(emptyList())
            else cashRegisterRepository.observeShiftMovements(shift.id)
        }

    private val branchTerminalsFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeActiveTerminalsByBranch(ctx.branchId)
    }

    val cashUiState: StateFlow<CashRegisterUiState> = combine(
        activeContextHolder.activeContext,
        cashRegisterRepository.observeOpenShift(),
        openShiftMovementsFlow,
        cashRegisterRepository.observeAllShiftsForBranch(),
        cashRegisterRepository.observeAllShiftsForCompany(),
        branchTerminalsFlow,
        salesRepository.observeRecentSalesForActiveBranch(500),
        settingsDataStore.settingsFlow,
        sessionManager.currentUser,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val ctx = arr[0] as ActivePosContext
        val openShift = arr[1] as CashShiftEntity?
        @Suppress("UNCHECKED_CAST")
        val movements = arr[2] as List<CashMovementEntity>
        @Suppress("UNCHECKED_CAST")
        val branchShifts = arr[3] as List<CashShiftEntity>
        @Suppress("UNCHECKED_CAST")
        val companyShifts = arr[4] as List<CashShiftEntity>
        @Suppress("UNCHECKED_CAST")
        val terminals = arr[5] as List<PosTerminalEntity>
        val settings = arr[7] as StoreSettings
        val user = arr[8] as UserAccount?
        val statusMsg = arr[9] as String?
        val errMsg = arr[10] as String?

        val summary = openShift?.let { cashRegisterRepository.calculateLiveSummary(it) }
        val canConsolidated = user?.hasPermission(PosPermission.VIEW_CENTRAL_ADMIN) == true || user?.allBranchesAccess == true

        CashRegisterUiState(
            activeContext = ctx,
            openShift = openShift,
            liveSummary = summary,
            openShiftMovements = movements,
            branchShiftHistory = branchShifts,
            companyShiftHistory = if (canConsolidated) companyShifts else branchShifts,
            otherBranchTerminals = terminals.filter { it.id != ctx.posTerminalId },
            canViewConsolidatedShifts = canConsolidated,
            settings = settings,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CashRegisterUiState()
    )

    val reportsUiState: StateFlow<ReportsUiState> = combine(
        activeContextHolder.activeContext,
        _periodFilter,
        _customRange,
        salesRepository.observeRecentSalesForActiveBranch(2000),
        productRepository.observeRecentMovements(2000),
        productRepository.observeActiveProductsForBranch(),
        cashRegisterRepository.observeAllShiftsForBranch(),
        settingsDataStore.settingsFlow,
        sessionManager.currentUser,
        _exportedFile,
        _statusMessage,
        _errorMessage
    ) { arr ->
        val ctx = arr[0] as ActivePosContext
        val filter = arr[1] as ReportPeriodFilter
        @Suppress("UNCHECKED_CAST")
        val customRange = arr[2] as Pair<Long, Long>
        @Suppress("UNCHECKED_CAST")
        val sales = arr[3] as List<SaleWithItems>
        @Suppress("UNCHECKED_CAST")
        val invMovements = arr[4] as List<InventoryMovementEntity>
        @Suppress("UNCHECKED_CAST")
        val activeProducts = arr[5] as List<ProductEntity>
        @Suppress("UNCHECKED_CAST")
        val shifts = arr[6] as List<CashShiftEntity>
        val settings = arr[7] as StoreSettings
        val user = arr[8] as UserAccount?
        @Suppress("UNCHECKED_CAST")
        val exported = arr[9] as Pair<Uri, String>?
        val statusMsg = arr[10] as String?
        val errMsg = arr[11] as String?

        val (startMillis, endMillis) = computeDateBounds(filter, customRange)
        val report = reportRepository.buildReport(
            periodLabel = "${filter.label} · ${ctx.branchName}",
            sales = sales,
            movements = invMovements,
            startMillis = startMillis,
            endMillis = endMillis
        )

        val outOfStock = activeProducts.filter { it.trackInventory && it.stock <= 0.0 }

        ReportsUiState(
            activeContext = ctx,
            periodFilter = filter,
            customStartMillis = customRange.first,
            customEndMillis = customRange.second,
            report = report,
            availableInventoryProducts = activeProducts.filter { it.trackInventory && it.stock > 0 },
            outOfStockProducts = outOfStock,
            shiftHistory = shifts,
            settings = settings,
            canViewProfits = user?.hasPermission(PosPermission.VIEW_PROFITS, ctx.branchId) == true,
            exportedFileUri = exported?.first,
            exportedMimeType = exported?.second,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReportsUiState()
    )

    fun openCashShift(initialFundCents: Long) {
        viewModelScope.launch {
            cashRegisterRepository.openShift(initialFundCents).fold(
                onSuccess = { _statusMessage.value = "Caja abierta correctamente" },
                onFailure = { _errorMessage.value = it.message ?: "No se pudo abrir la caja" }
            )
        }
    }

    fun recordCashMovement(shiftId: Long, type: CashMovementType, amountCents: Long, reason: String) {
        viewModelScope.launch {
            cashRegisterRepository.recordCashMovement(shiftId, type, amountCents, reason).fold(
                onSuccess = { _statusMessage.value = "${type.label} registrado en caja" },
                onFailure = { _errorMessage.value = it.message ?: "Error al registrar movimiento" }
            )
        }
    }

    fun transferCashBetweenTerminals(sourceShiftId: Long, targetTerminalId: Long, amountCents: Long, reason: String) {
        viewModelScope.launch {
            cashRegisterRepository.transferCashBetweenTerminals(sourceShiftId, targetTerminalId, amountCents, reason).fold(
                onSuccess = { _statusMessage.value = "Traslado de efectivo entre cajas registrado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al trasladar efectivo" }
            )
        }
    }

    fun closeCashShift(countedCashCents: Long, notes: String, printCut: Boolean) {
        val ctx = activeContextHolder.current
        viewModelScope.launch {
            cashRegisterRepository.closeShift(countedCashCents, notes).fold(
                onSuccess = { closed ->
                    _statusMessage.value = "Corte #${closed.id} cerrado"
                    if (printCut) {
                        printerManager.printCashCutTicket(closed, ctx.branchName, ctx.posTerminalName).onFailure { err ->
                            _errorMessage.value = "Corte guardado, pero no se pudo imprimir: ${err.message}"
                        }
                    }
                },
                onFailure = { _errorMessage.value = it.message ?: "Error al cerrar caja" }
            )
        }
    }

    fun printShiftTicket(shift: CashShiftEntity) {
        val ctx = activeContextHolder.current
        viewModelScope.launch {
            printerManager.printCashCutTicket(shift, ctx.branchName, ctx.posTerminalName).fold(
                onSuccess = { _statusMessage.value = "Corte #${shift.id} enviado a impresora" },
                onFailure = { _errorMessage.value = it.message ?: "Error al imprimir corte" }
            )
        }
    }

    fun selectPeriodFilter(filter: ReportPeriodFilter) {
        _periodFilter.value = filter
    }

    fun setCustomDateRange(startMillis: Long, endMillis: Long) {
        _customRange.value = startMillis to endMillis
        _periodFilter.value = ReportPeriodFilter.CUSTOM
    }

    fun exportCsv() {
        val report = reportsUiState.value.report ?: return
        viewModelScope.launch {
            runCatching { reportRepository.exportReportCsv(report) }.fold(
                onSuccess = { uri -> _exportedFile.value = uri to "text/csv" },
                onFailure = { _errorMessage.value = it.message ?: "Error al exportar CSV" }
            )
        }
    }

    fun exportPdf() {
        val state = reportsUiState.value
        val report = state.report ?: return
        viewModelScope.launch {
            runCatching { reportRepository.exportReportPdf("${state.settings.businessName} (${state.activeContext.branchName})", report) }.fold(
                onSuccess = { uri -> _exportedFile.value = uri to "application/pdf" },
                onFailure = { _errorMessage.value = it.message ?: "Error al exportar PDF" }
            )
        }
    }

    fun clearExportedFile() {
        _exportedFile.value = null
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    private fun computeDateBounds(
        filter: ReportPeriodFilter,
        custom: Pair<Long, Long>
    ): Pair<Long, Long> {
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
            ReportPeriodFilter.CUSTOM -> custom
        }
    }
}
