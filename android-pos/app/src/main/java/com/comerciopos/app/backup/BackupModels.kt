package com.comerciopos.app.backup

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
import com.comerciopos.app.database.entity.UserBranchAccessEntity
import com.comerciopos.app.database.entity.UserEntity
import com.comerciopos.app.domain.model.BackupScope
import kotlinx.serialization.Serializable

@Serializable
data class BackupMetadata(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val appName: String = "Punto de Venta DRK",
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val createdByUsername: String,
    val scope: BackupScope = BackupScope.FULL_COMPANY,
    val companyId: Long = 1L,
    val companyGlobalId: String = "",
    val branchId: Long? = null,
    val branchName: String? = null,
    val posTerminalId: Long? = null,
    val posTerminalName: String? = null,
    val sha256Checksum: String = "",
    val encrypted: Boolean = false
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 2
    }
}

@Serializable
data class StoreSettingsBackup(
    val businessName: String,
    val verticalName: String = "COMERCIO_GENERAL",
    val address: String,
    val phone: String,
    val currencyCode: String,
    val currencySymbol: String,
    val dateFormatPattern: String,
    val taxRatePercent: Double,
    val taxIncludedInPrice: Boolean,
    val paperWidthName: String,
    val ticketHeader: String,
    val ticketFooter: String,
    val customPaymentMethodLabel: String,
    val enableSounds: Boolean,
    val themeModeName: String,
    val lowStockAlertThresholdDefault: Double
)

@Serializable
data class BackupSnapshot(
    val metadata: BackupMetadata,
    val settings: StoreSettingsBackup? = null,
    val companies: List<CompanyEntity> = emptyList(),
    val branches: List<BranchEntity> = emptyList(),
    val posTerminals: List<PosTerminalEntity> = emptyList(),
    val users: List<UserEntity> = emptyList(),
    val userBranchAccess: List<UserBranchAccessEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val suppliers: List<SupplierEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val productBarcodes: List<ProductBarcodeEntity> = emptyList(),
    val branchInventories: List<BranchInventoryEntity> = emptyList(),
    val inventoryMovements: List<InventoryMovementEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val cashShifts: List<CashShiftEntity> = emptyList(),
    val cashMovements: List<CashMovementEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val transfers: List<InventoryTransferEntity> = emptyList(),
    val transferItems: List<InventoryTransferItemEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList()
)

data class BackupPreviewSummary(
    val metadata: BackupMetadata,
    val snapshot: BackupSnapshot,
    val branchCount: Int,
    val terminalCount: Int,
    val productCount: Int,
    val categoryCount: Int,
    val saleCount: Int,
    val transferCount: Int,
    val customerCount: Int,
    val supplierCount: Int,
    val userCount: Int,
    val cashShiftCount: Int
)

enum class RestoreMode {
    FULL,
    SELECTIVE_MERGE
}

data class SelectiveRestoreOptions(
    val restoreCatalog: Boolean = true,
    val restoreCustomersAndSuppliers: Boolean = true,
    val restoreSettings: Boolean = true
)
