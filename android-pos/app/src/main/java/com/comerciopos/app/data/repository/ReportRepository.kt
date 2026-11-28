package com.comerciopos.app.data.repository

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.comerciopos.app.database.dao.CashShiftDao
import com.comerciopos.app.database.dao.InventoryMovementDao
import com.comerciopos.app.database.dao.ProductDao
import com.comerciopos.app.database.dao.SaleDao
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.SaleStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ProductSalesStat(
    val productId: Long,
    val productName: String,
    val unitsSold: Double,
    val revenueCents: Long,
    val costCents: Long,
    val profitCents: Long
)

data class CashierPerformanceStat(
    val cashierName: String,
    val salesCount: Int,
    val totalRevenueCents: Long
)

data class BranchComparisonStat(
    val branchId: Long,
    val branchName: String,
    val salesCount: Int,
    val cancelledCount: Int,
    val revenueCents: Long,
    val previousPeriodRevenueCents: Long,
    val estimatedProfitCents: Long,
    val inventoryUnits: Double,
    val inventoryValuationCents: Long,
    val cashDifferenceCents: Long,
    val topProductName: String
)

data class TerminalSalesStat(
    val terminalId: Long,
    val branchName: String,
    val terminalName: String,
    val salesCount: Int,
    val revenueCents: Long,
    val cashDifferenceCents: Long
)

data class CentralAnalyticsReport(
    val baseReport: SalesAnalyticsReport,
    val previousPeriodRevenueCents: Long,
    val growthPercent: Double,
    val branchComparisons: List<BranchComparisonStat>,
    val terminalStats: List<TerminalSalesStat>,
    val totalConsolidatedInventoryUnits: Double,
    val totalConsolidatedInventoryValuationCents: Long,
    val totalCashDifferencesCents: Long
)

data class SalesAnalyticsReport(
    val periodLabel: String,
    val totalSalesCount: Int,
    val cancelledCount: Int,
    val totalRevenueCents: Long,
    val totalDiscountsCents: Long,
    val totalTaxCents: Long,
    val totalCogsCents: Long,
    val totalReturnsCents: Long,
    val totalShrinkageCents: Long,
    val estimatedProfitCents: Long,
    val totalUnitsSold: Double,
    val revenueByPaymentMethod: Map<PaymentMethod, Long>,
    val topProducts: List<ProductSalesStat>,
    val leastSoldProducts: List<ProductSalesStat>,
    val cashierStats: List<CashierPerformanceStat>,
    val dailySeries: List<Pair<String, Long>>
)

@Singleton
class ReportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saleDao: SaleDao,
    private val productDao: ProductDao,
    private val movementDao: InventoryMovementDao,
    private val cashShiftDao: CashShiftDao
) {
    fun buildReport(
        periodLabel: String,
        sales: List<SaleWithItems>,
        movements: List<InventoryMovementEntity>,
        startMillis: Long,
        endMillis: Long
    ): SalesAnalyticsReport = ReportCalculator.buildReport(periodLabel, sales, movements, startMillis, endMillis)

    fun buildCentralReport(
        periodLabel: String,
        allSales: List<SaleWithItems>,
        movements: List<InventoryMovementEntity>,
        branches: List<BranchEntity>,
        terminals: List<PosTerminalEntity>,
        products: List<ProductEntity>,
        branchInventories: List<BranchInventoryEntity>,
        shifts: List<CashShiftEntity>,
        startMillis: Long,
        endMillis: Long,
        branchFilterId: Long? = null,
        terminalFilterId: Long? = null,
        userFilterId: Long? = null,
        categoryFilterId: Long? = null,
        productFilterId: Long? = null
    ): CentralAnalyticsReport = ReportCalculator.buildCentralReport(
        periodLabel = periodLabel,
        allSales = allSales,
        movements = movements,
        branches = branches,
        terminals = terminals,
        products = products,
        branchInventories = branchInventories,
        shifts = shifts,
        startMillis = startMillis,
        endMillis = endMillis,
        branchFilterId = branchFilterId,
        terminalFilterId = terminalFilterId,
        userFilterId = userFilterId,
        categoryFilterId = categoryFilterId,
        productFilterId = productFilterId
    )

    suspend fun exportReportCsv(report: SalesAnalyticsReport): android.net.Uri {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "reporte_comerciopos_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder()
        sb.appendLine("Periodo,${escapeCsv(report.periodLabel)}")
        sb.appendLine("Operaciones completadas,${report.totalSalesCount}")
        sb.appendLine("Operaciones canceladas,${report.cancelledCount}")
        sb.appendLine("Ingresos totales,${report.totalRevenueCents / 100.0}")
        sb.appendLine("Descuentos aplicados,${report.totalDiscountsCents / 100.0}")
        sb.appendLine("Impuestos,${report.totalTaxCents / 100.0}")
        sb.appendLine("Costo de ventas,${report.totalCogsCents / 100.0}")
        sb.appendLine("Mermas,${report.totalShrinkageCents / 100.0}")
        sb.appendLine("Ganancia estimada,${report.estimatedProfitCents / 100.0}")
        sb.appendLine()
        sb.appendLine("Producto,Unidades Vendidas,Ingresos,Costo,Ganancia")
        for (p in report.topProducts) {
            sb.appendLine("${escapeCsv(p.productName)},${p.unitsSold},${p.revenueCents / 100.0},${p.costCents / 100.0},${p.profitCents / 100.0}")
        }
        sb.appendLine()
        sb.appendLine("Cajero,Ventas,Ingresos")
        for (c in report.cashierStats) {
            sb.appendLine("${escapeCsv(c.cashierName)},${c.salesCount},${c.totalRevenueCents / 100.0}")
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun exportReportPdf(businessName: String, report: SalesAnalyticsReport): android.net.Uri {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "reporte_comerciopos_${System.currentTimeMillis()}.pdf")

        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.BLACK
            textSize = 18f
            isFakeBoldText = true
        }
        val headerPaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 13f
            isFakeBoldText = true
        }
        val bodyPaint = Paint().apply {
            color = Color.BLACK
            textSize = 11f
        }

        var y = 48f
        canvas.drawText(businessName, 40f, y, titlePaint)
        y += 22f
        canvas.drawText("Reporte de Ventas: ${report.periodLabel}", 40f, y, headerPaint)
        y += 28f

        val summaryLines = listOf(
            "Operaciones completadas: ${report.totalSalesCount}  |  Canceladas: ${report.cancelledCount}",
            "Ingresos totales: $${"%.2f".format(report.totalRevenueCents / 100.0)}",
            "Descuentos: $${"%.2f".format(report.totalDiscountsCents / 100.0)}  |  Impuestos: $${"%.2f".format(report.totalTaxCents / 100.0)}",
            "Costo de ventas: $${"%.2f".format(report.totalCogsCents / 100.0)}  |  Mermas: $${"%.2f".format(report.totalShrinkageCents / 100.0)}",
            "Ganancia estimada neta: $${"%.2f".format(report.estimatedProfitCents / 100.0)}"
        )
        for (line in summaryLines) {
            canvas.drawText(line, 40f, y, bodyPaint)
            y += 18f
        }

        y += 16f
        canvas.drawText("Productos más vendidos", 40f, y, headerPaint)
        y += 20f
        for (item in report.topProducts.take(10)) {
            canvas.drawText(
                "- ${item.productName.take(32)}: ${item.unitsSold} u. | $${"%.2f".format(item.revenueCents / 100.0)}",
                40f,
                y,
                bodyPaint
            )
            y += 16f
        }

        y += 16f
        canvas.drawText("Rendimiento por cajero", 40f, y, headerPaint)
        y += 20f
        for (c in report.cashierStats) {
            canvas.drawText(
                "- ${c.cashierName}: ${c.salesCount} ventas | $${"%.2f".format(c.totalRevenueCents / 100.0)}",
                40f,
                y,
                bodyPaint
            )
            y += 16f
        }

        pdf.finishPage(page)
        FileOutputStream(file).use { out -> pdf.writeTo(out) }
        pdf.close()

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun escapeCsv(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}

object ReportCalculator {

    fun buildReport(
        periodLabel: String,
        sales: List<SaleWithItems>,
        movements: List<InventoryMovementEntity>,
        startMillis: Long,
        endMillis: Long
    ): SalesAnalyticsReport {
        val inRangeSales = sales.filter { it.sale.createdAtEpochMillis in startMillis..endMillis }
        val completed = inRangeSales.filter { it.sale.status == SaleStatus.COMPLETED }
        val cancelled = inRangeSales.filter { it.sale.status == SaleStatus.CANCELLED }

        val totalRevenue = completed.sumOf { it.sale.totalCents }
        val totalDiscounts = completed.sumOf { it.sale.discountCents }
        val totalTax = completed.sumOf { it.sale.taxCents }
        val totalCogs = completed.flatMap { it.items }
            .sumOf { Math.round(it.costPriceCents * it.quantity) }
        val totalUnits = completed.flatMap { it.items }.sumOf { it.quantity }

        val rangeMovements = movements.filter { it.createdAtEpochMillis in startMillis..endMillis }
        val shrinkageCost = rangeMovements
            .filter { it.type == InventoryMovementType.SHRINKAGE }
            .sumOf { Math.round(it.unitCostCents * kotlin.math.abs(it.quantityDelta)) }
        val returnsTotal = inRangeSales
            .filter { it.sale.status == SaleStatus.RETURNED }
            .sumOf { it.sale.totalCents }

        val netRevenueExTax = (totalRevenue - totalTax).coerceAtLeast(0L)
        val estimatedProfit = netRevenueExTax - totalCogs - shrinkageCost - returnsTotal

        val byMethod = PaymentMethod.entries.associateWith { method ->
            completed.sumOf { s ->
                when (method) {
                    PaymentMethod.CASH -> s.sale.cashAmountCents
                    PaymentMethod.CARD -> s.sale.cardAmountCents
                    PaymentMethod.TRANSFER -> s.sale.transferAmountCents
                    PaymentMethod.OTHER -> s.sale.otherAmountCents
                    PaymentMethod.MIXED -> if (s.sale.paymentMethod == PaymentMethod.MIXED) s.sale.totalCents else 0L
                }
            }
        }

        val productMap = mutableMapOf<Long, ProductSalesStat>()
        for (sale in completed) {
            for (item in sale.items) {
                val existing = productMap[item.productId]
                val itemCost = Math.round(item.costPriceCents * item.quantity)
                val profit = item.lineTotalCents - itemCost
                productMap[item.productId] = if (existing == null) {
                    ProductSalesStat(
                        productId = item.productId,
                        productName = item.productName,
                        unitsSold = item.quantity,
                        revenueCents = item.lineTotalCents,
                        costCents = itemCost,
                        profitCents = profit
                    )
                } else {
                    existing.copy(
                        unitsSold = existing.unitsSold + item.quantity,
                        revenueCents = existing.revenueCents + item.lineTotalCents,
                        costCents = existing.costCents + itemCost,
                        profitCents = existing.profitCents + profit
                    )
                }
            }
        }
        val sortedDesc = productMap.values.sortedByDescending { it.unitsSold }
        val sortedAsc = productMap.values.sortedBy { it.unitsSold }

        val cashierStats = completed.groupBy { it.sale.cashierName }.map { (name, list) ->
            CashierPerformanceStat(
                cashierName = name,
                salesCount = list.size,
                totalRevenueCents = list.sumOf { it.sale.totalCents }
            )
        }.sortedByDescending { it.totalRevenueCents }

        val dayFmt = SimpleDateFormat("dd/MM", Locale.getDefault())
        val dailySeries = completed
            .groupBy { dayFmt.format(Date(it.sale.createdAtEpochMillis)) }
            .map { (day, list) -> day to list.sumOf { it.sale.totalCents } }

        return SalesAnalyticsReport(
            periodLabel = periodLabel,
            totalSalesCount = completed.size,
            cancelledCount = cancelled.size,
            totalRevenueCents = totalRevenue,
            totalDiscountsCents = totalDiscounts,
            totalTaxCents = totalTax,
            totalCogsCents = totalCogs,
            totalReturnsCents = returnsTotal,
            totalShrinkageCents = shrinkageCost,
            estimatedProfitCents = estimatedProfit,
            totalUnitsSold = totalUnits,
            revenueByPaymentMethod = byMethod,
            topProducts = sortedDesc.take(10),
            leastSoldProducts = sortedAsc.take(10),
            cashierStats = cashierStats,
            dailySeries = dailySeries
        )
    }

    fun buildCentralReport(
        periodLabel: String,
        allSales: List<SaleWithItems>,
        movements: List<InventoryMovementEntity>,
        branches: List<BranchEntity>,
        terminals: List<PosTerminalEntity>,
        products: List<ProductEntity>,
        branchInventories: List<BranchInventoryEntity>,
        shifts: List<CashShiftEntity>,
        startMillis: Long,
        endMillis: Long,
        branchFilterId: Long? = null,
        terminalFilterId: Long? = null,
        userFilterId: Long? = null,
        categoryFilterId: Long? = null,
        productFilterId: Long? = null
    ): CentralAnalyticsReport {
        val productCategoryMap = products.associate { it.id to it.categoryId }
        val productCostMap = products.associate { it.id to it.purchasePriceCents }

        fun filterSalesList(source: List<SaleWithItems>): List<SaleWithItems> = source.filter { swi ->
            val s = swi.sale
            val matchesBranch = branchFilterId == null || s.branchId == branchFilterId
            val matchesTerminal = terminalFilterId == null || s.posTerminalId == terminalFilterId
            val matchesUser = userFilterId == null || s.cashierUserId == userFilterId
            val matchesProduct = productFilterId == null || swi.items.any { it.productId == productFilterId }
            val matchesCategory = categoryFilterId == null || swi.items.any { productCategoryMap[it.productId] == categoryFilterId }
            matchesBranch && matchesTerminal && matchesUser && matchesProduct && matchesCategory
        }

        val filteredSales = filterSalesList(allSales)
        val filteredMovements = movements.filter {
            (branchFilterId == null || it.branchId == branchFilterId) &&
                (productFilterId == null || it.productId == productFilterId)
        }

        val baseReport = buildReport(periodLabel, filteredSales, filteredMovements, startMillis, endMillis)

        val span = (endMillis - startMillis).coerceAtLeast(86_400_000L)
        val prevStart = startMillis - span - 1L
        val prevEnd = startMillis - 1L
        val prevSales = filteredSales.filter {
            it.sale.createdAtEpochMillis in prevStart..prevEnd && it.sale.status == SaleStatus.COMPLETED
        }
        val prevRevenue = prevSales.sumOf { it.sale.totalCents }
        val growthPercent = if (prevRevenue > 0L) {
            ((baseReport.totalRevenueCents - prevRevenue).toDouble() / prevRevenue.toDouble()) * 100.0
        } else if (baseReport.totalRevenueCents > 0L) 100.0 else 0.0

        val invByBranch = branchInventories.groupBy { it.branchId }
        val branchComparisons = branches.map { branch ->
            val bSales = filteredSales.filter { it.sale.branchId == branch.id && it.sale.createdAtEpochMillis in startMillis..endMillis }
            val bCompleted = bSales.filter { it.sale.status == SaleStatus.COMPLETED }
            val bCancelled = bSales.filter { it.sale.status == SaleStatus.CANCELLED }
            val bRev = bCompleted.sumOf { it.sale.totalCents }
            val bTax = bCompleted.sumOf { it.sale.taxCents }
            val bCogs = bCompleted.flatMap { it.items }.sumOf { Math.round(it.costPriceCents * it.quantity) }
            val bPrevRev = prevSales.filter { it.sale.branchId == branch.id }.sumOf { it.sale.totalCents }
            val bInv = invByBranch[branch.id].orEmpty()
            val bInvUnits = bInv.sumOf { it.stock }
            val bInvVal = bInv.sumOf { Math.round(it.stock * (productCostMap[it.productId] ?: 0L)) }
            val bCashDiff = shifts
                .filter { it.branchId == branch.id && it.openedAtEpochMillis in startMillis..endMillis }
                .sumOf { it.differenceCents ?: 0L }
            val topProd = bCompleted.flatMap { it.items }
                .groupBy { it.productName }
                .maxByOrNull { (_, items) -> items.sumOf { it.quantity } }
                ?.key ?: "Sin ventas"

            BranchComparisonStat(
                branchId = branch.id,
                branchName = branch.commercialName,
                salesCount = bCompleted.size,
                cancelledCount = bCancelled.size,
                revenueCents = bRev,
                previousPeriodRevenueCents = bPrevRev,
                estimatedProfitCents = (bRev - bTax - bCogs),
                inventoryUnits = bInvUnits,
                inventoryValuationCents = bInvVal,
                cashDifferenceCents = bCashDiff,
                topProductName = topProd
            )
        }.sortedByDescending { it.revenueCents }

        val branchNameMap = branches.associate { it.id to it.commercialName }
        val terminalStats = terminals.map { term ->
            val tSales = filteredSales.filter {
                it.sale.posTerminalId == term.id &&
                    it.sale.createdAtEpochMillis in startMillis..endMillis &&
                    it.sale.status == SaleStatus.COMPLETED
            }
            val tDiff = shifts
                .filter { it.posTerminalId == term.id && it.openedAtEpochMillis in startMillis..endMillis }
                .sumOf { it.differenceCents ?: 0L }
            TerminalSalesStat(
                terminalId = term.id,
                branchName = branchNameMap[term.branchId] ?: "Sucursal",
                terminalName = term.name,
                salesCount = tSales.size,
                revenueCents = tSales.sumOf { it.sale.totalCents },
                cashDifferenceCents = tDiff
            )
        }.sortedByDescending { it.revenueCents }

        val scopedInventories = if (branchFilterId != null) {
            branchInventories.filter { it.branchId == branchFilterId }
        } else {
            branchInventories
        }
        val totalInvUnits = scopedInventories.sumOf { it.stock }
        val totalInvVal = scopedInventories.sumOf { Math.round(it.stock * (productCostMap[it.productId] ?: 0L)) }
        val totalCashDiff = shifts
            .filter {
                (branchFilterId == null || it.branchId == branchFilterId) &&
                    (terminalFilterId == null || it.posTerminalId == terminalFilterId) &&
                    it.openedAtEpochMillis in startMillis..endMillis
            }
            .sumOf { it.differenceCents ?: 0L }

        return CentralAnalyticsReport(
            baseReport = baseReport,
            previousPeriodRevenueCents = prevRevenue,
            growthPercent = growthPercent,
            branchComparisons = branchComparisons,
            terminalStats = terminalStats,
            totalConsolidatedInventoryUnits = totalInvUnits,
            totalConsolidatedInventoryValuationCents = totalInvVal,
            totalCashDifferencesCents = totalCashDiff
        )
    }
}
