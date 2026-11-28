package com.comerciopos.app.data.repository

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.BranchDao
import com.comerciopos.app.database.dao.BranchInventoryDao
import com.comerciopos.app.database.dao.InventoryMovementDao
import com.comerciopos.app.database.dao.InventoryTransferDao
import com.comerciopos.app.database.dao.ProductDao
import com.comerciopos.app.database.dao.TransferWithItems
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.InventoryTransferEntity
import com.comerciopos.app.database.entity.InventoryTransferItemEntity
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.TransferStatus
import com.comerciopos.app.sync.SyncEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class TransferItemRequest(
    val productId: Long,
    val requestedQty: Double
)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TransferRepository @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val transferDao: InventoryTransferDao,
    private val branchDao: BranchDao,
    private val productDao: ProductDao,
    private val branchInventoryDao: BranchInventoryDao,
    private val movementDao: InventoryMovementDao,
    private val auditLogDao: AuditLogDao,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder,
    private val syncEngine: SyncEngine
) {

    fun observeTransfers(): Flow<List<TransferWithItems>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            transferDao.observeByCompany(ctx.companyId)
        }

    suspend fun createTransfer(
        sourceBranchId: Long,
        targetBranchId: Long,
        items: List<TransferItemRequest>,
        notes: String = "",
        submitForAuth: Boolean = true
    ): Result<TransferWithItems> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.CREATE_TRANSFERS, sourceBranchId)) {
            return Result.failure(SecurityException("Sin permiso para solicitar traspasos"))
        }
        if (sourceBranchId == targetBranchId) {
            return Result.failure(IllegalArgumentException("La sucursal origen y destino deben ser diferentes"))
        }
        if (items.isEmpty() || items.any { it.requestedQty <= 0.0 }) {
            return Result.failure(IllegalArgumentException("Agrega al menos un producto con cantidad mayor a cero"))
        }

        val sourceBranch = branchDao.findById(sourceBranchId)
            ?: return Result.failure(IllegalArgumentException("Sucursal origen no encontrada"))
        val targetBranch = branchDao.findById(targetBranchId)
            ?: return Result.failure(IllegalArgumentException("Sucursal destino no encontrada"))
        if (sourceBranch.companyId != ctx.companyId || targetBranch.companyId != ctx.companyId) {
            return Result.failure(SecurityException("No se permiten traspasos entre empresas distintas"))
        }

        return runCatching {
            val created = transactionRunner.runInTransaction {
                val folio = generateFolio()
                val initialStatus = if (submitForAuth) TransferStatus.PENDING_AUTH else TransferStatus.DRAFT
                val transferId = transferDao.insertTransfer(
                    InventoryTransferEntity(
                        companyId = ctx.companyId,
                        folio = folio,
                        sourceBranchId = sourceBranch.id,
                        sourceBranchName = sourceBranch.commercialName,
                        targetBranchId = targetBranch.id,
                        targetBranchName = targetBranch.commercialName,
                        responsibleUserId = actor.id,
                        responsibleUsername = actor.fullName,
                        status = initialStatus,
                        notes = notes.trim()
                    )
                )

                val itemEntities = items.map { req ->
                    val prod = productDao.findById(req.productId)
                        ?: throw IllegalArgumentException("Producto #${req.productId} no encontrado")
                    InventoryTransferItemEntity(
                        transferId = transferId,
                        productId = prod.id,
                        productGlobalId = prod.globalId,
                        productName = prod.name,
                        internalCode = prod.internalCode,
                        requestedQty = req.requestedQty
                    )
                }
                transferDao.insertItems(itemEntities)
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = sourceBranch.id,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "TRANSFER_CREATED",
                        module = "TRANSFERS",
                        details = "Traspaso $folio: ${sourceBranch.commercialName} -> ${targetBranch.commercialName} (${itemEntities.size} líneas)"
                    )
                )
                transferDao.findWithItemsById(transferId)!!
            }
            syncEngine.enqueueMutation(
                entityType = "INVENTORY_TRANSFER",
                entityGlobalId = created.transfer.globalId,
                operation = "CREATE",
                payload = created.transfer,
                companyId = created.transfer.companyId,
                branchId = created.transfer.sourceBranchId,
                version = created.transfer.version
            )
            created
        }
    }

    suspend fun authorizeTransfer(transferId: Long): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.AUTHORIZE_TRANSFERS, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para autorizar traspasos"))
        }
        return runCatching {
            val updated = transactionRunner.runInTransaction {
                val bundle = transferDao.findWithItemsById(transferId)
                    ?: throw IllegalArgumentException("Traspaso no encontrado")
                if (bundle.transfer.status != TransferStatus.DRAFT && bundle.transfer.status != TransferStatus.PENDING_AUTH) {
                    throw IllegalStateException("Solo se pueden autorizar traspasos en borrador o pendientes")
                }
                val entity = bundle.transfer.copy(
                    status = TransferStatus.AUTHORIZED,
                    authorizedByUserId = actor.id,
                    authorizedByUsername = actor.fullName,
                    version = bundle.transfer.version + 1L
                )
                transferDao.updateTransfer(entity)
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = entity.companyId,
                        branchId = entity.sourceBranchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "TRANSFER_AUTHORIZED",
                        module = "TRANSFERS",
                        details = "Autorizó traspaso ${entity.folio}"
                    )
                )
                entity
            }
            syncEngine.enqueueMutation("INVENTORY_TRANSFER", updated.globalId, "UPDATE", updated, updated.companyId, updated.sourceBranchId, version = updated.version)
        }
    }

    suspend fun dispatchTransfer(transferId: Long): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.AUTHORIZE_TRANSFERS, ctx.branchId) &&
            !actor.hasPermission(PosPermission.MODIFY_INVENTORY, ctx.branchId)
        ) {
            return Result.failure(SecurityException("Sin permiso para despachar mercancía"))
        }
        return runCatching {
            val updated = transactionRunner.runInTransaction {
                val bundle = transferDao.findWithItemsById(transferId)
                    ?: throw IllegalArgumentException("Traspaso no encontrado")
                if (bundle.transfer.status != TransferStatus.AUTHORIZED) {
                    throw IllegalStateException("El traspaso debe estar autorizado antes de enviarse")
                }
                val now = System.currentTimeMillis()
                val updatedItems = mutableListOf<InventoryTransferItemEntity>()

                for (item in bundle.items) {
                    val prod = productDao.findById(item.productId)
                        ?: throw IllegalArgumentException("Producto ${item.productName} no encontrado")
                    val originInv = branchInventoryDao.find(bundle.transfer.sourceBranchId, item.productId)
                    val prevStock = originInv?.stock ?: if (bundle.transfer.sourceBranchId == ctx.branchId) prod.stock else 0.0
                    if (prod.trackInventory && prevStock < item.requestedQty) {
                        throw IllegalArgumentException(
                            "Stock insuficiente en ${bundle.transfer.sourceBranchName} para '${item.productName}' (disp: $prevStock)"
                        )
                    }
                    val newStock = if (prod.trackInventory) (prevStock - item.requestedQty).coerceAtLeast(0.0) else prevStock
                    branchInventoryDao.upsert(
                        (originInv ?: BranchInventoryEntity(
                            companyId = bundle.transfer.companyId,
                            branchId = bundle.transfer.sourceBranchId,
                            productId = prod.id,
                            minStock = prod.minStock
                        )).copy(
                            stock = newStock,
                            version = (originInv?.version ?: 0L) + 1L,
                            updatedAtEpochMillis = now
                        )
                    )
                    if (bundle.transfer.sourceBranchId == ctx.branchId) {
                        productDao.updateStock(prod.id, newStock, now)
                    }
                    movementDao.insert(
                        InventoryMovementEntity(
                            companyId = bundle.transfer.companyId,
                            branchId = bundle.transfer.sourceBranchId,
                            posTerminalId = ctx.posTerminalId,
                            productId = prod.id,
                            productName = prod.name,
                            type = InventoryMovementType.TRANSFER_OUT,
                            quantityDelta = -item.requestedQty,
                            previousStock = prevStock,
                            newStock = newStock,
                            unitCostCents = prod.purchasePriceCents,
                            reason = "Salida por traspaso ${bundle.transfer.folio} hacia ${bundle.transfer.targetBranchName}",
                            referenceTransferId = bundle.transfer.id,
                            userId = actor.id,
                            username = actor.username
                        )
                    )
                    updatedItems.add(item.copy(dispatchedQty = item.requestedQty))
                }

                transferDao.updateItems(updatedItems)
                val entity = bundle.transfer.copy(
                    status = TransferStatus.IN_TRANSIT,
                    dispatchedAtEpochMillis = now,
                    version = bundle.transfer.version + 1L
                )
                transferDao.updateTransfer(entity)
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = entity.companyId,
                        branchId = entity.sourceBranchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "TRANSFER_DISPATCHED",
                        module = "TRANSFERS",
                        details = "Despachó traspaso ${entity.folio} (en tránsito hacia ${entity.targetBranchName})"
                    )
                )
                entity
            }
            syncEngine.enqueueMutation("INVENTORY_TRANSFER", updated.globalId, "UPDATE", updated, updated.companyId, updated.sourceBranchId, version = updated.version)
        }
    }

    suspend fun receiveTransfer(
        transferId: Long,
        receivedQuantitiesByItemId: Map<Long, Double>? = null,
        discrepancyNotes: String = ""
    ): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.AUTHORIZE_TRANSFERS, ctx.branchId) &&
            !actor.hasPermission(PosPermission.MODIFY_INVENTORY, ctx.branchId)
        ) {
            return Result.failure(SecurityException("Sin permiso para recibir traspasos"))
        }

        return runCatching {
            val updated = transactionRunner.runInTransaction {
                val bundle = transferDao.findWithItemsById(transferId)
                    ?: throw IllegalArgumentException("Traspaso no encontrado")
                if (bundle.transfer.status != TransferStatus.IN_TRANSIT) {
                    throw IllegalStateException("Solo se pueden recibir traspasos en tránsito")
                }

                val now = System.currentTimeMillis()
                val updatedItems = mutableListOf<InventoryTransferItemEntity>()
                val autoDiscrepancies = mutableListOf<String>()

                for (item in bundle.items) {
                    val qtyReceived = (receivedQuantitiesByItemId?.get(item.id) ?: item.dispatchedQty)
                        .coerceAtLeast(0.0)
                    if (qtyReceived != item.dispatchedQty) {
                        autoDiscrepancies.add("${item.productName}: enviado ${item.dispatchedQty}, recibido $qtyReceived")
                    }

                    val prod = productDao.findById(item.productId)
                        ?: throw IllegalArgumentException("Producto ${item.productName} no encontrado")
                    val destInv = branchInventoryDao.find(bundle.transfer.targetBranchId, item.productId)
                    val prevStock = destInv?.stock ?: 0.0
                    val newStock = prevStock + qtyReceived

                    branchInventoryDao.upsert(
                        (destInv ?: BranchInventoryEntity(
                            companyId = bundle.transfer.companyId,
                            branchId = bundle.transfer.targetBranchId,
                            productId = prod.id,
                            minStock = prod.minStock
                        )).copy(
                            stock = newStock,
                            version = (destInv?.version ?: 0L) + 1L,
                            updatedAtEpochMillis = now
                        )
                    )
                    if (bundle.transfer.targetBranchId == ctx.branchId) {
                        productDao.updateStock(prod.id, newStock, now)
                    }

                    if (qtyReceived > 0.0) {
                        movementDao.insert(
                            InventoryMovementEntity(
                                companyId = bundle.transfer.companyId,
                                branchId = bundle.transfer.targetBranchId,
                                posTerminalId = ctx.posTerminalId,
                                productId = prod.id,
                                productName = prod.name,
                                type = InventoryMovementType.TRANSFER_IN,
                                quantityDelta = qtyReceived,
                                previousStock = prevStock,
                                newStock = newStock,
                                unitCostCents = prod.purchasePriceCents,
                                reason = "Recepción traspaso ${bundle.transfer.folio} desde ${bundle.transfer.sourceBranchName}",
                                referenceTransferId = bundle.transfer.id,
                                userId = actor.id,
                                username = actor.username
                            )
                        )
                    }
                    updatedItems.add(item.copy(receivedQty = qtyReceived))
                }

                transferDao.updateItems(updatedItems)
                val finalDiscrepancy = buildString {
                    if (discrepancyNotes.isNotBlank()) append(discrepancyNotes.trim())
                    if (autoDiscrepancies.isNotEmpty()) {
                        if (isNotEmpty()) append(" | ")
                        append(autoDiscrepancies.joinToString("; "))
                    }
                }
                val entity = bundle.transfer.copy(
                    status = TransferStatus.RECEIVED,
                    receivedByUserId = actor.id,
                    receivedByUsername = actor.fullName,
                    receivedAtEpochMillis = now,
                    discrepancyNotes = finalDiscrepancy,
                    version = bundle.transfer.version + 1L
                )
                transferDao.updateTransfer(entity)
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = entity.companyId,
                        branchId = entity.targetBranchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "TRANSFER_RECEIVED",
                        module = "TRANSFERS",
                        details = "Recibió traspaso ${entity.folio} en ${entity.targetBranchName}" +
                            if (finalDiscrepancy.isNotBlank()) " [Diferencias: $finalDiscrepancy]" else ""
                    )
                )
                entity
            }
            syncEngine.enqueueMutation("INVENTORY_TRANSFER", updated.globalId, "UPDATE", updated, updated.companyId, updated.targetBranchId, version = updated.version)
        }
    }

    suspend fun cancelTransfer(transferId: Long, reason: String): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.AUTHORIZE_TRANSFERS, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para cancelar traspasos"))
        }
        val cleanReason = reason.trim()
        if (cleanReason.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes indicar el motivo de cancelación"))
        }

        return runCatching {
            val updated = transactionRunner.runInTransaction {
                val bundle = transferDao.findWithItemsById(transferId)
                    ?: throw IllegalArgumentException("Traspaso no encontrado")
                if (bundle.transfer.status == TransferStatus.RECEIVED || bundle.transfer.status == TransferStatus.CANCELLED) {
                    throw IllegalStateException("El traspaso ya fue recibido o cancelado")
                }

                val now = System.currentTimeMillis()
                // Si ya estaba EN TRÁNSITO, revertir existencias a la sucursal origen
                if (bundle.transfer.status == TransferStatus.IN_TRANSIT) {
                    for (item in bundle.items) {
                        val prod = productDao.findById(item.productId) ?: continue
                        val originInv = branchInventoryDao.find(bundle.transfer.sourceBranchId, item.productId)
                        val prevStock = originInv?.stock ?: 0.0
                        val restored = prevStock + item.dispatchedQty
                        branchInventoryDao.upsert(
                            (originInv ?: BranchInventoryEntity(
                                companyId = bundle.transfer.companyId,
                                branchId = bundle.transfer.sourceBranchId,
                                productId = prod.id,
                                minStock = prod.minStock
                            )).copy(
                                stock = restored,
                                version = (originInv?.version ?: 0L) + 1L,
                                updatedAtEpochMillis = now
                            )
                        )
                        if (bundle.transfer.sourceBranchId == ctx.branchId) {
                            productDao.updateStock(prod.id, restored, now)
                        }
                        movementDao.insert(
                            InventoryMovementEntity(
                                companyId = bundle.transfer.companyId,
                                branchId = bundle.transfer.sourceBranchId,
                                posTerminalId = ctx.posTerminalId,
                                productId = prod.id,
                                productName = prod.name,
                                type = InventoryMovementType.TRANSFER_CANCEL_RETURN,
                                quantityDelta = item.dispatchedQty,
                                previousStock = prevStock,
                                newStock = restored,
                                unitCostCents = prod.purchasePriceCents,
                                reason = "Cancelación traspaso ${bundle.transfer.folio}: $cleanReason",
                                referenceTransferId = bundle.transfer.id,
                                userId = actor.id,
                                username = actor.username
                            )
                        )
                    }
                }

                val entity = bundle.transfer.copy(
                    status = TransferStatus.CANCELLED,
                    discrepancyNotes = "Cancelado: $cleanReason",
                    version = bundle.transfer.version + 1L
                )
                transferDao.updateTransfer(entity)
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = entity.companyId,
                        branchId = entity.sourceBranchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "TRANSFER_CANCELLED",
                        module = "TRANSFERS",
                        details = "Canceló traspaso ${entity.folio}: $cleanReason"
                    )
                )
                entity
            }
            syncEngine.enqueueMutation("INVENTORY_TRANSFER", updated.globalId, "UPDATE", updated, updated.companyId, updated.sourceBranchId, version = updated.version)
        }
    }

    private fun generateFolio(): String {
        val date = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "TRF-$date-${(100..999).random()}"
    }
}
