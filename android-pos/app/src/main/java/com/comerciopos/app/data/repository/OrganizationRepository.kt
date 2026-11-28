package com.comerciopos.app.data.repository

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.BranchDao
import com.comerciopos.app.database.dao.BranchInventoryDao
import com.comerciopos.app.database.dao.CategoryDao
import com.comerciopos.app.database.dao.CompanyDao
import com.comerciopos.app.database.dao.PosTerminalDao
import com.comerciopos.app.database.dao.ProductDao
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.CompanyEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.sync.SyncEngine
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OrganizationRepository @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val companyDao: CompanyDao,
    private val branchDao: BranchDao,
    private val posTerminalDao: PosTerminalDao,
    private val categoryDao: CategoryDao,
    private val productDao: ProductDao,
    private val branchInventoryDao: BranchInventoryDao,
    private val auditLogDao: AuditLogDao,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder,
    private val settingsDataStore: SettingsDataStore,
    private val syncEngine: SyncEngine
) {
    fun observeBranches(companyId: Long): Flow<List<BranchEntity>> =
        branchDao.observeByCompany(companyId)

    fun observeActiveBranches(companyId: Long): Flow<List<BranchEntity>> =
        branchDao.observeActiveByCompany(companyId)

    fun observeTerminals(companyId: Long): Flow<List<PosTerminalEntity>> =
        posTerminalDao.observeByCompany(companyId)

    fun observeActiveTerminalsByBranch(branchId: Long): Flow<List<PosTerminalEntity>> =
        posTerminalDao.observeActiveByBranch(branchId)

    suspend fun applyBusinessVertical(
        vertical: BusinessVertical,
        businessName: String? = null,
        customExtraFieldLabel: String? = null,
        seedDefaultCategories: Boolean = true
    ): Result<Unit> = runCatching {
        val actor = sessionManager.currentUser.value
        val ctx = activeContextHolder.current
        val company = companyDao.findById(ctx.companyId)
            ?: CompanyEntity(id = ctx.companyId, name = businessName ?: ctx.companyName, vertical = vertical)

        val finalName = businessName?.trim()?.takeIf { it.isNotBlank() } ?: company.name
        val extraLabel = customExtraFieldLabel?.trim()?.takeIf { it.isNotBlank() } ?: vertical.defaultExtraFieldLabel

        transactionRunner.runInTransaction {
            val updatedCompany = company.copy(
                name = finalName,
                vertical = vertical,
                version = company.version + 1,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
            if (companyDao.findById(updatedCompany.id) == null) {
                companyDao.insert(updatedCompany)
            } else {
                companyDao.update(updatedCompany)
            }

            if (seedDefaultCategories) {
                for (catName in vertical.defaultCategories) {
                    if (categoryDao.findByName(ctx.companyId, catName) == null) {
                        val cat = CategoryEntity(
                            companyId = ctx.companyId,
                            name = catName,
                            description = "Categoría sugerida para ${vertical.displayName}"
                        )
                        categoryDao.insert(cat)
                    }
                }
            }

            auditLogDao.insert(
                AuditLogEntity(
                    companyId = ctx.companyId,
                    branchId = ctx.branchId,
                    posTerminalId = ctx.posTerminalId,
                    userId = actor?.id,
                    username = actor?.username ?: "system",
                    action = "VERTICAL_CONFIGURED",
                    module = "SETTINGS",
                    details = "Giro comercial aplicado: ${vertical.displayName} ($finalName)"
                )
            )
        }

        settingsDataStore.updateSettings {
            it.copy(
                businessName = finalName,
                vertical = vertical,
                verticalConfigured = true,
                customVerticalExtraFieldLabel = extraLabel
            )
        }
        activeContextHolder.refreshContext()
    }

    suspend fun saveBranch(branch: BranchEntity): Result<Long> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_BRANCHES)) {
            return Result.failure(SecurityException("Sin permiso para administrar sucursales"))
        }
        val cleanCode = branch.code.trim().uppercase()
        val cleanName = branch.commercialName.trim()
        if (cleanCode.isBlank() || cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Código y nombre comercial de sucursal son obligatorios"))
        }
        val ctx = activeContextHolder.current
        val existingByCode = branchDao.findByCode(ctx.companyId, cleanCode)
        if (existingByCode != null && existingByCode.id != branch.id) {
            return Result.failure(IllegalArgumentException("Ya existe una sucursal con código $cleanCode"))
        }

        return runCatching {
            val savedBranch = transactionRunner.runInTransaction {
                val isNew = branch.id == 0L
                val entity = branch.copy(
                    companyId = ctx.companyId,
                    code = cleanCode,
                    commercialName = cleanName,
                    address = branch.address.trim(),
                    phone = branch.phone.trim(),
                    managerName = branch.managerName.trim(),
                    schedule = branch.schedule.trim().ifBlank { "09:00 - 20:00" },
                    ticketHeader = branch.ticketHeader.trim(),
                    ticketFooter = branch.ticketFooter.trim(),
                    fiscalData = branch.fiscalData.trim(),
                    version = if (isNew) 1L else branch.version + 1L,
                    updatedAtEpochMillis = System.currentTimeMillis()
                )
                val branchId = if (isNew) {
                    val newId = branchDao.insert(entity)
                    // Crear Caja 1 automáticamente para la nueva sucursal
                    posTerminalDao.insert(
                        PosTerminalEntity(
                            companyId = ctx.companyId,
                            branchId = newId,
                            terminalCode = "CAJA-1",
                            name = "Caja 1 ($cleanCode)"
                        )
                    )
                    // Inicializar registros de inventario por sucursal en 0 para productos existentes
                    val existingProducts = productDao.getAll().filter { it.companyId == ctx.companyId }
                    for (prod in existingProducts) {
                        if (branchInventoryDao.find(newId, prod.id) == null) {
                            branchInventoryDao.upsert(
                                BranchInventoryEntity(
                                    companyId = ctx.companyId,
                                    branchId = newId,
                                    productId = prod.id,
                                    stock = 0.0,
                                    minStock = prod.minStock
                                )
                            )
                        }
                    }
                    newId
                } else {
                    branchDao.update(entity)
                    entity.id
                }

                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = if (isNew) "BRANCH_CREATED" else "BRANCH_UPDATED",
                        module = "BRANCHES",
                        details = "${if (isNew) "Creó" else "Actualizó"} sucursal '$cleanName' ($cleanCode)"
                    )
                )
                branchDao.findById(branchId) ?: entity.copy(id = branchId)
            }
            syncEngine.enqueueMutation(
                entityType = "BRANCH",
                entityGlobalId = savedBranch.globalId,
                operation = if (branch.id == 0L) "CREATE" else "UPDATE",
                payload = savedBranch,
                companyId = savedBranch.companyId,
                branchId = savedBranch.id,
                version = savedBranch.version
            )
            activeContextHolder.refreshContext()
            savedBranch.id
        }
    }

    suspend fun setBranchActive(branchId: Long, active: Boolean): Result<Unit> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_BRANCHES)) {
            return Result.failure(SecurityException("Sin permiso para modificar sucursales"))
        }
        val target = branchDao.findById(branchId)
            ?: return Result.failure(IllegalArgumentException("Sucursal no encontrada"))
        if (!active && branchDao.getByCompany(target.companyId).count { it.isActive && it.id != branchId } == 0) {
            return Result.failure(IllegalStateException("Debe existir al menos una sucursal activa"))
        }
        val updated = target.copy(
            isActive = active,
            version = target.version + 1L,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        branchDao.update(updated)
        syncEngine.enqueueMutation(
            entityType = "BRANCH",
            entityGlobalId = updated.globalId,
            operation = "UPDATE",
            payload = updated,
            companyId = updated.companyId,
            branchId = updated.id,
            version = updated.version
        )
        activeContextHolder.refreshContext()
        return Result.success(Unit)
    }

    suspend fun savePosTerminal(terminal: PosTerminalEntity): Result<Long> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_BRANCHES)) {
            return Result.failure(SecurityException("Sin permiso para administrar puntos de venta"))
        }
        val cleanCode = terminal.terminalCode.trim().uppercase()
        val cleanName = terminal.name.trim()
        if (cleanCode.isBlank() || cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Código y nombre del punto de venta son obligatorios"))
        }
        val existing = posTerminalDao.findByCode(terminal.branchId, cleanCode)
        if (existing != null && existing.id != terminal.id) {
            return Result.failure(IllegalArgumentException("Ya existe un punto de venta $cleanCode en esta sucursal"))
        }

        return runCatching {
            val ctx = activeContextHolder.current
            val isNew = terminal.id == 0L
            val sanitized = terminal.copy(
                companyId = ctx.companyId,
                terminalCode = cleanCode,
                name = cleanName,
                version = if (isNew) 1L else terminal.version + 1L,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
            val id = if (isNew) {
                posTerminalDao.insert(sanitized)
            } else {
                posTerminalDao.update(sanitized)
                sanitized.id
            }
            val saved = posTerminalDao.findById(id) ?: sanitized.copy(id = id)
            auditLogDao.insert(
                AuditLogEntity(
                    companyId = ctx.companyId,
                    branchId = saved.branchId,
                    posTerminalId = saved.id,
                    userId = actor.id,
                    username = actor.username,
                    action = if (isNew) "POS_CREATED" else "POS_UPDATED",
                    module = "BRANCHES",
                    details = "Punto de venta '$cleanName' ($cleanCode) en sucursal #${saved.branchId}"
                )
            )
            syncEngine.enqueueMutation(
                entityType = "POS_TERMINAL",
                entityGlobalId = saved.globalId,
                operation = if (isNew) "CREATE" else "UPDATE",
                payload = saved,
                companyId = saved.companyId,
                branchId = saved.branchId,
                posTerminalId = saved.id,
                version = saved.version
            )
            activeContextHolder.refreshContext()
            id
        }
    }

    suspend fun assignPrinterToTerminal(terminalId: Long, printerName: String, printerMac: String): Result<Unit> {
        val terminal = posTerminalDao.findById(terminalId)
            ?: return Result.failure(IllegalArgumentException("Punto de venta no encontrado"))
        val updated = terminal.copy(
            printerName = printerName,
            printerMacAddress = printerMac,
            version = terminal.version + 1L,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        posTerminalDao.update(updated)
        settingsDataStore.saveSelectedPrinter(printerName, printerMac)
        return Result.success(Unit)
    }
}
