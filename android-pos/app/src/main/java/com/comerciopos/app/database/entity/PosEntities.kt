package com.comerciopos.app.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.CashMovementType
import com.comerciopos.app.domain.model.CashShiftStatus
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.SaleMode
import com.comerciopos.app.domain.model.SaleStatus
import com.comerciopos.app.domain.model.SyncStatus
import com.comerciopos.app.domain.model.TransferStatus
import com.comerciopos.app.domain.model.UserRole
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
@Entity(
    tableName = "companies",
    indices = [Index(value = ["globalId"], unique = true)]
)
data class CompanyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val name: String,
    val taxId: String = "",
    val vertical: BusinessVertical = BusinessVertical.COMERCIO_GENERAL,
    val isActive: Boolean = true,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "branches",
    foreignKeys = [
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["id"],
            childColumns = ["companyId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "code"], unique = true),
        Index(value = ["companyId"])
    ]
)
data class BranchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long,
    val code: String,
    val commercialName: String,
    val address: String = "",
    val phone: String = "",
    val managerName: String = "",
    val schedule: String = "09:00 - 20:00",
    val ticketHeader: String = "",
    val ticketFooter: String = "",
    val fiscalData: String = "",
    val isActive: Boolean = true,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "pos_terminals",
    foreignKeys = [
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["id"],
            childColumns = ["companyId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["branchId", "terminalCode"], unique = true),
        Index(value = ["companyId"])
    ]
)
data class PosTerminalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long,
    val branchId: Long,
    val terminalCode: String,
    val name: String,
    val printerMacAddress: String? = null,
    val printerName: String? = null,
    val defaultInitialFundCents: Long = 50_000L,
    val isActive: Boolean = true,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "users",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "username"], unique = true)
    ]
)
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val username: String,
    val fullName: String,
    val passwordSalt: String,
    val passwordHash: String,
    val role: UserRole,
    val permissions: Set<PosPermission>,
    val allBranchesAccess: Boolean = false,
    val isActive: Boolean = true,
    val mustChangePassword: Boolean = false,
    val failedAttempts: Int = 0,
    val lockedUntilEpochMillis: Long? = null,
    val lastLoginAtEpochMillis: Long? = null,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "user_branch_access",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["userId"]),
        Index(value = ["branchId"]),
        Index(value = ["companyId"])
    ]
)
data class UserBranchAccessEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long,
    val userId: Long,
    val branchId: Long,
    val posTerminalId: Long? = null,
    val permissionsOverride: Set<PosPermission>? = null,
    val isActive: Boolean = true
)

@Serializable
@Entity(
    tableName = "audit_logs",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId"]),
        Index(value = ["branchId"]),
        Index(value = ["userId"]),
        Index(value = ["createdAtEpochMillis"])
    ]
)
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long? = null,
    val posTerminalId: Long? = null,
    val userId: Long?,
    val username: String,
    val action: String,
    val module: String,
    val details: String,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "name"], unique = true)
    ]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val name: String,
    val description: String = "",
    val isActive: Boolean = true,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "internalCode"], unique = true),
        Index(value = ["barcode"]),
        Index(value = ["categoryId"]),
        Index(value = ["supplierId"]),
        Index(value = ["name"])
    ]
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val name: String,
    val description: String = "",
    val internalCode: String,
    val barcode: String? = null,
    val categoryId: Long? = null,
    val supplierId: Long? = null,
    val purchasePriceCents: Long,
    val salePriceCents: Long,
    val stock: Double = 0.0,
    val minStock: Double = 0.0,
    val unitOfMeasure: String = "PZA",
    val saleMode: SaleMode = SaleMode.UNIT,
    val allowVariablePrice: Boolean = false,
    val sizeLabel: String = "",
    val colorLabel: String = "",
    val variantsSummary: String = "",
    val extraFieldValue: String = "",
    val photoUri: String? = null,
    val trackInventory: Boolean = true,
    val isActive: Boolean = true,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "product_barcodes",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "barcode"], unique = true),
        Index(value = ["productId"])
    ]
)
data class ProductBarcodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val productId: Long,
    val barcode: String,
    val label: String = "Alternativo",
    val isPrimary: Boolean = false
)

@Serializable
@Entity(
    tableName = "branch_inventories",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["branchId", "productId"], unique = true),
        Index(value = ["companyId"]),
        Index(value = ["productId"])
    ]
)
data class BranchInventoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long,
    val productId: Long,
    val stock: Double = 0.0,
    val minStock: Double = 0.0,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "inventory_movements",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "branchId"]),
        Index(value = ["productId"]),
        Index(value = ["createdAtEpochMillis"])
    ]
)
data class InventoryMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long = 1L,
    val posTerminalId: Long? = null,
    val productId: Long,
    val productName: String,
    val type: InventoryMovementType,
    val quantityDelta: Double,
    val previousStock: Double,
    val newStock: Double,
    val unitCostCents: Long,
    val reason: String,
    val referenceSaleId: Long? = null,
    val referenceTransferId: Long? = null,
    val userId: Long,
    val username: String,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "name"])
    ]
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long? = null,
    val name: String,
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val notes: String = "",
    val isActive: Boolean = true,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "suppliers",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "businessName"])
    ]
)
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val businessName: String,
    val contactName: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val suppliedProductsSummary: String = "",
    val isActive: Boolean = true,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "cash_shifts",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["companyId", "branchId", "posTerminalId"]),
        Index(value = ["status"]),
        Index(value = ["openedAtEpochMillis"])
    ]
)
data class CashShiftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long = 1L,
    val posTerminalId: Long = 1L,
    val openingUserId: Long,
    val openingUsername: String,
    val closingUserId: Long? = null,
    val closingUsername: String? = null,
    val initialFundCents: Long,
    val expectedCashCents: Long = 0L,
    val countedCashCents: Long? = null,
    val differenceCents: Long? = null,
    val totalCashSalesCents: Long = 0L,
    val totalCardSalesCents: Long = 0L,
    val totalTransferSalesCents: Long = 0L,
    val totalOtherSalesCents: Long = 0L,
    val totalInflowsCents: Long = 0L,
    val totalWithdrawalsCents: Long = 0L,
    val totalReturnsCents: Long = 0L,
    val totalCancelledCents: Long = 0L,
    val notes: String = "",
    val status: CashShiftStatus = CashShiftStatus.OPEN,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val openedAtEpochMillis: Long = System.currentTimeMillis(),
    val closedAtEpochMillis: Long? = null
)

@Serializable
@Entity(
    tableName = "cash_movements",
    foreignKeys = [
        ForeignKey(
            entity = CashShiftEntity::class,
            parentColumns = ["id"],
            childColumns = ["shiftId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["shiftId"]),
        Index(value = ["companyId", "branchId"])
    ]
)
data class CashMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long = 1L,
    val posTerminalId: Long = 1L,
    val targetPosTerminalId: Long? = null,
    val shiftId: Long,
    val type: CashMovementType,
    val amountCents: Long,
    val reason: String,
    val userId: Long,
    val username: String,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "sales",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["ticketNumber"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["companyId", "branchId", "posTerminalId"]),
        Index(value = ["createdAtEpochMillis"]),
        Index(value = ["cashShiftId"]),
        Index(value = ["customerId"]),
        Index(value = ["cashierUserId"])
    ]
)
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long = 1L,
    val branchName: String = "Sucursal Matriz",
    val posTerminalId: Long = 1L,
    val posTerminalName: String = "Caja 1",
    val ticketNumber: String,
    val idempotencyKey: String,
    val cashierUserId: Long,
    val cashierName: String,
    val customerId: Long? = null,
    val customerName: String? = null,
    val cashShiftId: Long? = null,
    val subtotalCents: Long,
    val discountCents: Long,
    val taxCents: Long,
    val totalCents: Long,
    val paymentMethod: PaymentMethod,
    val cashAmountCents: Long = 0L,
    val cardAmountCents: Long = 0L,
    val transferAmountCents: Long = 0L,
    val otherAmountCents: Long = 0L,
    val amountReceivedCents: Long,
    val changeCents: Long,
    val status: SaleStatus = SaleStatus.COMPLETED,
    val stockDeducted: Boolean = false,
    val cancelledByUserId: Long? = null,
    val cancellationReason: String? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val version: Long = 1L,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "sale_items",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["saleId"]),
        Index(value = ["productId"])
    ]
)
data class SaleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long = 1L,
    val saleId: Long,
    val productId: Long,
    val productName: String,
    val internalCode: String,
    val quantity: Double,
    val unitPriceCents: Long,
    val costPriceCents: Long,
    val discountCents: Long,
    val lineTotalCents: Long,
    val trackInventory: Boolean
)

@Serializable
@Entity(
    tableName = "payments",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["saleId"]),
        Index(value = ["companyId", "branchId", "posTerminalId"])
    ]
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long = 1L,
    val posTerminalId: Long = 1L,
    val saleId: Long,
    val method: PaymentMethod,
    val amountCents: Long,
    val reference: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "inventory_transfers",
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["folio"], unique = true),
        Index(value = ["companyId", "sourceBranchId"]),
        Index(value = ["companyId", "targetBranchId"])
    ]
)
data class InventoryTransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val folio: String,
    val sourceBranchId: Long,
    val sourceBranchName: String,
    val targetBranchId: Long,
    val targetBranchName: String,
    val responsibleUserId: Long,
    val responsibleUsername: String,
    val authorizedByUserId: Long? = null,
    val authorizedByUsername: String? = null,
    val receivedByUserId: Long? = null,
    val receivedByUsername: String? = null,
    val status: TransferStatus = TransferStatus.DRAFT,
    val notes: String = "",
    val discrepancyNotes: String = "",
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val version: Long = 1L,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val dispatchedAtEpochMillis: Long? = null,
    val receivedAtEpochMillis: Long? = null
)

@Serializable
@Entity(
    tableName = "inventory_transfer_items",
    foreignKeys = [
        ForeignKey(
            entity = InventoryTransferEntity::class,
            parentColumns = ["id"],
            childColumns = ["transferId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["globalId"], unique = true),
        Index(value = ["transferId"]),
        Index(value = ["productId"])
    ]
)
data class InventoryTransferItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val transferId: Long,
    val productId: Long,
    val productGlobalId: String = "",
    val productName: String,
    val internalCode: String,
    val requestedQty: Double,
    val dispatchedQty: Double = 0.0,
    val receivedQty: Double = 0.0
)

@Serializable
@Entity(
    tableName = "sync_outbox",
    indices = [
        Index(value = ["entityType", "entityGlobalId"]),
        Index(value = ["syncStatus"]),
        Index(value = ["companyId"])
    ]
)
data class SyncOutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val globalId: String = UUID.randomUUID().toString(),
    val companyId: Long = 1L,
    val branchId: Long? = null,
    val posTerminalId: Long? = null,
    val entityType: String,
    val entityGlobalId: String,
    val operation: String,
    val payloadJson: String,
    val version: Long = 1L,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val companyId: Long = 1L,
    val lastServerVersion: Long = 0L,
    val lastSuccessEpochMillis: Long? = null,
    val lastErrorMessage: String? = null
)
