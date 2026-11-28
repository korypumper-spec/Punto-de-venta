package com.comerciopos.app

import com.comerciopos.app.core.security.BackupCrypto
import com.comerciopos.app.data.repository.PaymentBreakdown
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.CartItem
import com.comerciopos.app.domain.model.CashMovementType
import com.comerciopos.app.domain.model.CashShiftStatus
import com.comerciopos.app.domain.model.PaymentMethod
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class CashRegisterAndBackupTest {

    private lateinit var graph: TestPosGraph

    @Before
    fun setup() = runTest {
        graph = TestPosGraph()
        graph.authRepo.login("admin", "123456".toCharArray())
    }

    @Test
    fun `cash shift tracks initial fund, cash sales, inflows, withdrawals, and closing difference`() = runTest {
        val shiftId = graph.cashRepo.openShift(initialFundCents = 100_000).getOrThrow()
        val prodId = graph.productRepo.saveProduct(
            ProductEntity(name = "Pan", internalCode = "PAN-1", purchasePriceCents = 500, salePriceCents = 1000, stock = 10.0)
        ).getOrThrow()

        graph.salesRepo.registerSale(
            idempotencyKey = "shift-sale-1",
            items = listOf(CartItem(prodId, "Pan", "PAN-1", null, 1000, 500, 2.0, availableStock = 10.0)),
            globalDiscountCents = 0L,
            taxRatePercent = 16.0,
            taxIncludedInPrice = true,
            payment = PaymentBreakdown(PaymentMethod.CASH, cashAmountCents = 2000, amountReceivedCents = 2000)
        ).getOrThrow()

        graph.cashRepo.recordCashMovement(shiftId, CashMovementType.INFLOW, 5000, "Cambio extra").getOrThrow()
        graph.cashRepo.recordCashMovement(shiftId, CashMovementType.WITHDRAWAL, 1500, "Pago mensajería").getOrThrow()

        val closed = graph.cashRepo.closeShift(countedCashCents = 105_000, notes = "Faltante $5").getOrThrow()
        assertThat(closed.status).isEqualTo(CashShiftStatus.CLOSED)
        assertThat(closed.expectedCashCents).isEqualTo(105_500L)
        assertThat(closed.differenceCents).isEqualTo(-500L)
    }

    @Test
    fun `encrypted backup crypto round-trip succeeds and rejects wrong password or corrupted data`() {
        val original = "{\"business\":\"ComercioPOS\",\"scope\":\"SINGLE_BRANCH\",\"total\":12345}".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(original, "Secreta2026!".toCharArray())

        assertThat(BackupCrypto.isEncryptedBackup(encrypted)).isTrue()
        val decrypted = BackupCrypto.decrypt(encrypted, "Secreta2026!".toCharArray())
        assertThat(decrypted).isEqualTo(original)

        val wrongPwdResult = runCatching {
            BackupCrypto.decrypt(encrypted, "Incorrecta".toCharArray())
        }
        assertThat(wrongPwdResult.isFailure).isTrue()

        val tampered = encrypted.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0xFF).toByte() }
        val tamperedResult = runCatching {
            BackupCrypto.decrypt(tampered, "Secreta2026!".toCharArray())
        }
        assertThat(tamperedResult.isFailure).isTrue()
    }
}
