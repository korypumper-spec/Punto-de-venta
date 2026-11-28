package com.comerciopos.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.CashRegisterRepository
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.data.repository.SalesRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.SaleStatus
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.domain.model.UserAccount
import com.comerciopos.app.printer.BluetoothPrinterManager
import com.comerciopos.app.printer.PrinterConnectionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar
import javax.inject.Inject

data class DashboardUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val currentUser: UserAccount? = null,
    val settings: StoreSettings = StoreSettings(),
    val todaySalesCents: Long = 0L,
    val todayOperationsCount: Int = 0,
    val accumulatedRevenueCents: Long = 0L,
    val todayProductsSold: Double = 0.0,
    val todayEstimatedProfitCents: Long = 0L,
    val canViewProfits: Boolean = false,
    val lowStockProducts: List<ProductEntity> = emptyList(),
    val recentSales: List<SaleWithItems> = emptyList(),
    val openShift: CashShiftEntity? = null,
    val printerState: PrinterConnectionState = PrinterConnectionState.Disconnected
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    activeContextHolder: ActiveContextHolder,
    sessionManager: SessionManager,
    settingsDataStore: SettingsDataStore,
    salesRepository: SalesRepository,
    productRepository: ProductAndInventoryRepository,
    cashRegisterRepository: CashRegisterRepository,
    printerManager: BluetoothPrinterManager
) : ViewModel() {

    val uiState: StateFlow<DashboardUiState> = combine(
        activeContextHolder.activeContext,
        sessionManager.currentUser,
        settingsDataStore.settingsFlow,
        salesRepository.observeRecentSalesForActiveBranch(500),
        productRepository.observeActiveProductsForBranch(),
        cashRegisterRepository.observeOpenShift(),
        printerManager.connectionState
    ) { values ->
        val ctx = values[0] as ActivePosContext
        val user = values[1] as UserAccount?
        val settings = values[2] as StoreSettings
        @Suppress("UNCHECKED_CAST")
        val allSales = values[3] as List<SaleWithItems>
        @Suppress("UNCHECKED_CAST")
        val branchProducts = values[4] as List<ProductEntity>
        val openShift = values[5] as CashShiftEntity?
        val printerState = values[6] as PrinterConnectionState

        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val completedAll = allSales.filter { it.sale.status == SaleStatus.COMPLETED }
        val todaySales = completedAll.filter { it.sale.createdAtEpochMillis >= startOfDay }

        val todayRevenue = todaySales.sumOf { it.sale.totalCents }
        val todayTax = todaySales.sumOf { it.sale.taxCents }
        val todayCogs = todaySales.flatMap { it.items }
            .sumOf { Math.round(it.costPriceCents * it.quantity) }
        val todayProfit = (todayRevenue - todayTax).coerceAtLeast(0L) - todayCogs
        val todayUnits = todaySales.flatMap { it.items }.sumOf { it.quantity }
        val lowStock = branchProducts
            .filter { it.trackInventory && it.stock <= it.minStock }
            .sortedBy { it.stock }

        DashboardUiState(
            activeContext = ctx,
            currentUser = user,
            settings = settings,
            todaySalesCents = todayRevenue,
            todayOperationsCount = todaySales.size,
            accumulatedRevenueCents = completedAll.sumOf { it.sale.totalCents },
            todayProductsSold = todayUnits,
            todayEstimatedProfitCents = todayProfit,
            canViewProfits = user?.hasPermission(PosPermission.VIEW_PROFITS, ctx.branchId) == true,
            lowStockProducts = lowStock,
            recentSales = allSales.take(6),
            openShift = openShift,
            printerState = printerState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )
}
