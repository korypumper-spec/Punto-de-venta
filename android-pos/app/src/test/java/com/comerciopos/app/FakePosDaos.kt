package com.comerciopos.app

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.BootstrapAdminInitializer
import com.comerciopos.app.authentication.ContextPreferencesStore
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.core.security.PasswordHasher
import com.comerciopos.app.data.repository.AuthAndUserRepository
import com.comerciopos.app.data.repository.CashRegisterRepository
import com.comerciopos.app.data.repository.ProductAndInventoryRepository
import com.comerciopos.app.data.repository.SalesRepository
import com.comerciopos.app.data.repository.TransferRepository
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.BranchDao
import com.comerciopos.app.database.dao.BranchInventoryDao
import com.comerciopos.app.database.dao.CashShiftDao
import com.comerciopos.app.database.dao.CategoryDao
import com.comerciopos.app.database.dao.CompanyDao
import com.comerciopos.app.database.dao.CustomerDao
import com.comerciopos.app.database.dao.InventoryMovementDao
import com.comerciopos.app.database.dao.InventoryTransferDao
import com.comerciopos.app.database.dao.PosTerminalDao
import com.comerciopos.app.database.dao.ProductBarcodeDao
import com.comerciopos.app.database.dao.ProductDao
import com.comerciopos.app.database.dao.SaleDao
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.dao.SupplierDao
import com.comerciopos.app.database.dao.SyncOutboxDao
import com.comerciopos.app.database.dao.TransferWithItems
import com.comerciopos.app.database.dao.UserBranchAccessDao
import com.comerciopos.app.database.dao.UserDao
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.CashMovementEntity
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.CompanyEntity
import com.comerciopos.app.database.entity.CustomerEntity
import com.comerciopos.app.database.entity.InventoryMovementEntity
import com.comerciopos.app.database.entity.InventoryTransferEntity
import com.comerciopos.app.database.entity.InventoryTransferItemEntity
import com.comerciopos.app.database.entity.PaymentEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.database.entity.ProductBarcodeEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.database.entity.SaleEntity
import com.comerciopos.app.database.entity.SaleItemEntity
import com.comerciopos.app.database.entity.SupplierEntity
import com.comerciopos.app.database.entity.SyncOutboxEntity
import com.comerciopos.app.database.entity.SyncStateEntity
import com.comerciopos.app.database.entity.UserBranchAccessEntity
import com.comerciopos.app.database.entity.UserEntity
import com.comerciopos.app.domain.model.CashShiftStatus
import com.comerciopos.app.domain.model.SaleStatus
import com.comerciopos.app.domain.model.SyncStatus
import com.comerciopos.app.sync.NetworkChecker
import com.comerciopos.app.sync.SyncEngine
import com.comerciopos.app.sync.SyncSettingsProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeTransactionRunner : TransactionRunner {
    override suspend fun <R> runInTransaction(block: suspend () -> R): R = block()
    override fun checkpointWal() {}
}

class InMemoryContextPreferencesStore(
    private var companyId: Long = 1L,
    private var branchId: Long = 1L,
    private var terminalId: Long = 1L
) : ContextPreferencesStore {
    override suspend fun getSavedContextIds(): Triple<Long, Long, Long> =
        Triple(companyId, branchId, terminalId)

    override suspend fun saveActiveContext(companyId: Long, branchId: Long, terminalId: Long) {
        this.companyId = companyId
        this.branchId = branchId
        this.terminalId = terminalId
    }
}

class FakeNetworkChecker(var online: Boolean = false) : NetworkChecker {
    override fun isNetworkAvailable(): Boolean = online
}

class FakeSyncSettingsProvider(
    var syncServerUrl: String = "",
    var autoSyncEnabled: Boolean = false
) : SyncSettingsProvider {
    override suspend fun getSyncServerUrl(): String = syncServerUrl
    override suspend fun isAutoSyncEnabled(): Boolean = autoSyncEnabled
}

class FakeCompanyDao : CompanyDao {
    private val items = MutableStateFlow<List<CompanyEntity>>(emptyList())
    private var nextId = 1L
    override fun observeActive(): Flow<List<CompanyEntity>> = items.map { it.filter { c -> c.isActive } }
    override suspend fun getAll(): List<CompanyEntity> = items.value
    override suspend fun findById(id: Long): CompanyEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun insert(company: CompanyEntity): Long {
        val id = if (company.id == 0L) nextId++ else {
            nextId = maxOf(nextId, company.id + 1)
            company.id
        }
        items.value = items.value + company.copy(id = id)
        return id
    }
    override suspend fun insertAll(companies: List<CompanyEntity>) { items.value = companies }
    override suspend fun update(company: CompanyEntity) {
        items.value = items.value.map { if (it.id == company.id) company else it }
    }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeBranchDao : BranchDao {
    private val items = MutableStateFlow<List<BranchEntity>>(emptyList())
    private var nextId = 1L
    override fun observeByCompany(companyId: Long): Flow<List<BranchEntity>> =
        items.map { it.filter { b -> b.companyId == companyId } }
    override fun observeActiveByCompany(companyId: Long): Flow<List<BranchEntity>> =
        items.map { it.filter { b -> b.companyId == companyId && b.isActive } }
    override suspend fun getAll(): List<BranchEntity> = items.value
    override suspend fun getByCompany(companyId: Long): List<BranchEntity> =
        items.value.filter { it.companyId == companyId }
    override suspend fun findById(id: Long): BranchEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun findByCode(companyId: Long, code: String): BranchEntity? =
        items.value.firstOrNull { it.companyId == companyId && it.code.equals(code, ignoreCase = true) }
    override suspend fun insert(branch: BranchEntity): Long {
        val id = if (branch.id == 0L) nextId++ else {
            nextId = maxOf(nextId, branch.id + 1)
            branch.id
        }
        items.value = items.value + branch.copy(id = id)
        return id
    }
    override suspend fun insertAll(branches: List<BranchEntity>) { items.value = branches }
    override suspend fun update(branch: BranchEntity) {
        items.value = items.value.map { if (it.id == branch.id) branch else it }
    }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakePosTerminalDao : PosTerminalDao {
    private val items = MutableStateFlow<List<PosTerminalEntity>>(emptyList())
    private var nextId = 1L
    override fun observeByCompany(companyId: Long): Flow<List<PosTerminalEntity>> =
        items.map { it.filter { t -> t.companyId == companyId } }
    override fun observeActiveByBranch(branchId: Long): Flow<List<PosTerminalEntity>> =
        items.map { it.filter { t -> t.branchId == branchId && t.isActive } }
    override suspend fun getAll(): List<PosTerminalEntity> = items.value
    override suspend fun getByBranch(branchId: Long): List<PosTerminalEntity> =
        items.value.filter { it.branchId == branchId }
    override suspend fun findById(id: Long): PosTerminalEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun findByCode(branchId: Long, code: String): PosTerminalEntity? =
        items.value.firstOrNull { it.branchId == branchId && it.terminalCode.equals(code, ignoreCase = true) }
    override suspend fun insert(terminal: PosTerminalEntity): Long {
        val id = if (terminal.id == 0L) nextId++ else {
            nextId = maxOf(nextId, terminal.id + 1)
            terminal.id
        }
        items.value = items.value + terminal.copy(id = id)
        return id
    }
    override suspend fun insertAll(terminals: List<PosTerminalEntity>) { items.value = terminals }
    override suspend fun update(terminal: PosTerminalEntity) {
        items.value = items.value.map { if (it.id == terminal.id) terminal else it }
    }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeUserDao : UserDao {
    private val items = MutableStateFlow<List<UserEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAll(): Flow<List<UserEntity>> = items
    override fun observeByCompany(companyId: Long): Flow<List<UserEntity>> =
        items.map { it.filter { u -> u.companyId == companyId } }
    override suspend fun getAll(): List<UserEntity> = items.value
    override suspend fun countUsers(): Int = items.value.size
    override suspend fun findByUsername(username: String): UserEntity? =
        items.value.firstOrNull { it.username.equals(username, ignoreCase = true) }
    override suspend fun findById(id: Long): UserEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun insert(user: UserEntity): Long {
        if (items.value.any { it.username.equals(user.username, ignoreCase = true) }) {
            throw IllegalStateException("Duplicate username")
        }
        val id = if (user.id == 0L) nextId++ else user.id
        items.value = items.value + user.copy(id = id)
        return id
    }
    override suspend fun insertAll(users: List<UserEntity>) { items.value = users }
    override suspend fun update(user: UserEntity) {
        items.value = items.value.map { if (it.id == user.id) user else it }
    }
    override suspend fun deleteById(id: Long) { items.value = items.value.filterNot { it.id == id } }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeUserBranchAccessDao : UserBranchAccessDao {
    private val items = MutableStateFlow<List<UserBranchAccessEntity>>(emptyList())
    private var nextId = 1L
    override fun observeByCompany(companyId: Long): Flow<List<UserBranchAccessEntity>> =
        items.map { it.filter { a -> a.companyId == companyId } }
    override suspend fun getForUser(userId: Long): List<UserBranchAccessEntity> =
        items.value.filter { it.userId == userId && it.isActive }
    override suspend fun getAll(): List<UserBranchAccessEntity> = items.value
    override suspend fun insertAll(items: List<UserBranchAccessEntity>) {
        val added = items.map { if (it.id == 0L) it.copy(id = nextId++) else it }
        this.items.value = this.items.value + added
    }
    override suspend fun deleteForUser(userId: Long) {
        items.value = items.value.filterNot { it.userId == userId }
    }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeAuditLogDao : AuditLogDao {
    private val items = MutableStateFlow<List<AuditLogEntity>>(emptyList())
    private var nextId = 1L
    override fun observeRecent(companyId: Long, limit: Int): Flow<List<AuditLogEntity>> =
        items.map { list -> list.filter { it.companyId == companyId }.take(limit) }
    override fun observeByUser(userId: Long, limit: Int): Flow<List<AuditLogEntity>> =
        items.map { list -> list.filter { it.userId == userId }.take(limit) }
    override suspend fun getAll(): List<AuditLogEntity> = items.value
    override suspend fun insert(entry: AuditLogEntity): Long {
        val id = nextId++
        items.value = listOf(entry.copy(id = id)) + items.value
        return id
    }
    override suspend fun insertAll(entries: List<AuditLogEntity>) { items.value = entries }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeCategoryDao : CategoryDao {
    private val items = MutableStateFlow<List<CategoryEntity>>(emptyList())
    private var nextId = 1L
    override fun observeActive(companyId: Long): Flow<List<CategoryEntity>> =
        items.map { it.filter { c -> c.companyId == companyId && c.isActive } }
    override fun observeAll(companyId: Long): Flow<List<CategoryEntity>> =
        items.map { it.filter { c -> c.companyId == companyId } }
    override suspend fun getAll(): List<CategoryEntity> = items.value
    override suspend fun findByName(companyId: Long, name: String): CategoryEntity? =
        items.value.firstOrNull { it.companyId == companyId && it.name.equals(name, ignoreCase = true) }
    override suspend fun insert(category: CategoryEntity): Long {
        val id = if (category.id == 0L) nextId++ else category.id
        items.value = items.value + category.copy(id = id)
        return id
    }
    override suspend fun insertAll(categories: List<CategoryEntity>) { items.value = categories }
    override suspend fun update(category: CategoryEntity) {
        items.value = items.value.map { if (it.id == category.id) category else it }
    }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeProductDao : ProductDao {
    private val items = MutableStateFlow<List<ProductEntity>>(emptyList())
    private var nextId = 1L
    override fun observeAll(companyId: Long): Flow<List<ProductEntity>> =
        items.map { it.filter { p -> p.companyId == companyId } }
    override fun observeActive(companyId: Long): Flow<List<ProductEntity>> =
        items.map { it.filter { p -> p.companyId == companyId && p.isActive } }
    override fun observeLowStock(companyId: Long): Flow<List<ProductEntity>> =
        items.map { it.filter { p -> p.companyId == companyId && p.isActive && p.trackInventory && p.stock <= p.minStock } }
    override fun observeOutOfStock(companyId: Long): Flow<List<ProductEntity>> =
        items.map { it.filter { p -> p.companyId == companyId && p.isActive && p.trackInventory && p.stock <= 0 } }
    override suspend fun getAll(): List<ProductEntity> = items.value
    override suspend fun findById(id: Long): ProductEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun findByBarcode(companyId: Long, barcode: String): ProductEntity? =
        items.value.firstOrNull { it.companyId == companyId && it.barcode == barcode && it.isActive }
    override suspend fun findByInternalCode(companyId: Long, code: String): ProductEntity? =
        items.value.firstOrNull { it.companyId == companyId && it.internalCode.equals(code, ignoreCase = true) }
    override suspend fun insert(product: ProductEntity): Long {
        val id = if (product.id == 0L) nextId++ else product.id
        items.value = items.value + product.copy(id = id)
        return id
    }
    override suspend fun insertAll(products: List<ProductEntity>) { items.value = products }
    override suspend fun update(product: ProductEntity) {
        items.value = items.value.map { if (it.id == product.id) product else it }
    }
    override suspend fun updateStock(productId: Long, newStock: Double, updatedAt: Long) {
        items.value = items.value.map {
            if (it.id == productId) it.copy(stock = newStock, updatedAtEpochMillis = updatedAt) else it
        }
    }
    override suspend fun deleteById(id: Long) { items.value = items.value.filterNot { it.id == id } }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeProductBarcodeDao : ProductBarcodeDao {
    private val items = MutableStateFlow<List<ProductBarcodeEntity>>(emptyList())
    private var nextId = 1L
    override fun observeForProduct(productId: Long): Flow<List<ProductBarcodeEntity>> =
        items.map { it.filter { b -> b.productId == productId } }
    override fun observeByCompany(companyId: Long): Flow<List<ProductBarcodeEntity>> =
        items.map { it.filter { b -> b.companyId == companyId } }
    override suspend fun getAll(): List<ProductBarcodeEntity> = items.value
    override suspend fun findByBarcode(companyId: Long, barcode: String): ProductBarcodeEntity? =
        items.value.firstOrNull { it.companyId == companyId && it.barcode == barcode }
    override suspend fun insert(entry: ProductBarcodeEntity): Long {
        val id = if (entry.id == 0L) nextId++ else entry.id
        items.value = items.value + entry.copy(id = id)
        return id
    }
    override suspend fun insertAll(entries: List<ProductBarcodeEntity>) { items.value = entries }
    override suspend fun deleteById(id: Long) { items.value = items.value.filterNot { it.id == id } }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeBranchInventoryDao : BranchInventoryDao {
    private val items = MutableStateFlow<List<BranchInventoryEntity>>(emptyList())
    private var nextId = 1L
    override fun observeByCompany(companyId: Long): Flow<List<BranchInventoryEntity>> =
        items.map { it.filter { bi -> bi.companyId == companyId } }
    override fun observeByBranch(branchId: Long): Flow<List<BranchInventoryEntity>> =
        items.map { it.filter { bi -> bi.branchId == branchId } }
    override suspend fun getAll(): List<BranchInventoryEntity> = items.value
    override suspend fun find(branchId: Long, productId: Long): BranchInventoryEntity? =
        items.value.firstOrNull { it.branchId == branchId && it.productId == productId }
    override suspend fun upsert(entry: BranchInventoryEntity): Long {
        val existing = find(entry.branchId, entry.productId)
        return if (existing != null) {
            val updated = entry.copy(id = existing.id)
            items.value = items.value.map { if (it.id == existing.id) updated else it }
            existing.id
        } else {
            val id = if (entry.id == 0L) nextId++ else entry.id
            items.value = items.value + entry.copy(id = id)
            id
        }
    }
    override suspend fun insertAll(entries: List<BranchInventoryEntity>) { items.value = entries }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeInventoryMovementDao : InventoryMovementDao {
    private val items = MutableStateFlow<List<InventoryMovementEntity>>(emptyList())
    private var nextId = 1L
    override fun observeRecentForBranch(companyId: Long, branchId: Long, limit: Int): Flow<List<InventoryMovementEntity>> =
        items.map { it.filter { m -> m.companyId == companyId && m.branchId == branchId }.take(limit) }
    override fun observeRecentByCompany(companyId: Long, limit: Int): Flow<List<InventoryMovementEntity>> =
        items.map { it.filter { m -> m.companyId == companyId }.take(limit) }
    override fun observeForProduct(productId: Long): Flow<List<InventoryMovementEntity>> =
        items.map { it.filter { m -> m.productId == productId } }
    override suspend fun getAll(): List<InventoryMovementEntity> = items.value
    override suspend fun insert(movement: InventoryMovementEntity): Long {
        val id = nextId++
        items.value = listOf(movement.copy(id = id)) + items.value
        return id
    }
    override suspend fun insertAll(movements: List<InventoryMovementEntity>) { items.value = movements }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeCustomerDao : CustomerDao {
    private val items = MutableStateFlow<List<CustomerEntity>>(emptyList())
    private var nextId = 1L
    override fun observeActive(companyId: Long): Flow<List<CustomerEntity>> =
        items.map { it.filter { c -> c.companyId == companyId && c.isActive } }
    override suspend fun getAll(): List<CustomerEntity> = items.value
    override suspend fun insert(customer: CustomerEntity): Long {
        val id = if (customer.id == 0L) nextId++ else customer.id
        items.value = items.value + customer.copy(id = id)
        return id
    }
    override suspend fun insertAll(customers: List<CustomerEntity>) { items.value = customers }
    override suspend fun update(customer: CustomerEntity) {
        items.value = items.value.map { if (it.id == customer.id) customer else it }
    }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeSupplierDao : SupplierDao {
    private val items = MutableStateFlow<List<SupplierEntity>>(emptyList())
    private var nextId = 1L
    override fun observeActive(companyId: Long): Flow<List<SupplierEntity>> =
        items.map { it.filter { s -> s.companyId == companyId && s.isActive } }
    override suspend fun getAll(): List<SupplierEntity> = items.value
    override suspend fun insert(supplier: SupplierEntity): Long {
        val id = if (supplier.id == 0L) nextId++ else supplier.id
        items.value = items.value + supplier.copy(id = id)
        return id
    }
    override suspend fun insertAll(suppliers: List<SupplierEntity>) { items.value = suppliers }
    override suspend fun update(supplier: SupplierEntity) {
        items.value = items.value.map { if (it.id == supplier.id) supplier else it }
    }
    override suspend fun deleteAll() { items.value = emptyList() }
}

class FakeSaleDao : SaleDao {
    private val sales = MutableStateFlow<List<SaleEntity>>(emptyList())
    private val saleItems = MutableStateFlow<List<SaleItemEntity>>(emptyList())
    private val payments = MutableStateFlow<List<PaymentEntity>>(emptyList())
    private var nextSaleId = 1L
    private var nextItemId = 1L
    private var nextPaymentId = 1L

    override fun observeRecentForBranch(companyId: Long, branchId: Long, limit: Int): Flow<List<SaleWithItems>> =
        sales.map { list ->
            list.filter { it.companyId == companyId && it.branchId == branchId }.take(limit).map { s ->
                SaleWithItems(s, saleItems.value.filter { it.saleId == s.id }, payments.value.filter { it.saleId == s.id })
            }
        }
    override fun observeRecentForCompany(companyId: Long, limit: Int): Flow<List<SaleWithItems>> =
        sales.map { list ->
            list.filter { it.companyId == companyId }.take(limit).map { s ->
                SaleWithItems(s, saleItems.value.filter { it.saleId == s.id }, payments.value.filter { it.saleId == s.id })
            }
        }
    override fun observeByDateRange(companyId: Long, startMillis: Long, endMillis: Long): Flow<List<SaleWithItems>> =
        sales.map { list ->
            list.filter { it.companyId == companyId && it.createdAtEpochMillis in startMillis..endMillis }
                .map { s -> SaleWithItems(s, saleItems.value.filter { it.saleId == s.id }, payments.value.filter { it.saleId == s.id }) }
        }
    override fun observeByCustomer(customerId: Long): Flow<List<SaleWithItems>> =
        sales.map { list ->
            list.filter { it.customerId == customerId }
                .map { s -> SaleWithItems(s, saleItems.value.filter { it.saleId == s.id }, payments.value.filter { it.saleId == s.id }) }
        }
    override suspend fun findWithItemsById(saleId: Long): SaleWithItems? {
        val s = sales.value.firstOrNull { it.id == saleId } ?: return null
        return SaleWithItems(s, saleItems.value.filter { it.saleId == saleId }, payments.value.filter { it.saleId == saleId })
    }
    override suspend fun findByIdempotencyKey(key: String): SaleEntity? =
        sales.value.firstOrNull { it.idempotencyKey == key }
    override suspend fun getSalesForShift(shiftId: Long): List<SaleEntity> =
        sales.value.filter { it.cashShiftId == shiftId }
    override suspend fun getAllSales(): List<SaleEntity> = sales.value
    override suspend fun getAllSaleItems(): List<SaleItemEntity> = saleItems.value
    override suspend fun getAllPayments(): List<PaymentEntity> = payments.value
    override suspend fun insertSale(sale: SaleEntity): Long {
        val id = if (sale.id == 0L) nextSaleId++ else sale.id
        sales.value = listOf(sale.copy(id = id)) + sales.value
        return id
    }
    override suspend fun insertAllSales(sales: List<SaleEntity>) { this.sales.value = sales }
    override suspend fun insertItems(items: List<SaleItemEntity>) {
        val added = items.map { it.copy(id = nextItemId++) }
        saleItems.value = saleItems.value + added
    }
    override suspend fun insertAllItems(items: List<SaleItemEntity>) { saleItems.value = items }
    override suspend fun insertPayments(payments: List<PaymentEntity>) {
        val added = payments.map { it.copy(id = nextPaymentId++) }
        this.payments.value = this.payments.value + added
    }
    override suspend fun insertAllPayments(payments: List<PaymentEntity>) { this.payments.value = payments }
    override suspend fun updateStatus(saleId: Long, status: SaleStatus, cancelledByUserId: Long?, reason: String?) {
        sales.value = sales.value.map {
            if (it.id == saleId) it.copy(status = status, cancelledByUserId = cancelledByUserId, cancellationReason = reason)
            else it
        }
    }
    override suspend fun markStockDeducted(saleId: Long, deducted: Boolean) {
        sales.value = sales.value.map {
            if (it.id == saleId) it.copy(stockDeducted = deducted) else it
        }
    }
    override suspend fun deleteAllPayments() { payments.value = emptyList() }
    override suspend fun deleteAllSaleItems() { saleItems.value = emptyList() }
    override suspend fun deleteAllSales() { sales.value = emptyList() }
}

class FakeCashShiftDao : CashShiftDao {
    private val shifts = MutableStateFlow<List<CashShiftEntity>>(emptyList())
    private val movements = MutableStateFlow<List<CashMovementEntity>>(emptyList())
    private var nextShiftId = 1L
    private var nextMovementId = 1L

    override fun observeOpenShift(companyId: Long, branchId: Long, posTerminalId: Long, status: CashShiftStatus): Flow<CashShiftEntity?> =
        shifts.map { it.firstOrNull { s -> s.companyId == companyId && s.branchId == branchId && s.posTerminalId == posTerminalId && s.status == status } }
    override suspend fun getOpenShift(companyId: Long, branchId: Long, posTerminalId: Long, status: CashShiftStatus): CashShiftEntity? =
        shifts.value.firstOrNull { s -> s.companyId == companyId && s.branchId == branchId && s.posTerminalId == posTerminalId && s.status == status }
    override fun observeByBranch(companyId: Long, branchId: Long): Flow<List<CashShiftEntity>> =
        shifts.map { it.filter { s -> s.companyId == companyId && s.branchId == branchId } }
    override fun observeByCompany(companyId: Long): Flow<List<CashShiftEntity>> =
        shifts.map { it.filter { s -> s.companyId == companyId } }
    override suspend fun getAll(): List<CashShiftEntity> = shifts.value
    override fun observeMovementsForShift(shiftId: Long): Flow<List<CashMovementEntity>> =
        movements.map { it.filter { m -> m.shiftId == shiftId } }
    override suspend fun getMovementsForShift(shiftId: Long): List<CashMovementEntity> =
        movements.value.filter { it.shiftId == shiftId }
    override suspend fun getAllMovements(): List<CashMovementEntity> = movements.value
    override suspend fun insertShift(shift: CashShiftEntity): Long {
        val id = if (shift.id == 0L) nextShiftId++ else shift.id
        shifts.value = listOf(shift.copy(id = id)) + shifts.value
        return id
    }
    override suspend fun insertAllShifts(shifts: List<CashShiftEntity>) { this.shifts.value = shifts }
    override suspend fun updateShift(shift: CashShiftEntity) {
        shifts.value = shifts.value.map { if (it.id == shift.id) shift else it }
    }
    override suspend fun insertMovement(movement: CashMovementEntity): Long {
        val id = nextMovementId++
        movements.value = listOf(movement.copy(id = id)) + movements.value
        return id
    }
    override suspend fun insertAllMovements(movements: List<CashMovementEntity>) { this.movements.value = movements }
    override suspend fun deleteAllMovements() { movements.value = emptyList() }
    override suspend fun deleteAllShifts() { shifts.value = emptyList() }
}

class FakeInventoryTransferDao : InventoryTransferDao {
    private val transfers = MutableStateFlow<List<InventoryTransferEntity>>(emptyList())
    private val items = MutableStateFlow<List<InventoryTransferItemEntity>>(emptyList())
    private var nextTransferId = 1L
    private var nextItemId = 1L

    override fun observeByCompany(companyId: Long): Flow<List<TransferWithItems>> =
        transfers.map { list ->
            list.filter { it.companyId == companyId }.map { t ->
                TransferWithItems(t, items.value.filter { it.transferId == t.id })
            }
        }
    override suspend fun findWithItemsById(transferId: Long): TransferWithItems? {
        val t = transfers.value.firstOrNull { it.id == transferId } ?: return null
        return TransferWithItems(t, items.value.filter { it.transferId == transferId })
    }
    override suspend fun getAllTransfers(): List<InventoryTransferEntity> = transfers.value
    override suspend fun getAllTransferItems(): List<InventoryTransferItemEntity> = items.value
    override suspend fun insertTransfer(transfer: InventoryTransferEntity): Long {
        val id = if (transfer.id == 0L) nextTransferId++ else transfer.id
        transfers.value = listOf(transfer.copy(id = id)) + transfers.value
        return id
    }
    override suspend fun insertAllTransfers(transfers: List<InventoryTransferEntity>) { this.transfers.value = transfers }
    override suspend fun insertItems(items: List<InventoryTransferItemEntity>) {
        val added = items.map { if (it.id == 0L) it.copy(id = nextItemId++) else it }
        this.items.value = this.items.value + added
    }
    override suspend fun insertAllItems(items: List<InventoryTransferItemEntity>) { this.items.value = items }
    override suspend fun updateTransfer(transfer: InventoryTransferEntity) {
        transfers.value = transfers.value.map { if (it.id == transfer.id) transfer else it }
    }
    override suspend fun updateItems(items: List<InventoryTransferItemEntity>) {
        val map = items.associateBy { it.id }
        this.items.value = this.items.value.map { map[it.id] ?: it }
    }
    override suspend fun deleteAllItems() { items.value = emptyList() }
    override suspend fun deleteAllTransfers() { transfers.value = emptyList() }
}

class FakeSyncOutboxDao : SyncOutboxDao {
    private val entries = MutableStateFlow<List<SyncOutboxEntity>>(emptyList())
    private val states = MutableStateFlow<Map<Long, SyncStateEntity>>(emptyMap())
    private var nextId = 1L

    override fun observeOutbox(companyId: Long): Flow<List<SyncOutboxEntity>> =
        entries.map { it.filter { e -> e.companyId == companyId } }
    override fun observePendingCount(companyId: Long, statuses: List<SyncStatus>): Flow<Int> =
        entries.map { list -> list.count { it.companyId == companyId && it.syncStatus in statuses } }
    override suspend fun getPendingBatch(companyId: Long, statuses: List<SyncStatus>, limit: Int): List<SyncOutboxEntity> =
        entries.value.filter { it.companyId == companyId && it.syncStatus in statuses }.take(limit)
    override fun observeSyncState(companyId: Long): Flow<SyncStateEntity?> =
        states.map { it[companyId] }
    override suspend fun getSyncState(companyId: Long): SyncStateEntity? = states.value[companyId]
    override suspend fun insertOutbox(entry: SyncOutboxEntity): Long {
        val id = if (entry.id == 0L) nextId++ else entry.id
        entries.value = entries.value + entry.copy(id = id)
        return id
    }
    override suspend fun updateOutbox(entry: SyncOutboxEntity) {
        entries.value = entries.value.map { if (it.id == entry.id) entry else it }
    }
    override suspend fun upsertSyncState(state: SyncStateEntity) {
        states.value = states.value + (state.companyId to state)
    }
    override suspend fun deleteByStatus(status: SyncStatus) {
        entries.value = entries.value.filterNot { it.syncStatus == status }
    }
}

class TestPosGraph {
    val tx = FakeTransactionRunner()
    val companyDao = FakeCompanyDao()
    val branchDao = FakeBranchDao()
    val posTerminalDao = FakePosTerminalDao()
    val userDao = FakeUserDao()
    val userBranchAccessDao = FakeUserBranchAccessDao()
    val auditDao = FakeAuditLogDao()
    val categoryDao = FakeCategoryDao()
    val productDao = FakeProductDao()
    val productBarcodeDao = FakeProductBarcodeDao()
    val branchInventoryDao = FakeBranchInventoryDao()
    val movementDao = FakeInventoryMovementDao()
    val customerDao = FakeCustomerDao()
    val supplierDao = FakeSupplierDao()
    val saleDao = FakeSaleDao()
    val cashShiftDao = FakeCashShiftDao()
    val transferDao = FakeInventoryTransferDao()
    val syncOutboxDao = FakeSyncOutboxDao()

    val sessionManager = SessionManager()
    val contextPrefs = InMemoryContextPreferencesStore()
    val networkChecker = FakeNetworkChecker(online = false)
    val syncSettings = FakeSyncSettingsProvider()
    val activeContextHolder = ActiveContextHolder(companyDao, branchDao, posTerminalDao, sessionManager, contextPrefs)
    val syncEngine = SyncEngine(
        syncOutboxDao = syncOutboxDao,
        transactionRunner = tx,
        branchDao = branchDao,
        posTerminalDao = posTerminalDao,
        categoryDao = categoryDao,
        productDao = productDao,
        branchInventoryDao = branchInventoryDao,
        activeContextHolder = activeContextHolder,
        networkChecker = networkChecker,
        settingsProvider = syncSettings
    )
    val initializer = BootstrapAdminInitializer(
        companyDao = companyDao,
        branchDao = branchDao,
        posTerminalDao = posTerminalDao,
        userDao = userDao,
        userBranchAccessDao = userBranchAccessDao,
        categoryDao = categoryDao,
        auditLogDao = auditDao
    )
    val authRepo = AuthAndUserRepository(
        transactionRunner = tx,
        userDao = userDao,
        userBranchAccessDao = userBranchAccessDao,
        auditLogDao = auditDao,
        passwordHasher = PasswordHasher(),
        sessionManager = sessionManager,
        activeContextHolder = activeContextHolder,
        bootstrapAdminInitializer = initializer
    )
    val productRepo = ProductAndInventoryRepository(
        transactionRunner = tx,
        categoryDao = categoryDao,
        productDao = productDao,
        productBarcodeDao = productBarcodeDao,
        branchInventoryDao = branchInventoryDao,
        branchDao = branchDao,
        movementDao = movementDao,
        auditLogDao = auditDao,
        sessionManager = sessionManager,
        activeContextHolder = activeContextHolder,
        syncEngine = syncEngine
    )
    val salesRepo = SalesRepository(
        transactionRunner = tx,
        saleDao = saleDao,
        productDao = productDao,
        branchInventoryDao = branchInventoryDao,
        movementDao = movementDao,
        cashShiftDao = cashShiftDao,
        auditLogDao = auditDao,
        sessionManager = sessionManager,
        activeContextHolder = activeContextHolder,
        syncEngine = syncEngine
    )
    val cashRepo = CashRegisterRepository(
        transactionRunner = tx,
        cashShiftDao = cashShiftDao,
        saleDao = saleDao,
        posTerminalDao = posTerminalDao,
        auditLogDao = auditDao,
        sessionManager = sessionManager,
        activeContextHolder = activeContextHolder,
        syncEngine = syncEngine
    )
    val transferRepo = TransferRepository(
        transactionRunner = tx,
        transferDao = transferDao,
        branchDao = branchDao,
        productDao = productDao,
        branchInventoryDao = branchInventoryDao,
        movementDao = movementDao,
        auditLogDao = auditDao,
        sessionManager = sessionManager,
        activeContextHolder = activeContextHolder,
        syncEngine = syncEngine
    )
}
