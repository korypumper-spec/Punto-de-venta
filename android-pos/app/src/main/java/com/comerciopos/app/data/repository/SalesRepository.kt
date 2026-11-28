package com.comerciopos.app.data.repository

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.BranchInventoryDao
import com.comerciopos.app.database.dao.CashShiftDao
import com.comerciopos.app.database.dao.InventoryMovementDao
import com.comerciopos.app.database.dao.ProductDao
import com.comerciopos.app.database.dao.SaleDao
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.PaymentEntity
import com.comerciopos.app.database.entity.SaleEntity
import com.comerciopos.app.database.entity.SaleItemEntity
import com.comerciopos.app.domain.model.CartItem
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.SaleStatus
import com.comerciopos.app.sync.SyncEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

data class CartTotals(
    val subtotalCents: Long,
    val lineDiscountCents: Long,
    val globalDiscountCents: Long,
    val totalDiscountCents: Long,
    val taxCents: Long,
    val totalCents: Long
)

data class PaymentBreakdown(
    val method: PaymentMethod,
    val cashAmountCents: Long = 0L,
    val cardAmountCents: Long = 0L,
    val transferAmountCents: Long = 0L,
    val otherAmountCents: Long = 0L,
    val amountReceivedCents: Long
)

object SalesCalculator {
    fun calculateTotals(
        items: List<CartItem>,
        globalDiscountCents: Long,
        taxRatePercent: Double,
        taxIncludedInPrice: Boolean
    ): CartTotals {
        val grossSum = items.sumOf { it.grossCents }
        val lineDiscounts = items.sumOf { it.discountCents.coerceAtLeast(0L) }
        val afterLineDiscounts = (grossSum - lineDiscounts).coerceAtLeast(0L)
        val clampedGlobalDiscount = globalDiscountCents.coerceIn(0L, afterLineDiscounts)
        val totalDiscounts = lineDiscounts + clampedGlobalDiscount
        val netAfterDiscounts = (afterLineDiscounts - clampedGlobalDiscount).coerceAtLeast(0L)

        val rate = taxRatePercent.coerceIn(0.0, 50.0) / 100.0
        val taxCents: Long
        val totalCents: Long
        val subtotalCents: Long

        if (taxIncludedInPrice) {
            totalCents = netAfterDiscounts
            val base = if (rate > 0.0) (totalCents / (1.0 + rate)).roundToLong() else totalCents
            taxCents = (totalCents - base).coerceAtLeast(0L)
            subtotalCents = base
        } else {
            subtotalCents = netAfterDiscounts
            taxCents = (subtotalCents * rate).roundToLong()
            totalCents = subtotalCents + taxCents
        }

        return CartTotals(
            subtotalCents = subtotalCents,
            lineDiscountCents = lineDiscounts,
            globalDiscountCents = clampedGlobalDiscount,
            totalDiscountCents = totalDiscounts,
            taxCents = taxCents,
            totalCents = totalCents
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SalesRepository @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val saleDao: SaleDao,
    private val productDao: ProductDao,
    private val branchInventoryDao: BranchInventoryDao,
    private val movementDao: InventoryMovementDao,
    private val cashShiftDao: CashShiftDao,
    private val auditLogDao: AuditLogDao,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder,
    private val syncEngine: SyncEngine
) {

    fun observeRecentSalesForActiveBranch(limit: Int = 200): Flow<List<SaleWithItems>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            saleDao.observeRecentForBranch(ctx.companyId, ctx.branchId, limit)
        }

    fun observeRecentSalesForCompany(limit: Int = 1000): Flow<List<SaleWithItems>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            saleDao.observeRecentForCompany(ctx.companyId, limit)
        }

    fun observeSalesByDateRange(startMillis: Long, endMillis: Long): Flow<List<SaleWithItems>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            saleDao.observeByDateRange(ctx.companyId, startMillis, endMillis)
        }

    suspend fun getSaleWithItems(saleId: Long): SaleWithItems? =
        saleDao.findWithItemsById(saleId)

    suspend fun registerSale(
        idempotencyKey: String,
        items: List<CartItem>,
        globalDiscountCents: Long,
        taxRatePercent: Double,
        taxIncludedInPrice: Boolean,
        payment: PaymentBreakdown,
        customerId: Long? = null,
        customerName: String? = null
    ): Result<SaleWithItems> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.canAccessTerminal(ctx.branchId, ctx.posTerminalId)) {
            return Result.failure(SecurityException("No tienes acceso asignado a ${ctx.branchName} / ${ctx.posTerminalName}"))
        }
        if (!actor.hasPermission(PosPermission.MAKE_SALES, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para registrar ventas"))
        }
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("El carrito está vacío"))
        }
        if (items.any { it.quantity <= 0.0 || it.unitPriceCents < 0L || it.discountCents < 0L }) {
            return Result.failure(IllegalArgumentException("Existen artículos con cantidad o precio inválido"))
        }
        if ((globalDiscountCents > 0L || items.any { it.discountCents > 0L }) &&
            !actor.hasPermission(PosPermission.APPLY_DISCOUNTS, ctx.branchId)
        ) {
            return Result.failure(SecurityException("Sin permiso para aplicar descuentos"))
        }

        val totals = SalesCalculator.calculateTotals(
            items = items,
            globalDiscountCents = globalDiscountCents,
            taxRatePercent = taxRatePercent,
            taxIncludedInPrice = taxIncludedInPrice
        )
        if (totals.totalCents <= 0L) {
            return Result.failure(IllegalArgumentException("El total de la venta debe ser mayor a cero"))
        }

        val paidSum = when (payment.method) {
            PaymentMethod.CASH -> payment.amountReceivedCents
            PaymentMethod.CARD -> payment.cardAmountCents.takeIf { it > 0 } ?: totals.totalCents
            PaymentMethod.TRANSFER -> payment.transferAmountCents.takeIf { it > 0 } ?: totals.totalCents
            PaymentMethod.OTHER -> payment.otherAmountCents.takeIf { it > 0 } ?: totals.totalCents
            PaymentMethod.MIXED -> payment.cashAmountCents + payment.cardAmountCents +
                payment.transferAmountCents + payment.otherAmountCents
        }
        if (paidSum < totals.totalCents) {
            return Result.failure(IllegalArgumentException("El importe recibido es menor al total a pagar"))
        }

        val changeCents = when (payment.method) {
            PaymentMethod.CASH -> (payment.amountReceivedCents - totals.totalCents).coerceAtLeast(0L)
            PaymentMethod.MIXED -> (paidSum - totals.totalCents).coerceAtLeast(0L)
            else -> 0L
        }

        return runCatching {
            val resultSale = transactionRunner.runInTransaction {
                val existing = saleDao.findByIdempotencyKey(idempotencyKey)
                if (existing != null) {
                    return@runInTransaction saleDao.findWithItemsById(existing.id)
                        ?: throw IllegalStateException("Venta existente no encontrada")
                }

                // Verificar existencias reales de la sucursal activa
                val verifiedProducts = items.map { item ->
                    val dbProduct = productDao.findById(item.productId)
                        ?: throw IllegalArgumentException("Producto no encontrado: ${item.name}")
                    if (!dbProduct.isActive) {
                        throw IllegalStateException("El producto '${dbProduct.name}' está inactivo")
                    }
                    val branchInv = branchInventoryDao.find(ctx.branchId, dbProduct.id)
                    val availableInBranch = branchInv?.stock ?: dbProduct.stock
                    if (dbProduct.trackInventory && availableInBranch < item.quantity) {
                        throw IllegalArgumentException(
                            "Stock insuficiente en ${ctx.branchName} para '${dbProduct.name}'. Disponible: $availableInBranch"
                        )
                    }
                    Triple(item, dbProduct, branchInv)
                }

                val openShift = cashShiftDao.getOpenShift(ctx.companyId, ctx.branchId, ctx.posTerminalId)
                val ticketNumber = generateTicketNumber(ctx.branchId, ctx.posTerminalId)
                val cashPart = when (payment.method) {
                    PaymentMethod.CASH -> totals.totalCents
                    PaymentMethod.MIXED -> (payment.cashAmountCents - changeCents).coerceAtLeast(0L)
                    else -> 0L
                }
                val cardPart = when (payment.method) {
                    PaymentMethod.CARD -> totals.totalCents
                    PaymentMethod.MIXED -> payment.cardAmountCents
                    else -> 0L
                }
                val transferPart = when (payment.method) {
                    PaymentMethod.TRANSFER -> totals.totalCents
                    PaymentMethod.MIXED -> payment.transferAmountCents
                    else -> 0L
                }
                val otherPart = when (payment.method) {
                    PaymentMethod.OTHER -> totals.totalCents
                    PaymentMethod.MIXED -> payment.otherAmountCents
                    else -> 0L
                }

                val saleEntity = SaleEntity(
                    companyId = ctx.companyId,
                    branchId = ctx.branchId,
                    branchName = ctx.branchName,
                    posTerminalId = ctx.posTerminalId,
                    posTerminalName = ctx.posTerminalName,
                    ticketNumber = ticketNumber,
                    idempotencyKey = idempotencyKey,
                    cashierUserId = actor.id,
                    cashierName = actor.fullName,
                    customerId = customerId,
                    customerName = customerName,
                    cashShiftId = openShift?.id,
                    subtotalCents = totals.subtotalCents,
                    discountCents = totals.totalDiscountCents,
                    taxCents = totals.taxCents,
                    totalCents = totals.totalCents,
                    paymentMethod = payment.method,
                    cashAmountCents = cashPart,
                    cardAmountCents = cardPart,
                    transferAmountCents = transferPart,
                    otherAmountCents = otherPart,
                    amountReceivedCents = paidSum,
                    changeCents = changeCents,
                    status = SaleStatus.COMPLETED,
                    stockDeducted = false
                )

                val saleId = saleDao.insertSale(saleEntity)

                val saleItems = verifiedProducts.map { (cartItem, dbProduct, _) ->
                    SaleItemEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        saleId = saleId,
                        productId = dbProduct.id,
                        productName = if (cartItem.variantLabel.isNullOrBlank()) {
                            dbProduct.name
                        } else {
                            "${dbProduct.name} (${cartItem.variantLabel})"
                        },
                        internalCode = dbProduct.internalCode,
                        quantity = cartItem.quantity,
                        unitPriceCents = cartItem.unitPriceCents,
                        costPriceCents = dbProduct.purchasePriceCents,
                        discountCents = cartItem.discountCents,
                        lineTotalCents = cartItem.lineTotalCents,
                        trackInventory = dbProduct.trackInventory
                    )
                }
                saleDao.insertItems(saleItems)

                val paymentEntities = buildList {
                    if (cashPart > 0L) add(PaymentEntity(companyId = ctx.companyId, branchId = ctx.branchId, posTerminalId = ctx.posTerminalId, saleId = saleId, method = PaymentMethod.CASH, amountCents = cashPart))
                    if (cardPart > 0L) add(PaymentEntity(companyId = ctx.companyId, branchId = ctx.branchId, posTerminalId = ctx.posTerminalId, saleId = saleId, method = PaymentMethod.CARD, amountCents = cardPart))
                    if (transferPart > 0L) add(PaymentEntity(companyId = ctx.companyId, branchId = ctx.branchId, posTerminalId = ctx.posTerminalId, saleId = saleId, method = PaymentMethod.TRANSFER, amountCents = transferPart))
                    if (otherPart > 0L) add(PaymentEntity(companyId = ctx.companyId, branchId = ctx.branchId, posTerminalId = ctx.posTerminalId, saleId = saleId, method = PaymentMethod.OTHER, amountCents = otherPart))
                }
                if (paymentEntities.isNotEmpty()) {
                    saleDao.insertPayments(paymentEntities)
                }

                // Descuento atómico por sucursal
                val now = System.currentTimeMillis()
                for ((cartItem, dbProduct, branchInv) in verifiedProducts) {
                    if (dbProduct.trackInventory) {
                        val prevStock = branchInv?.stock ?: dbProduct.stock
                        val newStock = (prevStock - cartItem.quantity).coerceAtLeast(0.0)
                        val updatedInv = (branchInv ?: BranchInventoryEntity(
                            companyId = ctx.companyId,
                            branchId = ctx.branchId,
                            productId = dbProduct.id,
                            minStock = dbProduct.minStock
                        )).copy(
                            stock = newStock,
                            version = (branchInv?.version ?: 0L) + 1L,
                            updatedAtEpochMillis = now
                        )
                        branchInventoryDao.upsert(updatedInv)
                        productDao.updateStock(dbProduct.id, newStock, now)
                        movementDao.insert(
                            InventoryMovementEntity(
                                companyId = ctx.companyId,
                                branchId = ctx.branchId,
                                posTerminalId = ctx.posTerminalId,
                                productId = dbProduct.id,
                                productName = dbProduct.name,
                                type = InventoryMovementType.SALE,
                                quantityDelta = -cartItem.quantity,
                                previousStock = prevStock,
                                newStock = newStock,
                                unitCostCents = dbProduct.purchasePriceCents,
                                reason = "Venta $ticketNumber (${ctx.branchName} / ${ctx.posTerminalName})",
                                referenceSaleId = saleId,
                                userId = actor.id,
                                username = actor.username
                            )
                        )
                    }
                }
                saleDao.markStockDeducted(saleId, true)

                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "SALE_COMPLETED",
                        module = "SALES",
                        details = "Ticket $ticketNumber en ${ctx.branchName}/${ctx.posTerminalName} por ${totals.totalCents / 100.0}"
                    )
                )

                saleDao.findWithItemsById(saleId)
                    ?: throw IllegalStateException("Error al recuperar la venta registrada")
            }

            syncEngine.enqueueMutation(
                entityType = "SALE",
                entityGlobalId = resultSale.sale.globalId,
                operation = "CREATE",
                payload = resultSale.sale,
                companyId = resultSale.sale.companyId,
                branchId = resultSale.sale.branchId,
                posTerminalId = resultSale.sale.posTerminalId,
                version = resultSale.sale.version
            )
            resultSale
        }
    }

    suspend fun cancelSale(saleId: Long, reason: String): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.CANCEL_SALES, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para cancelar ventas"))
        }
        if (reason.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("Debes indicar el motivo de la cancelación"))
        }

        return runCatching {
            val cancelledSale = transactionRunner.runInTransaction {
                val saleWithItems = saleDao.findWithItemsById(saleId)
                    ?: throw IllegalArgumentException("Venta no encontrada")
                if (saleWithItems.sale.status != SaleStatus.COMPLETED) {
                    throw IllegalStateException("La venta ya fue cancelada o devuelta")
                }

                val targetBranchId = saleWithItems.sale.branchId
                val now = System.currentTimeMillis()
                if (saleWithItems.sale.stockDeducted) {
                    for (item in saleWithItems.items) {
                        if (item.trackInventory) {
                            val product = productDao.findById(item.productId) ?: continue
                            val branchInv = branchInventoryDao.find(targetBranchId, item.productId)
                            val prevStock = branchInv?.stock ?: product.stock
                            val newStock = prevStock + item.quantity
                            branchInventoryDao.upsert(
                                (branchInv ?: BranchInventoryEntity(
                                    companyId = saleWithItems.sale.companyId,
                                    branchId = targetBranchId,
                                    productId = product.id,
                                    minStock = product.minStock
                                )).copy(
                                    stock = newStock,
                                    version = (branchInv?.version ?: 0L) + 1L,
                                    updatedAtEpochMillis = now
                                )
                            )
                            if (targetBranchId == ctx.branchId) {
                                productDao.updateStock(product.id, newStock, now)
                            }
                            movementDao.insert(
                                InventoryMovementEntity(
                                    companyId = saleWithItems.sale.companyId,
                                    branchId = targetBranchId,
                                    posTerminalId = saleWithItems.sale.posTerminalId,
                                    productId = product.id,
                                    productName = product.name,
                                    type = InventoryMovementType.SALE_CANCELLATION,
                                    quantityDelta = item.quantity,
                                    previousStock = prevStock,
                                    newStock = newStock,
                                    unitCostCents = item.costPriceCents,
                                    reason = "Cancelación ${saleWithItems.sale.ticketNumber}: ${reason.trim()}",
                                    referenceSaleId = saleId,
                                    userId = actor.id,
                                    username = actor.username
                                )
                            )
                        }
                    }
                }

                saleDao.updateStatus(
                    saleId = saleId,
                    status = SaleStatus.CANCELLED,
                    cancelledByUserId = actor.id,
                    reason = reason.trim()
                )
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = saleWithItems.sale.companyId,
                        branchId = targetBranchId,
                        posTerminalId = saleWithItems.sale.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "SALE_CANCELLED",
                        module = "SALES",
                        details = "Canceló ticket ${saleWithItems.sale.ticketNumber}: ${reason.trim()}"
                    )
                )
                saleDao.findWithItemsById(saleId)!!.sale
            }
            syncEngine.enqueueMutation(
                entityType = "SALE_CANCEL",
                entityGlobalId = cancelledSale.globalId,
                operation = "UPDATE",
                payload = cancelledSale,
                companyId = cancelledSale.companyId,
                branchId = cancelledSale.branchId,
                posTerminalId = cancelledSale.posTerminalId,
                version = cancelledSale.version + 1L
            )
        }
    }

    private fun generateTicketNumber(branchId: Long, terminalId: Long): String {
        val datePart = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val suffix = (100..999).random()
        return "B$branchId-P$terminalId-$datePart-$suffix"
    }
}
