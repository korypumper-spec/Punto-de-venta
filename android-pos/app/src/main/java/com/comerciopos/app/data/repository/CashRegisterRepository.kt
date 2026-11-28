package com.comerciopos.app.data.repository

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.CashShiftDao
import com.comerciopos.app.database.dao.PosTerminalDao
import com.comerciopos.app.database.dao.SaleDao
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.CashMovementEntity
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.domain.model.CashMovementType
import com.comerciopos.app.domain.model.CashShiftStatus
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.SaleStatus
import com.comerciopos.app.sync.SyncEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

data class LiveShiftSummary(
    val shift: CashShiftEntity,
    val cashSalesCents: Long,
    val cardSalesCents: Long,
    val transferSalesCents: Long,
    val otherSalesCents: Long,
    val inflowsCents: Long,
    val withdrawalsCents: Long,
    val returnsCents: Long,
    val cancelledSalesCents: Long,
    val expectedCashCents: Long
)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CashRegisterRepository @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val cashShiftDao: CashShiftDao,
    private val saleDao: SaleDao,
    private val posTerminalDao: PosTerminalDao,
    private val auditLogDao: AuditLogDao,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder,
    private val syncEngine: SyncEngine
) {

    fun observeOpenShift(): Flow<CashShiftEntity?> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            cashShiftDao.observeOpenShift(ctx.companyId, ctx.branchId, ctx.posTerminalId)
        }

    fun observeAllShiftsForBranch(): Flow<List<CashShiftEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            cashShiftDao.observeByBranch(ctx.companyId, ctx.branchId)
        }

    fun observeAllShiftsForCompany(): Flow<List<CashShiftEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            cashShiftDao.observeByCompany(ctx.companyId)
        }

    fun observeShiftMovements(shiftId: Long): Flow<List<CashMovementEntity>> =
        cashShiftDao.observeMovementsForShift(shiftId)

    suspend fun openShift(initialFundCents: Long): Result<Long> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.canAccessTerminal(ctx.branchId, ctx.posTerminalId)) {
            return Result.failure(SecurityException("Sin acceso a ${ctx.posTerminalName}"))
        }
        if (!actor.hasPermission(PosPermission.PERFORM_CASH_CUT, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para abrir caja"))
        }
        if (initialFundCents < 0L) {
            return Result.failure(IllegalArgumentException("El fondo inicial no puede ser negativo"))
        }
        return runCatching {
            transactionRunner.runInTransaction {
                if (cashShiftDao.getOpenShift(ctx.companyId, ctx.branchId, ctx.posTerminalId) != null) {
                    throw IllegalStateException("Ya existe una caja abierta en ${ctx.posTerminalName}")
                }
                val shiftId = cashShiftDao.insertShift(
                    CashShiftEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        openingUserId = actor.id,
                        openingUsername = actor.fullName,
                        initialFundCents = initialFundCents,
                        expectedCashCents = initialFundCents,
                        status = CashShiftStatus.OPEN
                    )
                )
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "CASH_SHIFT_OPENED",
                        module = "CASH_REGISTER",
                        details = "Apertura ${ctx.posTerminalName} (#$shiftId) fondo ${initialFundCents / 100.0}"
                    )
                )
                shiftId
            }
        }
    }

    suspend fun recordCashMovement(
        shiftId: Long,
        type: CashMovementType,
        amountCents: Long,
        reason: String
    ): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.PERFORM_CASH_CUT, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para registrar movimientos de caja"))
        }
        if (amountCents <= 0L) {
            return Result.failure(IllegalArgumentException("El importe debe ser mayor a cero"))
        }
        if (reason.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("El motivo es obligatorio"))
        }

        return runCatching {
            transactionRunner.runInTransaction {
                val open = cashShiftDao.getOpenShift(ctx.companyId, ctx.branchId, ctx.posTerminalId)
                    ?: throw IllegalStateException("No hay caja abierta en ${ctx.posTerminalName}")
                if (open.id != shiftId) {
                    throw IllegalStateException("El turno seleccionado ya no está abierto")
                }
                cashShiftDao.insertMovement(
                    CashMovementEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        shiftId = shiftId,
                        type = type,
                        amountCents = amountCents,
                        reason = reason.trim(),
                        userId = actor.id,
                        username = actor.fullName
                    )
                )
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "CASH_${type.name}",
                        module = "CASH_REGISTER",
                        details = "${type.label} de ${amountCents / 100.0}: ${reason.trim()}"
                    )
                )
            }
        }
    }

    /**
     * Traslado autorizado de efectivo entre dos puntos de venta (cajas) dentro de la misma sucursal.
     */
    suspend fun transferCashBetweenTerminals(
        sourceShiftId: Long,
        targetTerminalId: Long,
        amountCents: Long,
        reason: String
    ): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.PERFORM_CASH_CUT, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para trasladar efectivo entre cajas"))
        }
        if (targetTerminalId == ctx.posTerminalId) {
            return Result.failure(IllegalArgumentException("Selecciona un punto de venta destino distinto"))
        }
        if (amountCents <= 0L) {
            return Result.failure(IllegalArgumentException("El monto debe ser mayor a cero"))
        }
        val cleanReason = reason.trim().ifBlank { "Traslado de efectivo entre cajas" }

        return runCatching {
            transactionRunner.runInTransaction {
                val sourceShift = cashShiftDao.getOpenShift(ctx.companyId, ctx.branchId, ctx.posTerminalId)
                    ?: throw IllegalStateException("La caja origen no está abierta")
                if (sourceShift.id != sourceShiftId) {
                    throw IllegalStateException("Turno origen inválido")
                }
                val targetTerminal = posTerminalDao.findById(targetTerminalId)
                    ?: throw IllegalArgumentException("Caja destino no encontrada")
                if (targetTerminal.branchId != ctx.branchId) {
                    throw IllegalArgumentException("El traslado directo de efectivo es entre cajas de la misma sucursal")
                }
                val targetShift = cashShiftDao.getOpenShift(ctx.companyId, ctx.branchId, targetTerminalId)
                    ?: throw IllegalStateException("La caja destino '${targetTerminal.name}' debe tener turno abierto")

                cashShiftDao.insertMovement(
                    CashMovementEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        targetPosTerminalId = targetTerminalId,
                        shiftId = sourceShift.id,
                        type = CashMovementType.TERMINAL_TRANSFER_OUT,
                        amountCents = amountCents,
                        reason = "A ${targetTerminal.name}: $cleanReason",
                        userId = actor.id,
                        username = actor.fullName
                    )
                )
                cashShiftDao.insertMovement(
                    CashMovementEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = targetTerminalId,
                        targetPosTerminalId = ctx.posTerminalId,
                        shiftId = targetShift.id,
                        type = CashMovementType.TERMINAL_TRANSFER_IN,
                        amountCents = amountCents,
                        reason = "Desde ${ctx.posTerminalName}: $cleanReason",
                        userId = actor.id,
                        username = actor.fullName
                    )
                )
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "CASH_TERMINAL_TRANSFER",
                        module = "CASH_REGISTER",
                        details = "Traslado ${amountCents / 100.0} de ${ctx.posTerminalName} a ${targetTerminal.name}: $cleanReason"
                    )
                )
            }
        }
    }

    suspend fun calculateLiveSummary(shift: CashShiftEntity): LiveShiftSummary {
        val sales = saleDao.getSalesForShift(shift.id)
        val movements = cashShiftDao.getMovementsForShift(shift.id)

        val completed = sales.filter { it.status == SaleStatus.COMPLETED }
        val cancelled = sales.filter { it.status == SaleStatus.CANCELLED }

        val cashSales = completed.sumOf { it.cashAmountCents }
        val cardSales = completed.sumOf { it.cardAmountCents }
        val transferSales = completed.sumOf { it.transferAmountCents }
        val otherSales = completed.sumOf { it.otherAmountCents }
        val cancelledTotal = cancelled.sumOf { it.totalCents }

        val inflows = movements
            .filter { it.type == CashMovementType.INFLOW || it.type == CashMovementType.TERMINAL_TRANSFER_IN }
            .sumOf { it.amountCents }
        val withdrawals = movements
            .filter { it.type == CashMovementType.WITHDRAWAL || it.type == CashMovementType.TERMINAL_TRANSFER_OUT }
            .sumOf { it.amountCents }
        val returns = movements.filter { it.type == CashMovementType.RETURN }.sumOf { it.amountCents }

        val expectedCash = shift.initialFundCents + cashSales + inflows - withdrawals - returns

        return LiveShiftSummary(
            shift = shift,
            cashSalesCents = cashSales,
            cardSalesCents = cardSales,
            transferSalesCents = transferSales,
            otherSalesCents = otherSales,
            inflowsCents = inflows,
            withdrawalsCents = withdrawals,
            returnsCents = returns,
            cancelledSalesCents = cancelledTotal,
            expectedCashCents = expectedCash
        )
    }

    suspend fun closeShift(countedCashCents: Long, notes: String): Result<CashShiftEntity> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.PERFORM_CASH_CUT, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para cerrar caja"))
        }
        if (countedCashCents < 0L) {
            return Result.failure(IllegalArgumentException("El efectivo contado no puede ser negativo"))
        }

        return runCatching {
            val closedShift = transactionRunner.runInTransaction {
                val open = cashShiftDao.getOpenShift(ctx.companyId, ctx.branchId, ctx.posTerminalId)
                    ?: throw IllegalStateException("No hay una caja abierta en ${ctx.posTerminalName} para cerrar")
                val summary = calculateLiveSummary(open)
                val diff = countedCashCents - summary.expectedCashCents
                val closed = open.copy(
                    closingUserId = actor.id,
                    closingUsername = actor.fullName,
                    expectedCashCents = summary.expectedCashCents,
                    countedCashCents = countedCashCents,
                    differenceCents = diff,
                    totalCashSalesCents = summary.cashSalesCents,
                    totalCardSalesCents = summary.cardSalesCents,
                    totalTransferSalesCents = summary.transferSalesCents,
                    totalOtherSalesCents = summary.otherSalesCents,
                    totalInflowsCents = summary.inflowsCents,
                    totalWithdrawalsCents = summary.withdrawalsCents,
                    totalReturnsCents = summary.returnsCents,
                    totalCancelledCents = summary.cancelledSalesCents,
                    notes = notes.trim(),
                    status = CashShiftStatus.CLOSED,
                    closedAtEpochMillis = System.currentTimeMillis()
                )
                cashShiftDao.updateShift(closed)
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "CASH_SHIFT_CLOSED",
                        module = "CASH_REGISTER",
                        details = "Corte ${ctx.posTerminalName} #${closed.id}: esp=${summary.expectedCashCents / 100.0}, cont=${countedCashCents / 100.0}, dif=${diff / 100.0}"
                    )
                )
                closed
            }
            syncEngine.enqueueMutation(
                entityType = "CASH_SHIFT",
                entityGlobalId = closedShift.globalId,
                operation = "CLOSE",
                payload = closedShift,
                companyId = closedShift.companyId,
                branchId = closedShift.branchId,
                posTerminalId = closedShift.posTerminalId
            )
            closedShift
        }
    }
}
