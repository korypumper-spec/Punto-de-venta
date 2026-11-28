package com.comerciopos.app.core.di

import android.content.Context
import androidx.room.Room
import com.comerciopos.app.database.PosDatabase
import com.comerciopos.app.database.RoomTransactionRunner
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
import com.comerciopos.app.database.dao.SupplierDao
import com.comerciopos.app.database.dao.SyncOutboxDao
import com.comerciopos.app.database.dao.UserBranchAccessDao
import com.comerciopos.app.database.dao.UserDao
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun providePosDatabase(@ApplicationContext context: Context): PosDatabase {
        return Room.databaseBuilder(
            context,
            PosDatabase::class.java,
            PosDatabase.DATABASE_NAME
        )
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides fun provideCompanyDao(db: PosDatabase): CompanyDao = db.companyDao()
    @Provides fun provideBranchDao(db: PosDatabase): BranchDao = db.branchDao()
    @Provides fun providePosTerminalDao(db: PosDatabase): PosTerminalDao = db.posTerminalDao()
    @Provides fun provideUserDao(db: PosDatabase): UserDao = db.userDao()
    @Provides fun provideUserBranchAccessDao(db: PosDatabase): UserBranchAccessDao = db.userBranchAccessDao()
    @Provides fun provideAuditLogDao(db: PosDatabase): AuditLogDao = db.auditLogDao()
    @Provides fun provideCategoryDao(db: PosDatabase): CategoryDao = db.categoryDao()
    @Provides fun provideProductDao(db: PosDatabase): ProductDao = db.productDao()
    @Provides fun provideProductBarcodeDao(db: PosDatabase): ProductBarcodeDao = db.productBarcodeDao()
    @Provides fun provideBranchInventoryDao(db: PosDatabase): BranchInventoryDao = db.branchInventoryDao()
    @Provides fun provideInventoryMovementDao(db: PosDatabase): InventoryMovementDao = db.inventoryMovementDao()
    @Provides fun provideCustomerDao(db: PosDatabase): CustomerDao = db.customerDao()
    @Provides fun provideSupplierDao(db: PosDatabase): SupplierDao = db.supplierDao()
    @Provides fun provideSaleDao(db: PosDatabase): SaleDao = db.saleDao()
    @Provides fun provideCashShiftDao(db: PosDatabase): CashShiftDao = db.cashShiftDao()
    @Provides fun provideInventoryTransferDao(db: PosDatabase): InventoryTransferDao = db.inventoryTransferDao()
    @Provides fun provideSyncOutboxDao(db: PosDatabase): SyncOutboxDao = db.syncOutboxDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TransactionModule {
    @Binds
    @Singleton
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner

    @Binds
    @Singleton
    abstract fun bindContextPreferencesStore(impl: com.comerciopos.app.data.settings.SettingsDataStore): com.comerciopos.app.authentication.ContextPreferencesStore

    @Binds
    @Singleton
    abstract fun bindSyncSettingsProvider(impl: com.comerciopos.app.data.settings.SettingsDataStore): com.comerciopos.app.sync.SyncSettingsProvider

    @Binds
    @Singleton
    abstract fun bindNetworkChecker(impl: com.comerciopos.app.sync.AndroidNetworkChecker): com.comerciopos.app.sync.NetworkChecker
}
