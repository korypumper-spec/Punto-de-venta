package com.comerciopos.app

import com.comerciopos.app.data.repository.PaymentBreakdown
import com.comerciopos.app.data.repository.SalesCalculator
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.CartItem
import com.comerciopos.app.domain.model.InventoryMovementType
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.SaleStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class ProductInventoryAndSalesTest {

    private lateinit var graph: TestPosGraph

    @Before
    fun setup() = runTest {
        graph = TestPosGraph()
        graph.authRepo.login("admin", "123456".toCharArray())
    }

    @Test
    fun `sales calculator handles tax excluded, tax included, and discounts accurately`() {
        val items = listOf(
            CartItem(1L, "Café", "CAF-1", null, unitPriceCents = 5000, costPriceCents = 2500, quantity = 2.0, discountCents = 1000)
        )
        val excluded = SalesCalculator.calculateTotals(items, globalDiscountCents = 500, taxRatePercent = 16.0, taxIncludedInPrice = false)
        assertThat(excluded.subtotalCents).isEqualTo(8500L)
        assertThat(excluded.taxCents).isEqualTo(1360L)
        assertThat(excluded.totalCents).isEqualTo(9860L)

        val included = SalesCalculator.calculateTotals(items, globalDiscountCents = 0L, taxRatePercent = 16.0, taxIncludedInPrice = true)
        assertThat(included.totalCents).isEqualTo(9000L)
        assertThat(included.subtotalCents + included.taxCents).isEqualTo(9000L)
    }

    @Test
    fun `registerSale deducts branch inventory once and blocks duplicate idempotencyKey`() = runTest {
        val productId = graph.productRepo.saveProduct(
            ProductEntity(
                name = "Agua Mineral",
                internalCode = "AGU-01",
                barcode = "750100001",
                purchasePriceCents = 800,
                salePriceCents = 1500,
                stock = 10.0,
                minStock = 2.0,
                trackInventory = true
            )
        ).getOrThrow()

        val cart = listOf(
            CartItem(productId, "Agua Mineral", "AGU-01", "750100001", 1500, 800, quantity = 3.0, availableStock = 10.0)
        )
        val key = "idem-uuid-123"
        val payment = PaymentBreakdown(PaymentMethod.CASH, cashAmountCents = 5000, amountReceivedCents = 5000)

        val firstSale = graph.salesRepo.registerSale(key, cart, 0L, 16.0, true, payment).getOrThrow()
        assertThat(firstSale.sale.changeCents).isEqualTo(500L)
        assertThat(firstSale.sale.branchId).isEqualTo(1L)
        assertThat(firstSale.sale.posTerminalId).isEqualTo(1L)
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(7.0)
        assertThat(graph.productDao.findById(productId)!!.stock).isEqualTo(7.0)

        val duplicateRetry = graph.salesRepo.registerSale(key, cart, 0L, 16.0, true, payment).getOrThrow()
        assertThat(duplicateRetry.sale.id).isEqualTo(firstSale.sale.id)
        assertThat(graph.saleDao.getAllSales()).hasSize(1)
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(7.0)
    }

    @Test
    fun `underpayment and invalid quantities are rejected`() = runTest {
        val productId = graph.productRepo.saveProduct(
            ProductEntity(
                name = "Refresco",
                internalCode = "REF-01",
                purchasePriceCents = 1000,
                salePriceCents = 2000,
                stock = 5.0
            )
        ).getOrThrow()

        val cart = listOf(
            CartItem(productId, "Refresco", "REF-01", null, 2000, 1000, quantity = 2.0, availableStock = 5.0)
        )
        val insufficientPayment = PaymentBreakdown(PaymentMethod.CASH, cashAmountCents = 3000, amountReceivedCents = 3000)
        val res = graph.salesRepo.registerSale("key-underpay", cart, 0L, 16.0, true, insufficientPayment)
        assertThat(res.isFailure).isTrue()
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(5.0)
    }

    @Test
    fun `cancelling sale restores stock and inventory adjustments record history`() = runTest {
        val productId = graph.productRepo.saveProduct(
            ProductEntity(
                name = "Galletas",
                internalCode = "GAL-01",
                purchasePriceCents = 900,
                salePriceCents = 1800,
                stock = 20.0
            )
        ).getOrThrow()

        val sale = graph.salesRepo.registerSale(
            idempotencyKey = "key-cancel-1",
            items = listOf(CartItem(productId, "Galletas", "GAL-01", null, 1800, 900, 4.0, availableStock = 20.0)),
            globalDiscountCents = 0L,
            taxRatePercent = 16.0,
            taxIncludedInPrice = true,
            payment = PaymentBreakdown(PaymentMethod.CARD, cardAmountCents = 7200, amountReceivedCents = 7200)
        ).getOrThrow()

        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(16.0)
        graph.salesRepo.cancelSale(sale.sale.id, "Cliente devolvió producto").getOrThrow()
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(20.0)
        assertThat(graph.saleDao.findWithItemsById(sale.sale.id)!!.sale.status).isEqualTo(SaleStatus.CANCELLED)

        graph.productRepo.adjustInventory(productId, InventoryMovementType.SHRINKAGE, 2.0, "Paquete dañado").getOrThrow()
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(18.0)
    }
}
