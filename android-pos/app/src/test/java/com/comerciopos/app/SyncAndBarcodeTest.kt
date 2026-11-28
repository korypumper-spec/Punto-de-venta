package com.comerciopos.app

import com.comerciopos.app.data.repository.PaymentBreakdown
import com.comerciopos.app.data.repository.ReportCalculator
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.CartItem
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.SaleMode
import com.comerciopos.app.domain.model.SyncStatus
import com.comerciopos.app.sync.SyncMutationDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test

class SyncAndBarcodeTest {

    private lateinit var graph: TestPosGraph
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setup() = runTest {
        graph = TestPosGraph()
        graph.authRepo.login("admin", "123456".toCharArray())
    }

    @Test
    fun `alternative barcodes resolve same product and reject duplicates across catalog`() = runTest {
        val prodId = graph.productRepo.saveProduct(
            product = ProductEntity(
                name = "Tenis Running Pro",
                internalCode = "TEN-01",
                barcode = "7501111111111",
                purchasePriceCents = 45000,
                salePriceCents = 89900,
                stock = 12.0,
                saleMode = SaleMode.VARIANT,
                sizeLabel = "27 MX",
                colorLabel = "Azul"
            ),
            alternativeBarcodes = listOf("194500001122", "BOX-TEN-01")
        ).getOrThrow()

        val byPrimary = graph.productRepo.findByBarcodeOrAlias("7501111111111")
        val byAlias1 = graph.productRepo.findByBarcodeOrAlias("194500001122")
        val byAlias2 = graph.productRepo.findByBarcodeOrAlias("BOX-TEN-01")
        val bySku = graph.productRepo.findByBarcodeOrAlias("TEN-01")

        assertThat(byPrimary?.id).isEqualTo(prodId)
        assertThat(byAlias1?.id).isEqualTo(prodId)
        assertThat(byAlias2?.id).isEqualTo(prodId)
        assertThat(bySku?.id).isEqualTo(prodId)

        val duplicateAlias = graph.productRepo.addAlternativeBarcode(prodId, "194500001122", "Caja")
        assertThat(duplicateAlias.isFailure).isTrue()
    }

    @Test
    fun `offline mutations queue in outbox and non-destructive pull updates catalog without clobbering local branch stock`() = runTest {
        val prodId = graph.productRepo.saveProduct(
            ProductEntity(
                name = "Café Molido 500g",
                internalCode = "CAF-500",
                barcode = "7502222222222",
                purchasePriceCents = 6000,
                salePriceCents = 11000,
                stock = 25.0
            )
        ).getOrThrow()

        val outboxBefore = graph.syncOutboxDao.getPendingBatch(companyId = 1L)
        assertThat(outboxBefore.any { it.entityType == "PRODUCT" && it.syncStatus == SyncStatus.PENDING }).isTrue()

        // Simular evento remoto de catálogo con versión superior (v5) y nuevo precio $125.00, pero stock=0 en servidor
        val localProd = graph.productDao.findById(prodId)!!
        val remoteUpdated = localProd.copy(
            salePriceCents = 12500L,
            stock = 0.0,
            version = 5L
        )
        val event = SyncMutationDto(
            globalId = "evt-remote-1",
            companyId = 1L,
            branchId = 2L,
            posTerminalId = 99L,
            entityType = "PRODUCT",
            entityGlobalId = localProd.globalId,
            operation = "UPDATE",
            payloadJson = json.encodeToString(remoteUpdated),
            version = 5L,
            createdAtEpochMillis = System.currentTimeMillis()
        )

        graph.syncEngine.applyPulledEventsNonDestructively(companyId = 1L, events = listOf(event))

        val afterPull = graph.productDao.findById(prodId)!!
        assertThat(afterPull.salePriceCents).isEqualTo(12500L)
        // El stock local de la sucursal NO debe sobrescribirse con 0.0
        assertThat(afterPull.stock).isEqualTo(25.0)
        assertThat(graph.branchInventoryDao.find(1L, prodId)!!.stock).isEqualTo(25.0)
    }

    @Test
    fun `central analytics report compares multiple branches and calculates consolidated inventory valuation`() = runTest {
        val branch2Id = graph.branchDao.insert(
            BranchEntity(companyId = 1L, code = "SUC-02", commercialName = "Sucursal Sur")
        )
        val prodId = graph.productRepo.saveProduct(
            ProductEntity(
                name = "Audífonos BT",
                internalCode = "AUD-BT",
                purchasePriceCents = 15000,
                salePriceCents = 30000,
                stock = 10.0
            )
        ).getOrThrow()

        // Dar stock inicial de 4 piezas a Sucursal Sur
        graph.productRepo.adjustInventory(
            productId = prodId,
            type = com.comerciopos.app.domain.model.InventoryMovementType.ENTRY,
            quantity = 4.0,
            reason = "Ingreso inicial Sur",
            branchIdOverride = branch2Id
        ).getOrThrow()

        // Vender 2 piezas en Matriz ($600.00 total)
        graph.salesRepo.registerSale(
            idempotencyKey = "central-sale-1",
            items = listOf(CartItem(prodId, "Audífonos BT", "AUD-BT", null, 30000, 15000, 2.0, availableStock = 10.0)),
            globalDiscountCents = 0L,
            taxRatePercent = 16.0,
            taxIncludedInPrice = true,
            payment = PaymentBreakdown(PaymentMethod.CARD, cardAmountCents = 60000, amountReceivedCents = 60000)
        ).getOrThrow()

        val allSales = graph.saleDao.getAllSales().map { graph.saleDao.findWithItemsById(it.id)!! }
        val now = System.currentTimeMillis()
        val central = ReportCalculator.buildCentralReport(
            periodLabel = "Hoy",
            allSales = allSales,
            movements = graph.movementDao.getAll(),
            branches = graph.branchDao.getByCompany(1L),
            terminals = graph.posTerminalDao.getAll(),
            products = graph.productDao.getAll(),
            branchInventories = graph.branchInventoryDao.getAll(),
            shifts = graph.cashShiftDao.getAll(),
            startMillis = now - 60_000L,
            endMillis = now + 60_000L
        )

        // Stock consolidado: 8 en Matriz + 4 en Sur = 12 unidades; valuación = 12 * 15,000 = 180,000 cents
        assertThat(central.totalConsolidatedInventoryUnits).isEqualTo(12.0)
        assertThat(central.totalConsolidatedInventoryValuationCents).isEqualTo(180_000L)
        assertThat(central.branchComparisons).hasSize(2)
        assertThat(central.branchComparisons.first().branchId).isEqualTo(1L)
        assertThat(central.branchComparisons.first().revenueCents).isEqualTo(60_000L)
    }
}
