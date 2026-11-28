package com.comerciopos.app.data.repository

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.BranchDao
import com.comerciopos.app.database.dao.BranchInventoryDao
import com.comerciopos.app.database.dao.CategoryDao
import com.comerciopos.app.database.dao.InventoryMovementDao
import com.comerciopos.app.database.dao.ProductBarcodeDao
import com.comerciopos.app.database.dao.ProductDao
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.ProductBarcodeEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.sync.SyncEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ProductAndInventoryRepository @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val categoryDao: CategoryDao,
    private val productDao: ProductDao,
    private val productBarcodeDao: ProductBarcodeDao,
    private val branchInventoryDao: BranchInventoryDao,
    private val branchDao: BranchDao,
    private val movementDao: InventoryMovementDao,
    private val auditLogDao: AuditLogDao,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder,
    private val syncEngine: SyncEngine
) {

    fun observeCategories(): Flow<List<CategoryEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx -> categoryDao.observeActive(ctx.companyId) }

    fun observeAllCategories(): Flow<List<CategoryEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx -> categoryDao.observeAll(ctx.companyId) }

    /**
     * Proyecta los productos del catálogo junto con el stock específico de la sucursal activa
     * (o de la sucursal solicitada).
     */
    fun observeAllProductsForBranch(branchIdOverride: Long? = null): Flow<List<ProductEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            val targetBranchId = branchIdOverride ?: ctx.branchId
            combine(
                productDao.observeAll(ctx.companyId),
                branchInventoryDao.observeByBranch(targetBranchId)
            ) { products, branchStocks ->
                val stockMap = branchStocks.associateBy { it.productId }
                products.map { p ->
                    val bi = stockMap[p.id]
                    if (bi != null) p.copy(stock = bi.stock, minStock = bi.minStock) else p
                }
            }
        }

    fun observeActiveProductsForBranch(branchIdOverride: Long? = null): Flow<List<ProductEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            val targetBranchId = branchIdOverride ?: ctx.branchId
            combine(
                productDao.observeActive(ctx.companyId),
                branchInventoryDao.observeByBranch(targetBranchId)
            ) { products, branchStocks ->
                val stockMap = branchStocks.associateBy { it.productId }
                products.map { p ->
                    val bi = stockMap[p.id]
                    if (bi != null) p.copy(stock = bi.stock, minStock = bi.minStock) else p
                }
            }
        }

    fun observeAllBranchInventories(): Flow<List<BranchInventoryEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            branchInventoryDao.observeByCompany(ctx.companyId)
        }

    fun observeAllBarcodes(): Flow<List<ProductBarcodeEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            productBarcodeDao.observeByCompany(ctx.companyId)
        }

    fun observeBarcodesForProduct(productId: Long): Flow<List<ProductBarcodeEntity>> =
        productBarcodeDao.observeForProduct(productId)

    fun observeRecentMovements(limit: Int = 300): Flow<List<InventoryMovementEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            movementDao.observeRecentForBranch(ctx.companyId, ctx.branchId, limit)
        }

    fun observeCompanyMovements(limit: Int = 500): Flow<List<InventoryMovementEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx ->
            movementDao.observeRecentByCompany(ctx.companyId, limit)
        }

    fun observeMovementsForProduct(productId: Long): Flow<List<InventoryMovementEntity>> =
        movementDao.observeForProduct(productId)

    suspend fun findByBarcodeOrAlias(barcode: String, branchIdOverride: Long? = null): ProductEntity? {
        val clean = barcode.trim()
        if (clean.isBlank()) return null
        val ctx = activeContextHolder.current
        val targetBranchId = branchIdOverride ?: ctx.branchId

        val direct = productDao.findByBarcode(ctx.companyId, clean)
            ?: productBarcodeDao.findByBarcode(ctx.companyId, clean)?.let { alias ->
                productDao.findById(alias.productId)?.takeIf { it.isActive }
            }
            ?: productDao.findByInternalCode(ctx.companyId, clean)?.takeIf { it.isActive }
            ?: return null

        val branchStock = branchInventoryDao.find(targetBranchId, direct.id)
        return if (branchStock != null) {
            direct.copy(stock = branchStock.stock, minStock = branchStock.minStock)
        } else {
            direct
        }
    }

    suspend fun createCategory(name: String, description: String = ""): Result<Long> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.REGISTER_PRODUCTS, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para administrar categorías"))
        }
        val clean = name.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("El nombre de categoría es obligatorio"))
        if (categoryDao.findByName(ctx.companyId, clean) != null) {
            return Result.failure(IllegalArgumentException("La categoría '$clean' ya existe"))
        }
        val entity = CategoryEntity(companyId = ctx.companyId, name = clean, description = description.trim())
        val id = categoryDao.insert(entity)
        val saved = entity.copy(id = id)
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor.id,
                username = actor.username,
                action = "CATEGORY_CREATED",
                module = "PRODUCTS",
                details = "Categoría creada: $clean"
            )
        )
        syncEngine.enqueueMutation("CATEGORY", saved.globalId, "CREATE", saved, ctx.companyId, ctx.branchId)
        return Result.success(id)
    }

    suspend fun saveProduct(
        product: ProductEntity,
        alternativeBarcodes: List<String> = emptyList()
    ): Result<Long> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        val isNew = product.id == 0L
        if (isNew && !actor.hasPermission(PosPermission.REGISTER_PRODUCTS, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para registrar productos"))
        }
        if (!isNew && !actor.hasPermission(PosPermission.REGISTER_PRODUCTS, ctx.branchId) &&
            !actor.hasPermission(PosPermission.MODIFY_PRICES, ctx.branchId)
        ) {
            return Result.failure(SecurityException("Sin permiso para editar productos"))
        }
        if (product.name.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("El nombre del producto es obligatorio"))
        }
        val cleanCode = product.internalCode.trim()
        if (cleanCode.isBlank()) {
            return Result.failure(IllegalArgumentException("El código interno es obligatorio"))
        }
        if (product.salePriceCents < 0 || product.purchasePriceCents < 0) {
            return Result.failure(IllegalArgumentException("Los precios no pueden ser negativos"))
        }
        if (product.stock < 0 || product.minStock < 0) {
            return Result.failure(IllegalArgumentException("Las existencias no pueden ser negativas"))
        }

        val existingByCode = productDao.findByInternalCode(ctx.companyId, cleanCode)
        if (existingByCode != null && existingByCode.id != product.id) {
            return Result.failure(IllegalArgumentException("Ya existe otro producto con el código interno $cleanCode"))
        }

        val primaryBarcode = product.barcode?.trim()?.takeIf { it.isNotBlank() }
        if (primaryBarcode != null) {
            val conflictProd = productDao.findByBarcode(ctx.companyId, primaryBarcode)
            if (conflictProd != null && conflictProd.id != product.id) {
                return Result.failure(IllegalArgumentException("El código de barras $primaryBarcode ya pertenece a '${conflictProd.name}'"))
            }
            val conflictAlias = productBarcodeDao.findByBarcode(ctx.companyId, primaryBarcode)
            if (conflictAlias != null && conflictAlias.productId != product.id) {
                return Result.failure(IllegalArgumentException("El código alternativo $primaryBarcode ya está asignado a otro producto"))
            }
        }

        val cleanAliases = alternativeBarcodes
            .map { it.trim() }
            .filter { it.isNotBlank() && it != primaryBarcode }
            .distinct()

        for (alias in cleanAliases) {
            val conflictProd = productDao.findByBarcode(ctx.companyId, alias)
            if (conflictProd != null && conflictProd.id != product.id) {
                return Result.failure(IllegalArgumentException("El código $alias ya está asignado a '${conflictProd.name}'"))
            }
            val conflictAlias = productBarcodeDao.findByBarcode(ctx.companyId, alias)
            if (conflictAlias != null && conflictAlias.productId != product.id) {
                return Result.failure(IllegalArgumentException("El código alternativo $alias ya está asignado a otro producto"))
            }
        }

        val now = System.currentTimeMillis()
        val sanitized = product.copy(
            companyId = ctx.companyId,
            name = product.name.trim(),
            description = product.description.trim(),
            internalCode = cleanCode,
            barcode = primaryBarcode,
            unitOfMeasure = product.unitOfMeasure.trim().ifBlank { "PZA" },
            sizeLabel = product.sizeLabel.trim(),
            colorLabel = product.colorLabel.trim(),
            variantsSummary = product.variantsSummary.trim(),
            extraFieldValue = product.extraFieldValue.trim(),
            version = if (isNew) 1L else product.version + 1L,
            updatedAtEpochMillis = now
        )

        val savedProduct = transactionRunner.runInTransaction {
            val savedId = if (isNew) {
                val newId = productDao.insert(sanitized)
                // Inicializar inventario para la sucursal activa con el stock inicial y en 0 para las demás sucursales
                val allBranches = branchDao.getByCompany(ctx.companyId)
                val branchesToInit = if (allBranches.isEmpty()) listOf(ctx.branchId) else allBranches.map { it.id }
                for (bId in branchesToInit) {
                    val qty = if (bId == ctx.branchId) sanitized.stock else 0.0
                    branchInventoryDao.upsert(
                        BranchInventoryEntity(
                            companyId = ctx.companyId,
                            branchId = bId,
                            productId = newId,
                            stock = qty,
                            minStock = sanitized.minStock
                        )
                    )
                }
                if (sanitized.trackInventory && sanitized.stock > 0.0) {
                    movementDao.insert(
                        InventoryMovementEntity(
                            companyId = ctx.companyId,
                            branchId = ctx.branchId,
                            posTerminalId = ctx.posTerminalId,
                            productId = newId,
                            productName = sanitized.name,
                            type = InventoryMovementType.ENTRY,
                            quantityDelta = sanitized.stock,
                            previousStock = 0.0,
                            newStock = sanitized.stock,
                            unitCostCents = sanitized.purchasePriceCents,
                            reason = "Inventario inicial (${ctx.branchName})",
                            userId = actor.id,
                            username = actor.username
                        )
                    )
                }
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "PRODUCT_CREATED",
                        module = "PRODUCTS",
                        details = "Registró '${sanitized.name}' (${sanitized.internalCode})"
                    )
                )
                newId
            } else {
                val current = productDao.findById(sanitized.id)
                    ?: throw IllegalArgumentException("Producto no encontrado")
                if (current.salePriceCents != sanitized.salePriceCents &&
                    !actor.hasPermission(PosPermission.MODIFY_PRICES, ctx.branchId)
                ) {
                    throw SecurityException("Sin permiso para modificar precios")
                }
                productDao.update(sanitized.copy(stock = current.stock))
                // Sincronizar stock mínimo en inventario de sucursal activa
                val currentBranchInv = branchInventoryDao.find(ctx.branchId, sanitized.id)
                if (currentBranchInv != null) {
                    branchInventoryDao.upsert(
                        currentBranchInv.copy(
                            minStock = sanitized.minStock,
                            version = currentBranchInv.version + 1L,
                            updatedAtEpochMillis = now
                        )
                    )
                }
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = ctx.branchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "PRODUCT_UPDATED",
                        module = "PRODUCTS",
                        details = "Actualizó '${sanitized.name}' (${sanitized.internalCode})"
                    )
                )
                sanitized.id
            }

            // Guardar códigos alternativos si se proveyeron
            val existingAliases = productBarcodeDao.getAll().filter { it.productId == savedId }
            val existingSet = existingAliases.map { it.barcode }.toSet()
            for (alias in cleanAliases) {
                if (!existingSet.contains(alias)) {
                    productBarcodeDao.insert(
                        ProductBarcodeEntity(
                            companyId = ctx.companyId,
                            productId = savedId,
                            barcode = alias,
                            label = "Alternativo",
                            isPrimary = false
                        )
                    )
                }
            }

            productDao.findById(savedId) ?: sanitized.copy(id = savedId)
        }

        syncEngine.enqueueMutation(
            entityType = "PRODUCT",
            entityGlobalId = savedProduct.globalId,
            operation = if (isNew) "CREATE" else "UPDATE",
            payload = savedProduct,
            companyId = ctx.companyId,
            branchId = ctx.branchId,
            version = savedProduct.version
        )
        return Result.success(savedProduct.id)
    }

    suspend fun addAlternativeBarcode(productId: Long, barcode: String, label: String = "Alternativo"): Result<Long> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.REGISTER_PRODUCTS, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para gestionar códigos de barras"))
        }
        val clean = barcode.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Ingresa un código válido"))
        val existingProd = productDao.findByBarcode(ctx.companyId, clean)
        if (existingProd != null) {
            return Result.failure(IllegalArgumentException("Este código ya es código principal de '${existingProd.name}'"))
        }
        val existingAlias = productBarcodeDao.findByBarcode(ctx.companyId, clean)
        if (existingAlias != null) {
            return Result.failure(IllegalArgumentException("Este código alternativo ya está registrado"))
        }
        val id = productBarcodeDao.insert(
            ProductBarcodeEntity(
                companyId = ctx.companyId,
                productId = productId,
                barcode = clean,
                label = label.trim().ifBlank { "Alternativo" },
                isPrimary = false
            )
        )
        return Result.success(id)
    }

    suspend fun removeAlternativeBarcode(barcodeEntryId: Long): Result<Unit> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.REGISTER_PRODUCTS, activeContextHolder.current.branchId)) {
            return Result.failure(SecurityException("Sin permiso para eliminar códigos alternativos"))
        }
        productBarcodeDao.deleteById(barcodeEntryId)
        return Result.success(Unit)
    }

    suspend fun duplicateProduct(productId: Long): Result<Long> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.REGISTER_PRODUCTS, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para duplicar productos"))
        }
        val source = productDao.findById(productId)
            ?: return Result.failure(IllegalArgumentException("Producto origen no encontrado"))
        val suffix = (System.currentTimeMillis() % 10_000).toString()
        val copy = source.copy(
            id = 0L,
            globalId = java.util.UUID.randomUUID().toString(),
            name = "${source.name} (Copia)",
            internalCode = "${source.internalCode}-$suffix",
            barcode = null,
            stock = 0.0,
            createdAtEpochMillis = System.currentTimeMillis(),
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        return saveProduct(copy)
    }

    suspend fun setProductActive(productId: Long, active: Boolean): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (!actor.hasPermission(PosPermission.REGISTER_PRODUCTS, ctx.branchId)) {
            return Result.failure(SecurityException("Sin permiso para modificar productos"))
        }
        val product = productDao.findById(productId)
            ?: return Result.failure(IllegalArgumentException("Producto no encontrado"))
        val updated = product.copy(
            isActive = active,
            version = product.version + 1L,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        productDao.update(updated)
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor.id,
                username = actor.username,
                action = if (active) "PRODUCT_ACTIVATED" else "PRODUCT_DEACTIVATED",
                module = "PRODUCTS",
                details = "${if (active) "Activó" else "Desactivó"} '${product.name}'"
            )
        )
        syncEngine.enqueueMutation("PRODUCT", updated.globalId, "UPDATE", updated, ctx.companyId, ctx.branchId, version = updated.version)
        return Result.success(Unit)
    }

    suspend fun adjustInventory(
        productId: Long,
        type: InventoryMovementType,
        quantity: Double,
        reason: String,
        branchIdOverride: Long? = null
    ): Result<Unit> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        val targetBranchId = branchIdOverride ?: ctx.branchId
        if (!actor.hasPermission(PosPermission.MODIFY_INVENTORY, targetBranchId)) {
            return Result.failure(SecurityException("Sin permiso para modificar inventario"))
        }
        if (!actor.canAccessBranch(targetBranchId)) {
            return Result.failure(SecurityException("Sin acceso a la sucursal seleccionada"))
        }
        if (quantity < 0.0) {
            return Result.failure(IllegalArgumentException("La cantidad no puede ser negativa"))
        }
        if (type != InventoryMovementType.ADJUSTMENT && quantity <= 0.0) {
            return Result.failure(IllegalArgumentException("La cantidad debe ser mayor a cero"))
        }
        if (reason.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("El motivo del movimiento es obligatorio"))
        }

        return runCatching {
            val savedInventory = transactionRunner.runInTransaction {
                val product = productDao.findById(productId)
                    ?: throw IllegalArgumentException("Producto no encontrado")
                if (!product.trackInventory) {
                    throw IllegalStateException("Este producto no tiene control de inventario habilitado")
                }

                val existingBranchInv = branchInventoryDao.find(targetBranchId, productId)
                val previousStock = existingBranchInv?.stock ?: product.stock
                val newStock = when (type) {
                    InventoryMovementType.ENTRY, InventoryMovementType.RETURN -> previousStock + quantity
                    InventoryMovementType.EXIT, InventoryMovementType.SHRINKAGE -> {
                        val resultStock = previousStock - quantity
                        if (resultStock < 0.0) {
                            throw IllegalArgumentException("Existencia insuficiente en sucursal (disponible: $previousStock)")
                        }
                        resultStock
                    }
                    InventoryMovementType.ADJUSTMENT -> quantity
                    else -> throw IllegalArgumentException("Tipo de movimiento no permitido manualmente")
                }

                val delta = newStock - previousStock
                val now = System.currentTimeMillis()
                val updatedInv = (existingBranchInv ?: BranchInventoryEntity(
                    companyId = ctx.companyId,
                    branchId = targetBranchId,
                    productId = productId,
                    minStock = product.minStock
                )).copy(
                    stock = newStock,
                    version = (existingBranchInv?.version ?: 0L) + 1L,
                    updatedAtEpochMillis = now
                )
                branchInventoryDao.upsert(updatedInv)
                if (targetBranchId == ctx.branchId) {
                    productDao.updateStock(productId, newStock, now)
                }

                movementDao.insert(
                    InventoryMovementEntity(
                        companyId = ctx.companyId,
                        branchId = targetBranchId,
                        posTerminalId = ctx.posTerminalId,
                        productId = product.id,
                        productName = product.name,
                        type = type,
                        quantityDelta = delta,
                        previousStock = previousStock,
                        newStock = newStock,
                        unitCostCents = product.purchasePriceCents,
                        reason = reason.trim(),
                        userId = actor.id,
                        username = actor.username
                    )
                )
                auditLogDao.insert(
                    AuditLogEntity(
                        companyId = ctx.companyId,
                        branchId = targetBranchId,
                        posTerminalId = ctx.posTerminalId,
                        userId = actor.id,
                        username = actor.username,
                        action = "INVENTORY_${type.name}",
                        module = "INVENTORY",
                        details = "${product.name} (Suc#$targetBranchId): $previousStock -> $newStock (${reason.trim()})"
                    )
                )
                updatedInv
            }

            syncEngine.enqueueMutation(
                entityType = "BRANCH_INVENTORY",
                entityGlobalId = savedInventory.globalId,
                operation = "UPSERT",
                payload = savedInventory,
                companyId = savedInventory.companyId,
                branchId = savedInventory.branchId,
                version = savedInventory.version
            )
        }
    }
}
