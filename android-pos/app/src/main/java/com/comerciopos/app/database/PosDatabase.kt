package com.comerciopos.app.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.comerciopos.app.database.converters.PosTypeConverters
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
import com.comerciopos.app.database.dao.SupplierDao
import com.comerciopos.app.database.dao.SyncOutboxDao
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

@Database(
    entities = [
        CompanyEntity::class,
        BranchEntity::class,
        PosTerminalEntity::class,
        UserEntity::class,
        UserBranchAccessEntity::class,
        AuditLogEntity::class,
        CategoryEntity::class,
        ProductEntity::class,
        ProductBarcodeEntity::class,
        BranchInventoryEntity::class,
        InventoryMovementEntity::class,
        CustomerEntity::class,
        SupplierEntity::class,
        CashShiftEntity::class,
        CashMovementEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        PaymentEntity::class,
        InventoryTransferEntity::class,
        InventoryTransferItemEntity::class,
        SyncOutboxEntity::class,
        SyncStateEntity::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(PosTypeConverters::class)
abstract class PosDatabase : RoomDatabase() {
    abstract fun companyDao(): CompanyDao
    abstract fun branchDao(): BranchDao
    abstract fun posTerminalDao(): PosTerminalDao
    abstract fun userDao(): UserDao
    abstract fun userBranchAccessDao(): UserBranchAccessDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun categoryDao(): CategoryDao
    abstract fun productDao(): ProductDao
    abstract fun productBarcodeDao(): ProductBarcodeDao
    abstract fun branchInventoryDao(): BranchInventoryDao
    abstract fun inventoryMovementDao(): InventoryMovementDao
    abstract fun customerDao(): CustomerDao
    abstract fun supplierDao(): SupplierDao
    abstract fun saleDao(): SaleDao
    abstract fun cashShiftDao(): CashShiftDao
    abstract fun inventoryTransferDao(): InventoryTransferDao
    abstract fun syncOutboxDao(): SyncOutboxDao

    companion object {
        const val DATABASE_NAME = "comercio_pos.db"
    }
}
