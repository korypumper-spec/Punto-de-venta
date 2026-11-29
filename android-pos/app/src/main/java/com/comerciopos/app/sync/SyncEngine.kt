package com.comerciopos.app.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.BranchDao
import com.comerciopos.app.database.dao.BranchInventoryDao
import com.comerciopos.app.database.dao.CategoryDao
import com.comerciopos.app.database.dao.PosTerminalDao
import com.comerciopos.app.database.dao.ProductBarcodeDao
import com.comerciopos.app.database.dao.ProductDao
import com.comerciopos.app.database.dao.SyncOutboxDao
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.BranchInventoryEntity
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.database.entity.SyncOutboxEntity
import com.comerciopos.app.database.entity.SyncStateEntity
import com.comerciopos.app.domain.model.SyncStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

interface NetworkChecker {
    fun isNetworkAvailable(): Boolean
}

interface SyncSettingsProvider {
    suspend fun getSyncServerUrl(): String
    suspend fun isAutoSyncEnabled(): Boolean
}

@Singleton
class AndroidNetworkChecker @Inject constructor(
    @ApplicationContext private val context: Context
) : NetworkChecker {
    override fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

@Serializable
data class SyncMutationDto(
    val globalId: String,
    val companyId: Long,
    val branchId: Long? = null,
    val posTerminalId: Long? = null,
    val entityType: String,
    val entityGlobalId: String,
    val operation: String,
    val payloadJson: String,
    val version: Long,
    val createdAtEpochMillis: Long
)

@Serializable
data class SyncPushRequest(
    val companyId: Long,
    val companyGlobalId: String,
    val branchId: Long,
    val posTerminalId: Long,
    val mutations: List<SyncMutationDto>
)

@Serializable
data class SyncAckDto(
    val globalId: String,
    val status: String, // SYNCED | CONFLICT | REJECTED
    val serverVersion: Long = 0L,
    val message: String? = null
)

@Serializable
data class SyncPushResponse(
    val serverVersion: Long = 0L,
    val acks: List<SyncAckDto> = emptyList()
)

@Serializable
data class SyncPullResponse(
    val serverVersion: Long = 0L,
    val events: List<SyncMutationDto> = emptyList()
)

data class SyncUiState(
    val isSyncing: Boolean = false,
    val lastSyncEpochMillis: Long? = null,
    val lastServerVersion: Long = 0L,
    val lastMessage: String? = null,
    val hasServerConfigured: Boolean = false,
    val isOnline: Boolean = false
)

@Singleton
class SyncEngine @Inject constructor(
    private val syncOutboxDao: SyncOutboxDao,
    private val transactionRunner: TransactionRunner,
    private val branchDao: BranchDao,
    private val posTerminalDao: PosTerminalDao,
    private val categoryDao: CategoryDao,
    private val productDao: ProductDao,
    private val branchInventoryDao: BranchInventoryDao,
    @PublishedApi
internal val activeContextHolder: ActiveContextHolder,
    private val networkChecker: NetworkChecker,
    private val settingsProvider: SyncSettingsProvider
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _syncUiState = MutableStateFlow(SyncUiState())
    val syncUiState: StateFlow<SyncUiState> = _syncUiState.asStateFlow()

    fun observePendingCount(companyId: Long): Flow<Int> =
        syncOutboxDao.observePendingCount(companyId)

    fun observeOutbox(companyId: Long): Flow<List<SyncOutboxEntity>> =
        syncOutboxDao.observeOutbox(companyId)

    fun observeSyncState(companyId: Long): Flow<SyncStateEntity?> =
        syncOutboxDao.observeSyncState(companyId)

    suspend inline fun <reified T> enqueueMutation(
        entityType: String,
        entityGlobalId: String,
        operation: String,
        payload: T,
        companyId: Long = activeContextHolder.current.companyId,
        branchId: Long? = activeContextHolder.current.branchId,
        posTerminalId: Long? = activeContextHolder.current.posTerminalId,
        version: Long = 1L
    ) {
        val payloadJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }.encodeToString(payload)
        insertOutboxEntry(
            SyncOutboxEntity(
                companyId = companyId,
                branchId = branchId,
                posTerminalId = posTerminalId,
                entityType = entityType,
                entityGlobalId = entityGlobalId,
                operation = operation,
                payloadJson = payloadJson,
                version = version,
                syncStatus = SyncStatus.PENDING
            )
        )
    }

    suspend fun insertOutboxEntry(entry: SyncOutboxEntity): Long =
        syncOutboxDao.insertOutbox(entry)

    suspend fun syncNow(manual: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        val ctx = activeContextHolder.current
        val baseUrl = settingsProvider.getSyncServerUrl().trim().trimEnd('/')
        val online = networkChecker.isNetworkAvailable()

        if (baseUrl.isBlank()) {
            val msg = "Modo local offline-first activo (sin servidor central configurado)"
            _syncUiState.value = _syncUiState.value.copy(
                isSyncing = false,
                hasServerConfigured = false,
                isOnline = online,
                lastMessage = msg
            )
            return@withContext if (manual) Result.failure(IllegalStateException(msg)) else Result.success(msg)
        }

        if (!online) {
            val msg = "Sin conexión a internet. Cambios protegidos en cola local."
            _syncUiState.value = _syncUiState.value.copy(
                isSyncing = false,
                hasServerConfigured = true,
                isOnline = false,
                lastMessage = msg
            )
            return@withContext Result.failure(IllegalStateException(msg))
        }

        _syncUiState.value = _syncUiState.value.copy(
            isSyncing = true,
            hasServerConfigured = true,
            isOnline = true,
            lastMessage = "Sincronizando con servidor central..."
        )

        runCatching {
            val currentState = syncOutboxDao.getSyncState(ctx.companyId) ?: SyncStateEntity(companyId = ctx.companyId)
            val batch = syncOutboxDao.getPendingBatch(ctx.companyId)
            var latestVersion = currentState.lastServerVersion
            var pushedCount = 0
            var conflictCount = 0

            if (batch.isNotEmpty()) {
                val pushPayload = SyncPushRequest(
                    companyId = ctx.companyId,
                    companyGlobalId = ctx.companyGlobalId,
                    branchId = ctx.branchId,
                    posTerminalId = ctx.posTerminalId,
                    mutations = batch.map {
                        SyncMutationDto(
                            globalId = it.globalId,
                            companyId = it.companyId,
                            branchId = it.branchId,
                            posTerminalId = it.posTerminalId,
                            entityType = it.entityType,
                            entityGlobalId = it.entityGlobalId,
                            operation = it.operation,
                            payloadJson = it.payloadJson,
                            version = it.version,
                            createdAtEpochMillis = it.createdAtEpochMillis
                        )
                    }
                )
                val responseText = httpPostJson("$baseUrl/api/sync/push", json.encodeToString(pushPayload))
                val pushResp = json.decodeFromString<SyncPushResponse>(responseText)
                latestVersion = maxOf(latestVersion, pushResp.serverVersion)

                val ackMap = pushResp.acks.associateBy { it.globalId }
                for (item in batch) {
                    val ack = ackMap[item.globalId]
                    val newStatus = when (ack?.status) {
                        "SYNCED" -> {
                            pushedCount++
                            SyncStatus.SYNCED
                        }
                        "CONFLICT" -> {
                            conflictCount++
                            SyncStatus.CONFLICT
                        }
                        else -> SyncStatus.FAILED
                    }
                    syncOutboxDao.updateOutbox(
                        item.copy(
                            syncStatus = newStatus,
                            retryCount = if (newStatus == SyncStatus.FAILED) item.retryCount + 1 else item.retryCount,
                            lastError = ack?.message,
                            updatedAtEpochMillis = System.currentTimeMillis()
                        )
                    )
                }
            }

            // Descargar cambios recientes de otras sucursales de la misma empresa
            val pullText = httpGet("$baseUrl/api/sync/pull?companyId=${ctx.companyId}&sinceVersion=$latestVersion&excludeTerminalId=${ctx.posTerminalId}")
            val pullResp = json.decodeFromString<SyncPullResponse>(pullText)
            var pulledCount = 0
            if (pullResp.events.isNotEmpty()) {
                applyPulledEventsNonDestructively(ctx.companyId, pullResp.events)
                pulledCount = pullResp.events.size
            }
            latestVersion = maxOf(latestVersion, pullResp.serverVersion)

            val now = System.currentTimeMillis()
            syncOutboxDao.upsertSyncState(
                SyncStateEntity(
                    companyId = ctx.companyId,
                    lastServerVersion = latestVersion,
                    lastSuccessEpochMillis = now,
                    lastErrorMessage = if (conflictCount > 0) "$conflictCount conflictos revisables" else null
                )
            )
            syncOutboxDao.deleteByStatus(SyncStatus.SYNCED)

            val summary = "Sincronización completa: $pushedCount enviados, $pulledCount recibidos" +
                if (conflictCount > 0) " ($conflictCount conflictos no destructivos)" else ""

            _syncUiState.value = SyncUiState(
                isSyncing = false,
                lastSyncEpochMillis = now,
                lastServerVersion = latestVersion,
                lastMessage = summary,
                hasServerConfigured = true,
                isOnline = true
            )
            summary
        }.onFailure { err ->
            val msg = err.message ?: "Error de comunicación con servidor central"
            val currentState = syncOutboxDao.getSyncState(ctx.companyId) ?: SyncStateEntity(companyId = ctx.companyId)
            syncOutboxDao.upsertSyncState(currentState.copy(lastErrorMessage = msg))
            _syncUiState.value = _syncUiState.value.copy(
                isSyncing = false,
                lastMessage = msg
            )
        }
    }

    /**
     * Resolución de conflictos no destructiva:
     * - Nunca sobrescribe ventas ni movimientos históricos.
     * - Actualiza catálogo/sucursales/cajas usando versión más reciente.
     */
    suspend fun applyPulledEventsNonDestructively(companyId: Long, events: List<SyncMutationDto>) {
        transactionRunner.runInTransaction {
            for (event in events) {
                if (event.companyId != companyId) continue
                when (event.entityType) {
                    "BRANCH" -> {
                        val remote = runCatching { json.decodeFromString<BranchEntity>(event.payloadJson) }.getOrNull() ?: continue
                        val existing = branchDao.findByCode(companyId, remote.code)
                        if (existing == null) {
                            branchDao.insert(remote.copy(id = 0L, syncStatus = SyncStatus.SYNCED))
                        } else if (remote.version >= existing.version) {
                            branchDao.update(remote.copy(id = existing.id, syncStatus = SyncStatus.SYNCED))
                        }
                    }
                    "POS_TERMINAL" -> {
                        val remote = runCatching { json.decodeFromString<PosTerminalEntity>(event.payloadJson) }.getOrNull() ?: continue
                        val existing = posTerminalDao.findByCode(remote.branchId, remote.terminalCode)
                        if (existing == null) {
                            posTerminalDao.insert(remote.copy(id = 0L, syncStatus = SyncStatus.SYNCED))
                        } else if (remote.version >= existing.version) {
                            posTerminalDao.update(remote.copy(id = existing.id, syncStatus = SyncStatus.SYNCED))
                        }
                    }
                    "CATEGORY" -> {
                        val remote = runCatching { json.decodeFromString<CategoryEntity>(event.payloadJson) }.getOrNull() ?: continue
                        val existing = categoryDao.findByName(companyId, remote.name)
                        if (existing == null) {
                            categoryDao.insert(remote.copy(id = 0L, syncStatus = SyncStatus.SYNCED))
                        } else if (remote.version >= existing.version) {
                            categoryDao.update(remote.copy(id = existing.id, syncStatus = SyncStatus.SYNCED))
                        }
                    }
                    "PRODUCT" -> {
                        val remote = runCatching { json.decodeFromString<ProductEntity>(event.payloadJson) }.getOrNull() ?: continue
                        val existing = productDao.findByInternalCode(companyId, remote.internalCode)
                        if (existing == null) {
                            productDao.insert(remote.copy(id = 0L, syncStatus = SyncStatus.SYNCED))
                        } else if (remote.version > existing.version) {
                            // No sobrescribe stock local de sucursal; sincroniza atributos comerciales
                            productDao.update(
                                remote.copy(
                                    id = existing.id,
                                    stock = existing.stock,
                                    syncStatus = SyncStatus.SYNCED
                                )
                            )
                        }
                    }
                    "BRANCH_INVENTORY" -> {
                        val remote = runCatching { json.decodeFromString<BranchInventoryEntity>(event.payloadJson) }.getOrNull() ?: continue
                        val existing = branchInventoryDao.find(remote.branchId, remote.productId)
                        if (existing == null || remote.version > existing.version) {
                            branchInventoryDao.upsert(
                                remote.copy(
                                    id = existing?.id ?: 0L,
                                    syncStatus = SyncStatus.SYNCED
                                )
                            )
                        }
                    }
                    // Ventas e historial de movimientos son inmutables (append-only) y nunca se sobrescriben destructivamente
                }
            }
        }
    }

    private fun httpPostJson(urlString: String, body: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: $text")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 10_000
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: $text")
            }
            text
        } finally {
            conn.disconnect()
        }
    }
}
