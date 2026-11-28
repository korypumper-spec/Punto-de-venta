package com.comerciopos.app

import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.database.entity.SaleEntity
import com.comerciopos.app.database.entity.SaleItemEntity
import com.comerciopos.app.domain.model.CashShiftStatus
import com.comerciopos.app.domain.model.PaperWidth
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.printer.EscPosCommandBuilder
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EscPosCommandBuilderTest {

    @Test
    fun `sale ticket builds valid ESC_POS bytes with branch and terminal for 58mm and 80mm paper`() {
        val sale = SaleEntity(
            id = 1L,
            branchId = 2L,
            branchName = "Sucursal Norte",
            posTerminalId = 3L,
            posTerminalName = "Caja 2",
            ticketNumber = "T-20261127-001",
            idempotencyKey = "uuid-1",
            cashierUserId = 1L,
            cashierName = "Administrador Maestro",
            subtotalCents = 8621,
            discountCents = 500,
            taxCents = 1379,
            totalCents = 10000,
            paymentMethod = PaymentMethod.CASH,
            cashAmountCents = 10000,
            amountReceivedCents = 15000,
            changeCents = 5000
        )
        val items = listOf(
            SaleItemEntity(
                id = 1L,
                saleId = 1L,
                productId = 10L,
                productName = "Café Espresso Americano",
                internalCode = "CAF-10",
                quantity = 2.0,
                unitPriceCents = 5000,
                costPriceCents = 2000,
                discountCents = 0L,
                lineTotalCents = 10000,
                trackInventory = true
            )
        )

        val settings58 = StoreSettings(
            businessName = "Tienda Central",
            address = "Av. Reforma 123",
            phone = "555-0101",
            paperWidth = PaperWidth.MM_58,
            ticketHeader = "Bienvenido",
            ticketFooter = "Gracias por su compra"
        )
        val bytes58 = EscPosCommandBuilder.buildSaleTicket(SaleWithItems(sale, items), settings58)
        val text58 = String(bytes58, Charsets.US_ASCII)

        assertThat(bytes58[0]).isEqualTo(0x1B.toByte())
        assertThat(bytes58[1]).isEqualTo(0x40.toByte())
        assertThat(text58).contains("Tienda Central")
        assertThat(text58).contains("Sucursal Norte")
        assertThat(text58).contains("Caja 2")
        assertThat(text58).contains("T-20261127-001")
        assertThat(text58).contains("Cafe Espresso Americano")
        assertThat(text58).contains("$100.00")
        assertThat(text58).contains("$50.00")
        assertThat(text58).contains("-".repeat(32))

        val settings80 = settings58.copy(paperWidth = PaperWidth.MM_80)
        val bytes80 = EscPosCommandBuilder.buildSaleTicket(SaleWithItems(sale, items), settings80, isReprint = true)
        val text80 = String(bytes80, Charsets.US_ASCII)
        assertThat(text80).contains("*** REIMPRESION ***")
        assertThat(text80).contains("-".repeat(48))
    }

    @Test
    fun `cash cut ticket includes branch, terminal, users, and expected vs counted cash`() {
        val shift = CashShiftEntity(
            id = 4L,
            branchId = 2L,
            posTerminalId = 3L,
            openingUserId = 1L,
            openingUsername = "Ana Cajera",
            closingUserId = 2L,
            closingUsername = "Luis Encargado",
            initialFundCents = 50000,
            expectedCashCents = 125000,
            countedCashCents = 125000,
            differenceCents = 0,
            totalCashSalesCents = 75000,
            status = CashShiftStatus.CLOSED,
            closedAtEpochMillis = System.currentTimeMillis()
        )
        val bytes = EscPosCommandBuilder.buildCashCutTicket(
            shift = shift,
            settings = StoreSettings(businessName = "Abarrotes Sol"),
            branchName = "Sucursal Sur",
            terminalName = "Caja Express"
        )
        val text = String(bytes, Charsets.US_ASCII)
        assertThat(text).contains("CORTE DE CAJA #4")
        assertThat(text).contains("Sucursal Sur")
        assertThat(text).contains("Caja Express")
        assertThat(text).contains("Ana Cajera")
        assertThat(text).contains("Luis Encargado")
        assertThat(text).contains("$1250.00")
    }
}
