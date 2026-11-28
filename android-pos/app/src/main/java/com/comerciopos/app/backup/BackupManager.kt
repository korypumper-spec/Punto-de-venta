package com.comerciopos.app.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.core.security.BackupCrypto
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.PosDatabase
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.domain.model.BackupScope
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.PaperWidth
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: PosDatabase,
    private val settingsDataStore: SettingsDataStore,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun createSnapshot(
        scope: BackupScope = BackupScope.FULL_COMPANY,
        branchId: Long? = null,
        posTerminalId: Long? = null,
        encryptedFlag: Boolean = false
    ): BackupSnapshot = withContext(Dispatchers.IO) {
        val actor = sessionManager.requireUser()
        val settings = settingsDataStore.getCurrent()
        val ctx = activeContextHolder.current
        val targetBranchId = branchId ?: ctx.branchId
        val targetTerminalId = posTerminalId ?: ctx.posTerminalId

        val companies = db.companyDao().getAll().filter { it.id == ctx.companyId }
        val allBranches = db.branchDao().getAll().filter { it.companyId == ctx.companyId }
        val filteredBranches = when (scope) {
            BackupScope.FULL_COMPANY -> allBranches
            BackupScope.SINGLE_BRANCH, BackupScope.SINGLE_POS -> allBranches.filter { it.id == targetBranchId }
        }
        val allTerminals = db.posTerminalDao().getAll().filter { it.companyId == ctx.companyId }
        val filteredTerminals = when (scope) {
            BackupScope.FULL_COMPANY -> allTerminals
            BackupScope.SINGLE_BRANCH -> allTerminals.filter { it.branchId == targetBranchId }
            BackupScope.SINGLE_POS -> allTerminals.filter { it.id == targetTerminalId }
        }

        val sales = db.saleDao().getAllSales().filter { s ->
            s.companyId == ctx.companyId && when (scope) {
                BackupScope.FULL_COMPANY -> true
                BackupScope.SINGLE_BRANCH -> s.branchId == targetBranchId
                BackupScope.SINGLE_POS -> s.branchId == targetBranchId && s.posTerminalId == targetTerminalId
            }
        }
        val saleIdSet = sales.map { it.id }.toSet()
        val saleItems = db.saleDao().getAllSaleItems().filter { it.saleId in saleIdSet }
        val payments = db.saleDao().getAllPayments().filter { it.saleId in saleIdSet }

        val branchInventories = db.branchInventoryDao().getAll().filter { inv ->
            inv.companyId == ctx.companyId && when (scope) {
                BackupScope.FULL_COMPANY -> true
                BackupScope.SINGLE_BRANCH, BackupScope.SINGLE_POS -> inv.branchId == targetBranchId
            }
        }
        val movements = db.inventoryMovementDao().getAll().filter { m ->
            m.companyId == ctx.companyId && when (scope) {
                BackupScope.FULL_COMPANY -> true
                BackupScope.SINGLE_BRANCH -> m.branchId == targetBranchId
                BackupScope.SINGLE_POS -> m.branchId == targetBranchId && (m.posTerminalId == null || m.posTerminalId == targetTerminalId)
            }
        }
        val shifts = db.cashShiftDao().getAll().filter { c ->
            c.companyId == ctx.companyId && when (scope) {
                BackupScope.FULL_COMPANY -> true
                BackupScope.SINGLE_BRANCH -> c.branchId == targetBranchId
                BackupScope.SINGLE_POS -> c.branchId == targetBranchId && c.posTerminalId == targetTerminalId
            }
        }
        val shiftIdSet = shifts.map { it.id }.toSet()
        val cashMovements = db.cashShiftDao().getAllMovements().filter { it.shiftId in shiftIdSet }

        val transfers = db.inventoryTransferDao().getAllTransfers().filter { t ->
            t.companyId == ctx.companyId && when (scope) {
                BackupScope.FULL_COMPANY -> true
                BackupScope.SINGLE_BRANCH, BackupScope.SINGLE_POS ->
                    t.sourceBranchId == targetBranchId || t.targetBranchId == targetBranchId
            }
        }
        val transferIdSet = transfers.map { it.id }.toSet()
        val transferItems = db.inventoryTransferDao().getAllTransferItems().filter { it.transferId in transferIdSet }

        val rawSnapshot = BackupSnapshot(
            metadata = BackupMetadata(
                createdByUsername = actor.username,
                scope = scope,
                companyId = ctx.companyId,
                companyGlobalId = ctx.companyGlobalId,
                branchId = if (scope == BackupScope.FULL_COMPANY) null else targetBranchId,
                branchName = if (scope == BackupScope.FULL_COMPANY) null else ctx.branchName,
                posTerminalId = if (scope == BackupScope.SINGLE_POS) targetTerminalId else null,
                posTerminalName = if (scope == BackupScope.SINGLE_POS) ctx.posTerminalName else null,
                encrypted = encryptedFlag
            ),
            settings = StoreSettingsBackup(
                businessName = settings.businessName,
                verticalName = settings.vertical.name,
                address = settings.address,
                phone = settings.phone,
                currencyCode = settings.currencyCode,
                currencySymbol = settings.currencySymbol,
                dateFormatPattern = settings.dateFormatPattern,
                taxRatePercent = settings.taxRatePercent,
                taxIncludedInPrice = settings.taxIncludedInPrice,
                paperWidthName = settings.paperWidth.name,
                ticketHeader = settings.ticketHeader,
                ticketFooter = settings.ticketFooter,
                customPaymentMethodLabel = settings.customPaymentMethodLabel,
                enableSounds = settings.enableSounds,
                themeModeName = settings.themeMode.name,
                lowStockAlertThresholdDefault = settings.lowStockAlertThresholdDefault
            ),
            companies = companies,
            branches = filteredBranches,
            posTerminals = filteredTerminals,
            users = db.userDao().getAll().filter { it.companyId == ctx.companyId },
            userBranchAccess = db.userBranchAccessDao().getAll().filter { it.companyId == ctx.companyId },
            categories = db.categoryDao().getAll().filter { it.companyId == ctx.companyId },
            suppliers = db.supplierDao().getAll().filter { it.companyId == ctx.companyId },
            products = db.productDao().getAll().filter { it.companyId == ctx.companyId },
            productBarcodes = db.productBarcodeDao().getAll().filter { it.companyId == ctx.companyId },
            branchInventories = branchInventories,
            inventoryMovements = movements,
            customers = db.customerDao().getAll().filter { it.companyId == ctx.companyId },
            cashShifts = shifts,
            cashMovements = cashMovements,
            sales = sales,
            saleItems = saleItems,
            payments = payments,
            transfers = transfers,
            transferItems = transferItems,
            auditLogs = db.auditLogDao().getAll().filter { it.companyId == ctx.companyId }
        )
        val payloadBytes = json.encodeToString(rawSnapshot.copy(metadata = rawSnapshot.metadata.copy(sha256Checksum = ""))).toByteArray(Charsets.UTF_8)
        val checksum = BackupCrypto.sha256Hex(payloadBytes)
        rawSnapshot.copy(metadata = rawSnapshot.metadata.copy(sha256Checksum = checksum))
    }

    suspend fun exportJsonToUri(targetUri: Uri, scope: BackupScope = BackupScope.FULL_COMPANY): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val actor = sessionManager.requireUser()
                if (!actor.hasPermission(PosPermission.EXPORT_BACKUPS)) {
                    throw SecurityException("Sin permiso para exportar respaldos")
                }
                val snapshot = createSnapshot(scope = scope, encryptedFlag = false)
                val content = json.encodeToString(snapshot)
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: throw IllegalStateException("No se pudo abrir el archivo de destino")
                logBackupEvent("BACKUP_EXPORT_JSON", "Exportó respaldo JSON (${scope.label})")
            }
        }

    suspend fun exportCsvBundleToUri(targetUri: Uri, scope: BackupScope = BackupScope.FULL_COMPANY): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val actor = sessionManager.requireUser()
                if (!actor.hasPermission(PosPermission.EXPORT_BACKUPS)) {
                    throw SecurityException("Sin permiso para exportar respaldos")
                }
                val snapshot = createSnapshot(scope = scope, encryptedFlag = false)
                val bytes = buildCsvZipBytes(snapshot)
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: throw IllegalStateException("No se pudo abrir el archivo CSV ZIP de destino")
                logBackupEvent("BACKUP_EXPORT_CSV", "Exportó tablas CSV (${scope.label})")
            }
        }

    suspend fun exportFullZipToUri(
        targetUri: Uri,
        password: CharArray? = null,
        scope: BackupScope = BackupScope.FULL_COMPANY
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val actor = sessionManager.requireUser()
            if (!actor.hasPermission(PosPermission.EXPORT_BACKUPS)) {
                throw SecurityException("Sin permiso para exportar respaldos")
            }
            val encrypt = password != null && password.isNotEmpty()
            val snapshot = createSnapshot(scope = scope, encryptedFlag = encrypt)
            val zipBytes = buildFullZipBytes(snapshot)
            val finalBytes = if (encrypt && password != null) {
                BackupCrypto.encrypt(zipBytes, password).also { password.fill('\u0000') }
            } else {
                zipBytes
            }
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                out.write(finalBytes)
                out.flush()
            } ?: throw IllegalStateException("No se pudo escribir el archivo de respaldo ZIP")
            logBackupEvent("BACKUP_EXPORT_ZIP", "Exportó respaldo integral ZIP (${scope.label}, cifrado=$encrypt)")
        }
    }

    suspend fun inspectBackupUri(sourceUri: Uri, password: CharArray? = null): Result<BackupPreviewSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val actor = sessionManager.requireUser()
                if (!actor.hasPermission(PosPermission.IMPORT_BACKUPS)) {
                    throw SecurityException("Sin permiso para importar respaldos")
                }
                val rawBytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("No se pudo leer el archivo seleccionado")
                inspectBackupBytes(rawBytes, password)
            }
        }

    fun inspectBackupBytes(rawBytes: ByteArray, password: CharArray? = null): BackupPreviewSummary {
        val plainBytes = if (BackupCrypto.isEncryptedBackup(rawBytes)) {
            val pwd = password?.takeIf { it.isNotEmpty() }
                ?: throw EncryptedBackupNeedsPasswordException()
            BackupCrypto.decrypt(rawBytes, pwd)
        } else {
            rawBytes
        }

        val snapshotText = if (isZipBytes(plainBytes)) {
            extractJsonFromZip(plainBytes)
        } else {
            String(plainBytes, Charsets.UTF_8)
        }

        val snapshot = json.decodeFromString<BackupSnapshot>(snapshotText)
        if (snapshot.metadata.formatVersion > BackupMetadata.CURRENT_FORMAT_VERSION) {
            throw IllegalArgumentException(
                "Versión de respaldo no soportada (v${snapshot.metadata.formatVersion})"
            )
        }

        if (snapshot.metadata.sha256Checksum.isNotBlank()) {
            val normalized = snapshot.copy(metadata = snapshot.metadata.copy(sha256Checksum = ""))
            val expectedBytes = json.encodeToString(normalized).toByteArray(Charsets.UTF_8)
            val computed = BackupCrypto.sha256Hex(expectedBytes)
            if (!computed.equals(snapshot.metadata.sha256Checksum, ignoreCase = true)) {
                throw IllegalStateException("El archivo de respaldo está dañado o fue alterado (checksum inválido)")
            }
        }

        return BackupPreviewSummary(
            metadata = snapshot.metadata,
            snapshot = snapshot,
            branchCount = snapshot.branches.size,
            terminalCount = snapshot.posTerminals.size,
            productCount = snapshot.products.size,
            categoryCount = snapshot.categories.size,
            saleCount = snapshot.sales.size,
            transferCount = snapshot.transfers.size,
            customerCount = snapshot.customers.size,
            supplierCount = snapshot.suppliers.size,
            userCount = snapshot.users.size,
            cashShiftCount = snapshot.cashShifts.size
        )
    }

    suspend fun restoreFromPreview(
        preview: BackupPreviewSummary,
        mode: RestoreMode,
        selectiveOptions: SelectiveRestoreOptions = SelectiveRestoreOptions()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val actor = sessionManager.requireUser()
            if (!actor.hasPermission(PosPermission.IMPORT_BACKUPS)) {
                throw SecurityException("Sin permiso para restaurar respaldos")
            }

            val currentCtx = activeContextHolder.current
            val snapshot = preview.snapshot

            // Validar aislamiento entre empresas distintas en modo SELECTIVE_MERGE
            if (mode == RestoreMode.SELECTIVE_MERGE &&
                snapshot.metadata.companyGlobalId.isNotBlank() &&
                currentCtx.companyGlobalId.isNotBlank() &&
                snapshot.metadata.companyGlobalId != currentCtx.companyGlobalId
            ) {
                throw SecurityException(
                    "Respaldo pertenece a otra empresa (${snapshot.metadata.companyGlobalId}). Usa restauración completa o valida el origen."
                )
            }

            createSafetyPreRestoreBackup()

            when (mode) {
                RestoreMode.FULL -> {
                    if (snapshot.users.isEmpty()) {
                        throw IllegalStateException("Respaldo completo inválido: no contiene usuarios")
                    }
                    db.withTransaction {
                        db.inventoryTransferDao().deleteAllItems()
                        db.inventoryTransferDao().deleteAllTransfers()
                        db.saleDao().deleteAllPayments()
                        db.saleDao().deleteAllSaleItems()
                        db.saleDao().deleteAllSales()
                        db.cashShiftDao().deleteAllMovements()
                        db.cashShiftDao().deleteAllShifts()
                        db.inventoryMovementDao().deleteAll()
                        db.branchInventoryDao().deleteAll()
                        db.productBarcodeDao().deleteAll()
                        db.productDao().deleteAll()
                        db.categoryDao().deleteAll()
                        db.customerDao().deleteAll()
                        db.supplierDao().deleteAll()
                        db.userBranchAccessDao().deleteAll()
                        db.auditLogDao().deleteAll()
                        db.userDao().deleteAll()
                        db.posTerminalDao().deleteAll()
                        db.branchDao().deleteAll()
                        db.companyDao().deleteAll()

                        if (snapshot.companies.isNotEmpty()) db.companyDao().insertAll(snapshot.companies)
                        if (snapshot.branches.isNotEmpty()) db.branchDao().insertAll(snapshot.branches)
                        if (snapshot.posTerminals.isNotEmpty()) db.posTerminalDao().insertAll(snapshot.posTerminals)
                        db.userDao().insertAll(snapshot.users)
                        if (snapshot.userBranchAccess.isNotEmpty()) db.userBranchAccessDao().insertAll(snapshot.userBranchAccess)
                        db.categoryDao().insertAll(snapshot.categories)
                        db.supplierDao().insertAll(snapshot.suppliers)
                        db.productDao().insertAll(snapshot.products)
                        if (snapshot.productBarcodes.isNotEmpty()) db.productBarcodeDao().insertAll(snapshot.productBarcodes)
                        if (snapshot.branchInventories.isNotEmpty()) db.branchInventoryDao().insertAll(snapshot.branchInventories)
                        db.inventoryMovementDao().insertAll(snapshot.inventoryMovements)
                        db.customerDao().insertAll(snapshot.customers)
                        db.cashShiftDao().insertAllShifts(snapshot.cashShifts)
                        db.cashShiftDao().insertAllMovements(snapshot.cashMovements)
                        db.saleDao().insertAllSales(snapshot.sales)
                        db.saleDao().insertAllItems(snapshot.saleItems)
                        if (snapshot.payments.isNotEmpty()) db.saleDao().insertAllPayments(snapshot.payments)
                        if (snapshot.transfers.isNotEmpty()) db.inventoryTransferDao().insertAllTransfers(snapshot.transfers)
                        if (snapshot.transferItems.isNotEmpty()) db.inventoryTransferDao().insertAllItems(snapshot.transferItems)
                        db.auditLogDao().insertAll(snapshot.auditLogs)
                    }
                    restoreSettingsIfPresent(snapshot.settings)
                    activeContextHolder.refreshContext()
                }

                RestoreMode.SELECTIVE_MERGE -> {
                    db.withTransaction {
                        if (selectiveOptions.restoreCatalog) {
                            val existingCategories = db.categoryDao().getAll()
                                .filter { it.companyId == currentCtx.companyId }
                                .associateBy { it.name.lowercase() }
                            val categoryIdMap = mutableMapOf<Long, Long>()
                            for (cat in snapshot.categories) {
                                val match = existingCategories[cat.name.lowercase()]
                                if (match != null) {
                                    categoryIdMap[cat.id] = match.id
                                } else {
                                    val newId = db.categoryDao().insert(cat.copy(id = 0L, companyId = currentCtx.companyId))
                                    categoryIdMap[cat.id] = newId
                                }
                            }
                            for (prod in snapshot.products) {
                                if (db.productDao().findByInternalCode(currentCtx.companyId, prod.internalCode) == null) {
                                    val mappedCategory = prod.categoryId?.let { categoryIdMap[it] }
                                    db.productDao().insert(
                                        prod.copy(
                                            id = 0L,
                                            companyId = currentCtx.companyId,
                                            categoryId = mappedCategory,
                                            supplierId = null
                                        )
                                    )
                                }
                            }
                        }
                        if (selectiveOptions.restoreCustomersAndSuppliers) {
                            val existingCustomers = db.customerDao().getAll()
                                .filter { it.companyId == currentCtx.companyId }
                                .map { it.name.lowercase() }.toSet()
                            for (c in snapshot.customers) {
                                if (!existingCustomers.contains(c.name.lowercase())) {
                                    db.customerDao().insert(c.copy(id = 0L, companyId = currentCtx.companyId))
                                }
                            }
                            val existingSuppliers = db.supplierDao().getAll()
                                .filter { it.companyId == currentCtx.companyId }
                                .map { it.businessName.lowercase() }.toSet()
                            for (s in snapshot.suppliers) {
                                if (!existingSuppliers.contains(s.businessName.lowercase())) {
                                    db.supplierDao().insert(s.copy(id = 0L, companyId = currentCtx.companyId))
                                }
                            }
                        }
                    }
                    if (selectiveOptions.restoreSettings) {
                        restoreSettingsIfPresent(snapshot.settings)
                    }
                }
            }

            logBackupEvent("BACKUP_RESTORED", "Restauración completada en modo ${mode.name}")
        }
    }

    private suspend fun createSafetyPreRestoreBackup() {
        val dir = File(context.filesDir, "auto_backups").apply { mkdirs() }
        val file = File(dir, "pre_restore_${System.currentTimeMillis()}.zip")
        val snapshot = createSnapshot(scope = BackupScope.FULL_COMPANY, encryptedFlag = false)
        file.writeBytes(buildFullZipBytes(snapshot))
    }

    private suspend fun restoreSettingsIfPresent(s: StoreSettingsBackup?) {
        if (s == null) return
        settingsDataStore.updateSettings { current ->
            current.copy(
                businessName = s.businessName,
                vertical = BusinessVertical.entries.firstOrNull { it.name == s.verticalName } ?: current.vertical,
                address = s.address,
                phone = s.phone,
                currencyCode = s.currencyCode,
                currencySymbol = s.currencySymbol,
                dateFormatPattern = s.dateFormatPattern,
                taxRatePercent = s.taxRatePercent,
                taxIncludedInPrice = s.taxIncludedInPrice,
                paperWidth = PaperWidth.entries.firstOrNull { it.name == s.paperWidthName } ?: current.paperWidth,
                ticketHeader = s.ticketHeader,
                ticketFooter = s.ticketFooter,
                customPaymentMethodLabel = s.customPaymentMethodLabel,
                enableSounds = s.enableSounds,
                themeMode = ThemeMode.entries.firstOrNull { it.name == s.themeModeName } ?: current.themeMode,
                lowStockAlertThresholdDefault = s.lowStockAlertThresholdDefault
            )
        }
    }

    private fun buildFullZipBytes(snapshot: BackupSnapshot): ByteArray {
        val bos = ByteArrayOutputStream()
        runCatching {
            db.openHelper.writableDatabase.query(SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)")).close()
        }
        ZipOutputStream(bos).use { zip ->
            val snapshotJson = json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(snapshotJson)
            zip.closeEntry()

            val metadataJson = json.encodeToString(snapshot.metadata).toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry("metadata.json"))
            zip.write(metadataJson)
            zip.closeEntry()

            val dbFile = context.getDatabasePath(PosDatabase.DATABASE_NAME)
            if (dbFile.exists()) {
                zip.putNextEntry(ZipEntry(PosDatabase.DATABASE_NAME))
                zip.write(dbFile.readBytes())
                zip.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun buildCsvZipBytes(snapshot: BackupSnapshot): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            fun addCsv(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            addCsv(
                "sucursales_y_cajas.csv",
                buildString {
                    appendLine("sucursal_id,codigo,nombre,responsable,activa")
                    snapshot.branches.forEach { b ->
                        appendLine("${b.id},\"${b.code}\",\"${b.commercialName}\",\"${b.managerName}\",${b.isActive}")
                    }
                    appendLine()
                    appendLine("caja_id,sucursal_id,codigo,nombre,impresora_mac")
                    snapshot.posTerminals.forEach { t ->
                        appendLine("${t.id},${t.branchId},\"${t.terminalCode}\",\"${t.name}\",\"${t.printerMacAddress.orEmpty()}\"")
                    }
                }
            )
            addCsv(
                "productos.csv",
                buildString {
                    appendLine("id,global_id,nombre,codigo_interno,codigo_barras,precio_compra,precio_venta,modo_venta,unidad,activo")
                    snapshot.products.forEach { p ->
                        appendLine("${p.id},\"${p.globalId}\",\"${p.name.replace("\"", "\"\"")}\",\"${p.internalCode}\",\"${p.barcode.orEmpty()}\",${p.purchasePriceCents / 100.0},${p.salePriceCents / 100.0},${p.saleMode.name},${p.unitOfMeasure},${p.isActive}")
                    }
                }
            )
            addCsv(
                "inventario_sucursales.csv",
                buildString {
                    appendLine("sucursal_id,producto_id,existencias,minimo")
                    snapshot.branchInventories.forEach { bi ->
                        appendLine("${bi.branchId},${bi.productId},${bi.stock},${bi.minStock}")
                    }
                }
            )
            addCsv(
                "ventas.csv",
                buildString {
                    appendLine("id,sucursal,caja,ticket,fecha_ms,cajero,subtotal,descuento,impuesto,total,metodo_pago,estado")
                    snapshot.sales.forEach { s ->
                        appendLine("${s.id},\"${s.branchName}\",\"${s.posTerminalName}\",${s.ticketNumber},${s.createdAtEpochMillis},\"${s.cashierName}\",${s.subtotalCents / 100.0},${s.discountCents / 100.0},${s.taxCents / 100.0},${s.totalCents / 100.0},${s.paymentMethod.name},${s.status.name}")
                    }
                }
            )
            addCsv(
                "traspasos.csv",
                buildString {
                    appendLine("id,folio,origen,destino,estado,responsable,autorizo,recibio,diferencias")
                    snapshot.transfers.forEach { t ->
                        appendLine("${t.id},${t.folio},\"${t.sourceBranchName}\",\"${t.targetBranchName}\",${t.status.name},\"${t.responsibleUsername}\",\"${t.authorizedByUsername.orEmpty()}\",\"${t.receivedByUsername.orEmpty()}\",\"${t.discrepancyNotes}\"")
                    }
                }
            )
            addCsv(
                "movimientos_inventario.csv",
                buildString {
                    appendLine("id,sucursal_id,producto,tipo,delta,stock_anterior,stock_nuevo,motivo,usuario,fecha_ms")
                    snapshot.inventoryMovements.forEach { m ->
                        appendLine("${m.id},${m.branchId},\"${m.productName}\",${m.type.name},${m.quantityDelta},${m.previousStock},${m.newStock},\"${m.reason}\",${m.username},${m.createdAtEpochMillis}")
                    }
                }
            )
            addCsv(
                "cortes_caja.csv",
                buildString {
                    appendLine("id,sucursal_id,caja_id,abrio,cerro,fondo_inicial,esperado,contado,diferencia,estado")
                    snapshot.cashShifts.forEach { c ->
                        appendLine("${c.id},${c.branchId},${c.posTerminalId},\"${c.openingUsername}\",\"${c.closingUsername.orEmpty()}\",${c.initialFundCents / 100.0},${c.expectedCashCents / 100.0},${(c.countedCashCents ?: 0L) / 100.0},${(c.differenceCents ?: 0L) / 100.0},${c.status.name}")
                    }
                }
            )
        }
        return bos.toByteArray()
    }

    private fun isZipBytes(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun extractJsonFromZip(zipBytes: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "backup.json") {
                    return String(zis.readBytes(), Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }
        throw IllegalArgumentException("El archivo ZIP no contiene backup.json válido")
    }

    private suspend fun logBackupEvent(action: String, details: String) {
        val actor = sessionManager.currentUser.value
        val ctx = activeContextHolder.current
        db.auditLogDao().insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor?.id,
                username = actor?.username ?: "system",
                action = action,
                module = "BACKUP",
                details = details
            )
        )
    }
}

class EncryptedBackupNeedsPasswordException : Exception("Este respaldo está protegido con contraseña")
