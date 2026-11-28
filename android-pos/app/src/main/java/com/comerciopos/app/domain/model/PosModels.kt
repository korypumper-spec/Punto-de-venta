package com.comerciopos.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class PaymentMethod(val label: String) {
    CASH("Efectivo"),
    CARD("Tarjeta"),
    TRANSFER("Transferencia"),
    MIXED("Pago mixto"),
    OTHER("Otro")
}

@Serializable
enum class SaleStatus(val label: String) {
    COMPLETED("Completada"),
    CANCELLED("Cancelada"),
    RETURNED("Devuelta")
}

@Serializable
enum class InventoryMovementType(val label: String, val deltaSign: Int) {
    ENTRY("Entrada de mercancía", 1),
    EXIT("Salida", -1),
    ADJUSTMENT("Ajuste manual", 0),
    RETURN("Devolución", 1),
    SHRINKAGE("Merma", -1),
    SALE("Venta", -1),
    SALE_CANCELLATION("Cancelación de venta", 1),
    TRANSFER_OUT("Traspaso enviado", -1),
    TRANSFER_IN("Traspaso recibido", 1),
    TRANSFER_CANCEL_RETURN("Reverso de traspaso", 1)
}

@Serializable
enum class CashMovementType(val label: String) {
    INFLOW("Ingreso"),
    WITHDRAWAL("Retiro"),
    RETURN("Devolución"),
    TERMINAL_TRANSFER_OUT("Envío a otra caja"),
    TERMINAL_TRANSFER_IN("Recepción de otra caja")
}

@Serializable
enum class CashShiftStatus(val label: String) {
    OPEN("Abierta"),
    CLOSED("Cerrada")
}

@Serializable
enum class TransferStatus(val label: String) {
    DRAFT("Borrador"),
    PENDING_AUTH("Pendiente de autorización"),
    AUTHORIZED("Autorizado"),
    IN_TRANSIT("En tránsito"),
    RECEIVED("Recibido"),
    CANCELLED("Cancelado")
}

@Serializable
enum class SyncStatus(val label: String) {
    PENDING("Pendiente"),
    SYNCING("Sincronizando"),
    SYNCED("Sincronizado"),
    CONFLICT("Conflicto"),
    FAILED("Error")
}

@Serializable
enum class PaperWidth(val mm: Int, val columns: Int, val label: String) {
    MM_58(58, 32, "58 mm (32 col)"),
    MM_80(80, 48, "80 mm (48 col)")
}

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Oscuro")
}

@Serializable
enum class BackupScope(val label: String) {
    FULL_COMPANY("Empresa completa"),
    SINGLE_BRANCH("Sucursal individual"),
    SINGLE_POS("Punto de venta individual")
}

@Serializable
data class UserBranchAssignment(
    val branchId: Long,
    val posTerminalId: Long? = null,
    val permissionsOverride: Set<PosPermission>? = null
)

@Serializable
data class UserAccount(
    val id: Long,
    val globalId: String,
    val companyId: Long,
    val username: String,
    val fullName: String,
    val role: UserRole,
    val permissions: Set<PosPermission>,
    val allBranchesAccess: Boolean = false,
    val branchAssignments: List<UserBranchAssignment> = emptyList(),
    val isActive: Boolean,
    val mustChangePassword: Boolean,
    val failedAttempts: Int,
    val lockedUntilEpochMillis: Long?,
    val lastLoginAtEpochMillis: Long?,
    val createdAtEpochMillis: Long
) {
    fun hasPermission(permission: PosPermission, branchId: Long? = null): Boolean {
        if (role == UserRole.MASTER_ADMIN) return true
        if (branchId != null && !allBranchesAccess) {
            val match = branchAssignments.firstOrNull { it.branchId == branchId }
            if (match?.permissionsOverride != null) {
                return match.permissionsOverride.contains(permission)
            }
        }
        return permissions.contains(permission)
    }

    fun canAccessBranch(branchId: Long): Boolean {
        if (role == UserRole.MASTER_ADMIN || allBranchesAccess) return true
        return branchAssignments.any { it.branchId == branchId }
    }

    fun canAccessTerminal(branchId: Long, terminalId: Long): Boolean {
        if (role == UserRole.MASTER_ADMIN || allBranchesAccess) return true
        return branchAssignments.any {
            it.branchId == branchId && (it.posTerminalId == null || it.posTerminalId == terminalId)
        }
    }

    fun isLocked(nowEpochMillis: Long = System.currentTimeMillis()): Boolean =
        lockedUntilEpochMillis != null && lockedUntilEpochMillis > nowEpochMillis
}

data class ActivePosContext(
    val companyId: Long = 1L,
    val companyGlobalId: String = "",
    val companyName: String = "Mi Comercio",
    val branchId: Long = 1L,
    val branchGlobalId: String = "",
    val branchName: String = "Sucursal Matriz",
    val posTerminalId: Long = 1L,
    val posTerminalGlobalId: String = "",
    val posTerminalName: String = "Caja 1",
    val vertical: BusinessVertical = BusinessVertical.COMERCIO_GENERAL
)

data class CartItem(
    val productId: Long,
    val name: String,
    val sku: String,
    val barcode: String?,
    val unitPriceCents: Long,
    val costPriceCents: Long,
    val quantity: Double,
    val discountCents: Long = 0L,
    val trackInventory: Boolean = true,
    val availableStock: Double = 0.0,
    val unitOfMeasure: String = "PZA",
    val saleMode: SaleMode = SaleMode.UNIT,
    val variantLabel: String? = null
) {
    val grossCents: Long get() = Math.round(unitPriceCents * quantity)
    val lineTotalCents: Long get() = (grossCents - discountCents).coerceAtLeast(0L)
}

data class StoreSettings(
    val businessName: String = "Mi Comercio",
    val vertical: BusinessVertical = BusinessVertical.COMERCIO_GENERAL,
    val verticalConfigured: Boolean = false,
    val activeCompanyId: Long = 1L,
    val activeBranchId: Long = 1L,
    val activePosTerminalId: Long = 1L,
    val syncServerUrl: String = "",
    val autoSyncEnabled: Boolean = true,
    val logoUri: String? = null,
    val address: String = "Dirección del establecimiento",
    val phone: String = "",
    val currencyCode: String = "MXN",
    val currencySymbol: String = "$",
    val dateFormatPattern: String = "dd/MM/yyyy HH:mm",
    val taxRatePercent: Double = 16.0,
    val taxIncludedInPrice: Boolean = true,
    val paperWidth: PaperWidth = PaperWidth.MM_58,
    val printerMacAddress: String? = null,
    val printerName: String? = null,
    val printerDensity: Int = 2,
    val printerFontScale: Int = 1,
    val ticketHeader: String = "¡Gracias por su preferencia!",
    val ticketFooter: String = "Conserve su ticket para aclaraciones.",
    val customPaymentMethodLabel: String = "Vales / Crédito",
    val enableSounds: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val uiFontScale: Float = 1.0f,
    val lowStockAlertThresholdDefault: Double = 5.0,
    val autoBackupReminderDays: Int = 7,
    val encryptBackupsByDefault: Boolean = false,
    val customVerticalExtraFieldLabel: String = "Campo adicional"
)
