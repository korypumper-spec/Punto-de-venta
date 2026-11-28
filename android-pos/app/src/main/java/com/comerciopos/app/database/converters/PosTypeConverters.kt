package com.comerciopos.app.database.converters

import androidx.room.TypeConverter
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

class PosTypeConverters {

    @TypeConverter
    fun fromUserRole(value: UserRole): String = value.name

    @TypeConverter
    fun toUserRole(value: String): UserRole =
        UserRole.entries.firstOrNull { it.name == value } ?: UserRole.CUSTOM

    @TypeConverter
    fun fromPermissionSet(value: Set<PosPermission>): String =
        value.joinToString(",") { it.name }

    @TypeConverter
    fun toPermissionSet(value: String): Set<PosPermission> {
        if (value.isBlank()) return emptySet()
        return value.split(",")
            .mapNotNull { token -> PosPermission.entries.firstOrNull { it.name == token.trim() } }
            .toSet()
    }

    @TypeConverter
    fun fromPaymentMethod(value: PaymentMethod): String = value.name

    @TypeConverter
    fun toPaymentMethod(value: String): PaymentMethod =
        PaymentMethod.entries.firstOrNull { it.name == value } ?: PaymentMethod.CASH

    @TypeConverter
    fun fromSaleStatus(value: SaleStatus): String = value.name

    @TypeConverter
    fun toSaleStatus(value: String): SaleStatus =
        SaleStatus.entries.firstOrNull { it.name == value } ?: SaleStatus.COMPLETED

    @TypeConverter
    fun fromInventoryMovementType(value: InventoryMovementType): String = value.name

    @TypeConverter
    fun toInventoryMovementType(value: String): InventoryMovementType =
        InventoryMovementType.entries.firstOrNull { it.name == value } ?: InventoryMovementType.ADJUSTMENT

    @TypeConverter
    fun fromCashMovementType(value: CashMovementType): String = value.name

    @TypeConverter
    fun toCashMovementType(value: String): CashMovementType =
        CashMovementType.entries.firstOrNull { it.name == value } ?: CashMovementType.INFLOW

    @TypeConverter
    fun fromCashShiftStatus(value: CashShiftStatus): String = value.name

    @TypeConverter
    fun toCashShiftStatus(value: String): CashShiftStatus =
        CashShiftStatus.entries.firstOrNull { it.name == value } ?: CashShiftStatus.OPEN

    @TypeConverter
    fun fromBusinessVertical(value: BusinessVertical): String = value.name

    @TypeConverter
    fun toBusinessVertical(value: String): BusinessVertical =
        BusinessVertical.entries.firstOrNull { it.name == value } ?: BusinessVertical.COMERCIO_GENERAL

    @TypeConverter
    fun fromSaleMode(value: SaleMode): String = value.name

    @TypeConverter
    fun toSaleMode(value: String): SaleMode =
        SaleMode.entries.firstOrNull { it.name == value } ?: SaleMode.UNIT

    @TypeConverter
    fun fromTransferStatus(value: TransferStatus): String = value.name

    @TypeConverter
    fun toTransferStatus(value: String): TransferStatus =
        TransferStatus.entries.firstOrNull { it.name == value } ?: TransferStatus.DRAFT

    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        SyncStatus.entries.firstOrNull { it.name == value } ?: SyncStatus.PENDING
}
