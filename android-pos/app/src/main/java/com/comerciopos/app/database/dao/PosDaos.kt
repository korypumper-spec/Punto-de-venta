package com.comerciopos.app.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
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
import com.comerciopos.app.domain.model.TransferStatus
import kotlinx.coroutines.flow.Flow

data class SaleWithItems(
    @Embedded val sale: SaleEntity,
    @Relation(parentColumn = "id", entityColumn = "saleId")
    val items: List<SaleItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "saleId")
    val payments: List<PaymentEntity> = emptyList()
)

data class TransferWithItems(
    @Embedded val transfer: InventoryTransferEntity,
    @Relation(parentColumn = "id", entityColumn = "transferId")
    val items: List<InventoryTransferItemEntity>
)

@Dao
interface CompanyDao {
    @Query("SELECT * FROM companies WHERE isActive = 1 ORDER BY id ASC")
    fun observeActive(): Flow<List<CompanyEntity>>

    @Query("SELECT * FROM companies ORDER BY id ASC")
    suspend fun getAll(): List<CompanyEntity>

    @Query("SELECT * FROM companies WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): CompanyEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(company: CompanyEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(companies: List<CompanyEntity>)

    @Update
    suspend fun update(company: CompanyEntity)

    @Query("DELETE FROM companies")
    suspend fun deleteAll()
}

@Dao
interface BranchDao {
    @Query("SELECT * FROM branches WHERE companyId = :companyId ORDER BY id ASC")
    fun observeByCompany(companyId: Long): Flow<List<BranchEntity>>

    @Query("SELECT * FROM branches WHERE companyId = :companyId AND isActive = 1 ORDER BY id ASC")
    fun observeActiveByCompany(companyId: Long): Flow<List<BranchEntity>>

    @Query("SELECT * FROM branches ORDER BY id ASC")
    suspend fun getAll(): List<BranchEntity>

    @Query("SELECT * FROM branches WHERE companyId = :companyId ORDER BY id ASC")
    suspend fun getByCompany(companyId: Long): List<BranchEntity>

    @Query("SELECT * FROM branches WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BranchEntity?

    @Query("SELECT * FROM branches WHERE companyId = :companyId AND LOWER(code) = LOWER(:code) LIMIT 1")
    suspend fun findByCode(companyId: Long, code: String): BranchEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(branch: BranchEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(branches: List<BranchEntity>)

    @Update
    suspend fun update(branch: BranchEntity)

    @Query("DELETE FROM branches")
    suspend fun deleteAll()
}

@Dao
interface PosTerminalDao {
    @Query("SELECT * FROM pos_terminals WHERE companyId = :companyId ORDER BY branchId ASC, id ASC")
    fun observeByCompany(companyId: Long): Flow<List<PosTerminalEntity>>

    @Query("SELECT * FROM pos_terminals WHERE branchId = :branchId AND isActive = 1 ORDER BY id ASC")
    fun observeActiveByBranch(branchId: Long): Flow<List<PosTerminalEntity>>

    @Query("SELECT * FROM pos_terminals ORDER BY id ASC")
    suspend fun getAll(): List<PosTerminalEntity>

    @Query("SELECT * FROM pos_terminals WHERE branchId = :branchId ORDER BY id ASC")
    suspend fun getByBranch(branchId: Long): List<PosTerminalEntity>

    @Query("SELECT * FROM pos_terminals WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): PosTerminalEntity?

    @Query("SELECT * FROM pos_terminals WHERE branchId = :branchId AND LOWER(terminalCode) = LOWER(:code) LIMIT 1")
    suspend fun findByCode(branchId: Long, code: String): PosTerminalEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(terminal: PosTerminalEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(terminals: List<PosTerminalEntity>)

    @Update
    suspend fun update(terminal: PosTerminalEntity)

    @Query("DELETE FROM pos_terminals")
    suspend fun deleteAll()
}

@Dao
interface UserDao {
    @Query("SELECT * FROM users ORDER BY id ASC")
    fun observeAll(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE companyId = :companyId ORDER BY id ASC")
    fun observeByCompany(companyId: Long): Flow<List<UserEntity>>

    @Query("SELECT * FROM users ORDER BY id ASC")
    suspend fun getAll(): List<UserEntity>

    @Query("SELECT COUNT(*) FROM users")
    suspend fun countUsers(): Int

    @Query("SELECT * FROM users WHERE LOWER(username) = LOWER(:username) LIMIT 1")
    suspend fun findByUsername(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): UserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(users: List<UserEntity>)

    @Update
    suspend fun update(user: UserEntity)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM users")
    suspend fun deleteAll()
}

@Dao
interface UserBranchAccessDao {
    @Query("SELECT * FROM user_branch_access WHERE companyId = :companyId")
    fun observeByCompany(companyId: Long): Flow<List<UserBranchAccessEntity>>

    @Query("SELECT * FROM user_branch_access WHERE userId = :userId AND isActive = 1")
    suspend fun getForUser(userId: Long): List<UserBranchAccessEntity>

    @Query("SELECT * FROM user_branch_access ORDER BY id ASC")
    suspend fun getAll(): List<UserBranchAccessEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<UserBranchAccessEntity>)

    @Query("DELETE FROM user_branch_access WHERE userId = :userId")
    suspend fun deleteForUser(userId: Long)

    @Query("DELETE FROM user_branch_access")
    suspend fun deleteAll()
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs WHERE companyId = :companyId ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun observeRecent(companyId: Long = 1L, limit: Int = 200): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs WHERE userId = :userId ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun observeByUser(userId: Long, limit: Int = 100): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY createdAtEpochMillis DESC")
    suspend fun getAll(): List<AuditLogEntity>

    @Insert
    suspend fun insert(entry: AuditLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<AuditLogEntity>)

    @Query("DELETE FROM audit_logs")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE companyId = :companyId AND isActive = 1 ORDER BY name ASC")
    fun observeActive(companyId: Long = 1L): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE companyId = :companyId ORDER BY name ASC")
    fun observeAll(companyId: Long = 1L): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE companyId = :companyId AND LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(companyId: Long, name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE companyId = :companyId ORDER BY name ASC")
    fun observeAll(companyId: Long = 1L): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE companyId = :companyId AND isActive = 1 ORDER BY name ASC")
    fun observeActive(companyId: Long = 1L): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE companyId = :companyId AND isActive = 1 AND trackInventory = 1 AND stock <= minStock ORDER BY stock ASC")
    fun observeLowStock(companyId: Long = 1L): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE companyId = :companyId AND isActive = 1 AND trackInventory = 1 AND stock <= 0 ORDER BY name ASC")
    fun observeOutOfStock(companyId: Long = 1L): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY id ASC")
    suspend fun getAll(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE companyId = :companyId AND barcode = :barcode AND isActive = 1 LIMIT 1")
    suspend fun findByBarcode(companyId: Long, barcode: String): ProductEntity?

    @Query("SELECT * FROM products WHERE companyId = :companyId AND LOWER(internalCode) = LOWER(:code) LIMIT 1")
    suspend fun findByInternalCode(companyId: Long, code: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(product: ProductEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(products: List<ProductEntity>)

    @Update
    suspend fun update(product: ProductEntity)

    @Query("UPDATE products SET stock = :newStock, updatedAtEpochMillis = :updatedAt WHERE id = :productId")
    suspend fun updateStock(productId: Long, newStock: Double, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM products")
    suspend fun deleteAll()
}

@Dao
interface ProductBarcodeDao {
    @Query("SELECT * FROM product_barcodes WHERE productId = :productId ORDER BY isPrimary DESC, id ASC")
    fun observeForProduct(productId: Long): Flow<List<ProductBarcodeEntity>>

    @Query("SELECT * FROM product_barcodes WHERE companyId = :companyId ORDER BY id ASC")
    fun observeByCompany(companyId: Long): Flow<List<ProductBarcodeEntity>>

    @Query("SELECT * FROM product_barcodes ORDER BY id ASC")
    suspend fun getAll(): List<ProductBarcodeEntity>

    @Query("SELECT * FROM product_barcodes WHERE companyId = :companyId AND barcode = :barcode LIMIT 1")
    suspend fun findByBarcode(companyId: Long, barcode: String): ProductBarcodeEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: ProductBarcodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<ProductBarcodeEntity>)

    @Query("DELETE FROM product_barcodes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM product_barcodes")
    suspend fun deleteAll()
}

@Dao
interface BranchInventoryDao {
    @Query("SELECT * FROM branch_inventories WHERE companyId = :companyId")
    fun observeByCompany(companyId: Long): Flow<List<BranchInventoryEntity>>

    @Query("SELECT * FROM branch_inventories WHERE branchId = :branchId")
    fun observeByBranch(branchId: Long): Flow<List<BranchInventoryEntity>>

    @Query("SELECT * FROM branch_inventories ORDER BY id ASC")
    suspend fun getAll(): List<BranchInventoryEntity>

    @Query("SELECT * FROM branch_inventories WHERE branchId = :branchId AND productId = :productId LIMIT 1")
    suspend fun find(branchId: Long, productId: Long): BranchInventoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BranchInventoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<BranchInventoryEntity>)

    @Query("DELETE FROM branch_inventories")
    suspend fun deleteAll()
}

@Dao
interface InventoryMovementDao {
    @Query("SELECT * FROM inventory_movements WHERE companyId = :companyId AND branchId = :branchId ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun observeRecentForBranch(companyId: Long, branchId: Long, limit: Int = 300): Flow<List<InventoryMovementEntity>>

    @Query("SELECT * FROM inventory_movements WHERE companyId = :companyId ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun observeRecentByCompany(companyId: Long, limit: Int = 500): Flow<List<InventoryMovementEntity>>

    @Query("SELECT * FROM inventory_movements WHERE productId = :productId ORDER BY createdAtEpochMillis DESC")
    fun observeForProduct(productId: Long): Flow<List<InventoryMovementEntity>>

    @Query("SELECT * FROM inventory_movements ORDER BY createdAtEpochMillis DESC")
    suspend fun getAll(): List<InventoryMovementEntity>

    @Insert
    suspend fun insert(movement: InventoryMovementEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(movements: List<InventoryMovementEntity>)

    @Query("DELETE FROM inventory_movements")
    suspend fun deleteAll()
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE companyId = :companyId AND isActive = 1 ORDER BY name ASC")
    fun observeActive(companyId: Long = 1L): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY id ASC")
    suspend fun getAll(): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(customer: CustomerEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(customers: List<CustomerEntity>)

    @Update
    suspend fun update(customer: CustomerEntity)

    @Query("DELETE FROM customers")
    suspend fun deleteAll()
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers WHERE companyId = :companyId AND isActive = 1 ORDER BY businessName ASC")
    fun observeActive(companyId: Long = 1L): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers ORDER BY id ASC")
    suspend fun getAll(): List<SupplierEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(supplier: SupplierEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(suppliers: List<SupplierEntity>)

    @Update
    suspend fun update(supplier: SupplierEntity)

    @Query("DELETE FROM suppliers")
    suspend fun deleteAll()
}

@Dao
interface SaleDao {
    @Transaction
    @Query("SELECT * FROM sales WHERE companyId = :companyId AND branchId = :branchId ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun observeRecentForBranch(companyId: Long, branchId: Long, limit: Int = 200): Flow<List<SaleWithItems>>

    @Transaction
    @Query("SELECT * FROM sales WHERE companyId = :companyId ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    fun observeRecentForCompany(companyId: Long, limit: Int = 1000): Flow<List<SaleWithItems>>

    @Transaction
    @Query("SELECT * FROM sales WHERE companyId = :companyId AND createdAtEpochMillis BETWEEN :startMillis AND :endMillis ORDER BY createdAtEpochMillis DESC")
    fun observeByDateRange(companyId: Long, startMillis: Long, endMillis: Long): Flow<List<SaleWithItems>>

    @Transaction
    @Query("SELECT * FROM sales WHERE customerId = :customerId ORDER BY createdAtEpochMillis DESC")
    fun observeByCustomer(customerId: Long): Flow<List<SaleWithItems>>

    @Transaction
    @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
    suspend fun findWithItemsById(saleId: Long): SaleWithItems?

    @Query("SELECT * FROM sales WHERE idempotencyKey = :key LIMIT 1")
    suspend fun findByIdempotencyKey(key: String): SaleEntity?

    @Query("SELECT * FROM sales WHERE cashShiftId = :shiftId ORDER BY createdAtEpochMillis ASC")
    suspend fun getSalesForShift(shiftId: Long): List<SaleEntity>

    @Query("SELECT * FROM sales ORDER BY id ASC")
    suspend fun getAllSales(): List<SaleEntity>

    @Query("SELECT * FROM sale_items ORDER BY id ASC")
    suspend fun getAllSaleItems(): List<SaleItemEntity>

    @Query("SELECT * FROM payments ORDER BY id ASC")
    suspend fun getAllPayments(): List<PaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSale(sale: SaleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSales(sales: List<SaleEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<SaleItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllItems(items: List<SaleItemEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayments(payments: List<PaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllPayments(payments: List<PaymentEntity>)

    @Query("UPDATE sales SET status = :status, cancelledByUserId = :cancelledByUserId, cancellationReason = :reason WHERE id = :saleId")
    suspend fun updateStatus(saleId: Long, status: SaleStatus, cancelledByUserId: Long?, reason: String?)

    @Query("UPDATE sales SET stockDeducted = :deducted WHERE id = :saleId")
    suspend fun markStockDeducted(saleId: Long, deducted: Boolean)

    @Query("DELETE FROM payments")
    suspend fun deleteAllPayments()

    @Query("DELETE FROM sale_items")
    suspend fun deleteAllSaleItems()

    @Query("DELETE FROM sales")
    suspend fun deleteAllSales()
}

@Dao
interface CashShiftDao {
    @Query("SELECT * FROM cash_shifts WHERE companyId = :companyId AND branchId = :branchId AND posTerminalId = :posTerminalId AND status = :status ORDER BY openedAtEpochMillis DESC LIMIT 1")
    fun observeOpenShift(
        companyId: Long,
        branchId: Long,
        posTerminalId: Long,
        status: CashShiftStatus = CashShiftStatus.OPEN
    ): Flow<CashShiftEntity?>

    @Query("SELECT * FROM cash_shifts WHERE companyId = :companyId AND branchId = :branchId AND posTerminalId = :posTerminalId AND status = :status ORDER BY openedAtEpochMillis DESC LIMIT 1")
    suspend fun getOpenShift(
        companyId: Long,
        branchId: Long,
        posTerminalId: Long,
        status: CashShiftStatus = CashShiftStatus.OPEN
    ): CashShiftEntity?

    @Query("SELECT * FROM cash_shifts WHERE companyId = :companyId AND branchId = :branchId ORDER BY openedAtEpochMillis DESC")
    fun observeByBranch(companyId: Long, branchId: Long): Flow<List<CashShiftEntity>>

    @Query("SELECT * FROM cash_shifts WHERE companyId = :companyId ORDER BY openedAtEpochMillis DESC")
    fun observeByCompany(companyId: Long): Flow<List<CashShiftEntity>>

    @Query("SELECT * FROM cash_shifts ORDER BY id ASC")
    suspend fun getAll(): List<CashShiftEntity>

    @Query("SELECT * FROM cash_movements WHERE shiftId = :shiftId ORDER BY createdAtEpochMillis DESC")
    fun observeMovementsForShift(shiftId: Long): Flow<List<CashMovementEntity>>

    @Query("SELECT * FROM cash_movements WHERE shiftId = :shiftId ORDER BY createdAtEpochMillis ASC")
    suspend fun getMovementsForShift(shiftId: Long): List<CashMovementEntity>

    @Query("SELECT * FROM cash_movements ORDER BY id ASC")
    suspend fun getAllMovements(): List<CashMovementEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShift(shift: CashShiftEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllShifts(shifts: List<CashShiftEntity>)

    @Update
    suspend fun updateShift(shift: CashShiftEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovement(movement: CashMovementEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllMovements(movements: List<CashMovementEntity>)

    @Query("DELETE FROM cash_movements")
    suspend fun deleteAllMovements()

    @Query("DELETE FROM cash_shifts")
    suspend fun deleteAllShifts()
}

@Dao
interface InventoryTransferDao {
    @Transaction
    @Query("SELECT * FROM inventory_transfers WHERE companyId = :companyId ORDER BY createdAtEpochMillis DESC")
    fun observeByCompany(companyId: Long): Flow<List<TransferWithItems>>

    @Transaction
    @Query("SELECT * FROM inventory_transfers WHERE id = :transferId LIMIT 1")
    suspend fun findWithItemsById(transferId: Long): TransferWithItems?

    @Query("SELECT * FROM inventory_transfers ORDER BY id ASC")
    suspend fun getAllTransfers(): List<InventoryTransferEntity>

    @Query("SELECT * FROM inventory_transfer_items ORDER BY id ASC")
    suspend fun getAllTransferItems(): List<InventoryTransferItemEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransfer(transfer: InventoryTransferEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTransfers(transfers: List<InventoryTransferEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<InventoryTransferItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllItems(items: List<InventoryTransferItemEntity>)

    @Update
    suspend fun updateTransfer(transfer: InventoryTransferEntity)

    @Update
    suspend fun updateItems(items: List<InventoryTransferItemEntity>)

    @Query("DELETE FROM inventory_transfer_items")
    suspend fun deleteAllItems()

    @Query("DELETE FROM inventory_transfers")
    suspend fun deleteAllTransfers()
}

@Dao
interface SyncOutboxDao {
    @Query("SELECT * FROM sync_outbox WHERE companyId = :companyId ORDER BY createdAtEpochMillis ASC")
    fun observeOutbox(companyId: Long): Flow<List<SyncOutboxEntity>>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE companyId = :companyId AND syncStatus IN (:statuses)")
    fun observePendingCount(
        companyId: Long,
        statuses: List<SyncStatus> = listOf(SyncStatus.PENDING, SyncStatus.FAILED, SyncStatus.CONFLICT)
    ): Flow<Int>

    @Query("SELECT * FROM sync_outbox WHERE companyId = :companyId AND syncStatus IN (:statuses) ORDER BY createdAtEpochMillis ASC LIMIT :limit")
    suspend fun getPendingBatch(
        companyId: Long,
        statuses: List<SyncStatus> = listOf(SyncStatus.PENDING, SyncStatus.FAILED),
        limit: Int = 50
    ): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_state WHERE companyId = :companyId LIMIT 1")
    fun observeSyncState(companyId: Long): Flow<SyncStateEntity?>

    @Query("SELECT * FROM sync_state WHERE companyId = :companyId LIMIT 1")
    suspend fun getSyncState(companyId: Long): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOutbox(entry: SyncOutboxEntity): Long

    @Update
    suspend fun updateOutbox(entry: SyncOutboxEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM sync_outbox WHERE syncStatus = :status")
    suspend fun deleteByStatus(status: SyncStatus = SyncStatus.SYNCED)
}
