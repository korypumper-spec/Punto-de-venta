package com.comerciopos.app

import com.comerciopos.app.data.repository.LoginResult
import com.comerciopos.app.data.repository.PaymentBreakdown
import com.comerciopos.app.data.repository.TransferItemRequest
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.database.entity.ProductEntity
import com.comerciopos.app.domain.model.CartItem
import com.comerciopos.app.domain.model.CashMovementType
import com.comerciopos.app.domain.model.PaymentMethod
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.TransferStatus
import com.comerciopos.app.domain.model.UserBranchAssignment
import com.comerciopos.app.domain.model.UserRole
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class TransfersAndMultiBranchTest {

    private lateinit var graph: TestPosGraph
    private var branch2Id: Long = 0L
    private var terminal2Id: Long = 0L
    private var productId: Long = 0L

    @Before
    fun setup() = runTest {
        graph = TestPosGraph()
        graph.authRepo.login("admin", "123456".toCharArray())

        branch2Id = graph.branchDao.insert(
            BranchEntity(
                companyId = 1L,
                code = "SUC-02",
                commercialName = "Sucursal Norte",
                address = "Av. Norte 200"
            )
        )
        terminal2Id = graph.posTerminalDao.insert(
            PosTerminalEntity(
                companyId = 1L,
                branchId = 1L,
                terminalCode = "CAJA-2",
                name = "Caja 2 Matriz"
            )
        )
        graph.posTerminalDao.insert(
            PosTerminalEntity(
                companyId = 1L,
                branchId = branch2Id,
                terminalCode = "CAJA-1",
                name = "Caja 1 Norte"
            )
        )

        productId = graph.productRepo.saveProduct(
            ProductEntity(
                name = "Aceite Sintético 1L",
                internalCode = "ACE-1L",
                barcode = "7509990001",
                purchasePriceCents = 8500,
                salePriceCents = 14900,
                stock = 30.0,
                minStock = 5.0
            )
        ).getOrThrow()
    }

    @Test
    fun `inter-branch transfer workflow deducts origin on dispatch and increments destination with discrepancy tracking`() = runTest {
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(30.0)
        assertThat(graph.branchInventoryDao.find(branch2Id, productId)!!.stock).isEqualTo(0.0)

        val created = graph.transferRepo.createTransfer(
            sourceBranchId = 1L,
            targetBranchId = branch2Id,
            items = listOf(TransferItemRequest(productId = productId, requestedQty = 12.0)),
            notes = "Resurtido semanal",
            submitForAuth = true
        ).getOrThrow()
        assertThat(created.transfer.status).isEqualTo(TransferStatus.PENDING_AUTH)

        graph.transferRepo.authorizeTransfer(created.transfer.id).getOrThrow()
        assertThat(graph.transferDao.findWithItemsById(created.transfer.id)!!.transfer.status)
            .isEqualTo(TransferStatus.AUTHORIZED)

        graph.transferRepo.dispatchTransfer(created.transfer.id).getOrThrow()
        assertThat(graph.transferDao.findWithItemsById(created.transfer.id)!!.transfer.status)
            .isEqualTo(TransferStatus.IN_TRANSIT)
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(18.0)

        val itemId = graph.transferDao.findWithItemsById(created.transfer.id)!!.items.first().id
        graph.transferRepo.receiveTransfer(
            transferId = created.transfer.id,
            receivedQuantitiesByItemId = mapOf(itemId to 11.0),
            discrepancyNotes = "1 botella dañada en ruta"
        ).getOrThrow()

        val received = graph.transferDao.findWithItemsById(created.transfer.id)!!
        assertThat(received.transfer.status).isEqualTo(TransferStatus.RECEIVED)
        assertThat(received.transfer.discrepancyNotes).contains("1 botella dañada en ruta")
        assertThat(received.transfer.discrepancyNotes).contains("enviado 12.0, recibido 11.0")
        assertThat(graph.branchInventoryDao.find(branch2Id, productId)!!.stock).isEqualTo(11.0)
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(18.0)
    }

    @Test
    fun `cancelling IN_TRANSIT transfer atomically restores stock to origin branch`() = runTest {
        val created = graph.transferRepo.createTransfer(
            sourceBranchId = 1L,
            targetBranchId = branch2Id,
            items = listOf(TransferItemRequest(productId = productId, requestedQty = 10.0)),
            submitForAuth = true
        ).getOrThrow()

        graph.transferRepo.authorizeTransfer(created.transfer.id).getOrThrow()
        graph.transferRepo.dispatchTransfer(created.transfer.id).getOrThrow()
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(20.0)

        graph.transferRepo.cancelTransfer(created.transfer.id, "Vehículo en mantenimiento").getOrThrow()
        assertThat(graph.transferDao.findWithItemsById(created.transfer.id)!!.transfer.status)
            .isEqualTo(TransferStatus.CANCELLED)
        assertThat(graph.branchInventoryDao.find(1L, productId)!!.stock).isEqualTo(30.0)
    }

    @Test
    fun `user restricted to specific branch and terminal cannot switch context or sell elsewhere`() = runTest {
        graph.authRepo.createUser(
            username = "cajero_norte",
            fullName = "Carlos Norte",
            password = "Norte2026".toCharArray(),
            role = UserRole.CASHIER,
            permissions = PosPermission.defaultsForRole(UserRole.CASHIER),
            allBranchesAccess = false,
            branchAssignments = listOf(UserBranchAssignment(branchId = branch2Id, posTerminalId = null))
        ).getOrThrow()

        graph.authRepo.logout()
        val login = graph.authRepo.login("cajero_norte", "Norte2026".toCharArray()) as LoginResult.Success
        assertThat(login.user.canAccessBranch(branch2Id)).isTrue()
        assertThat(login.user.canAccessBranch(1L)).isFalse()

        val forbiddenSwitch = graph.activeContextHolder.switchContext(branchId = 1L)
        assertThat(forbiddenSwitch.isFailure).isTrue()
        assertThat(graph.activeContextHolder.current.branchId).isEqualTo(branch2Id)

        // Stock in Sucursal Norte is 0, while Matriz has 30 -> isolated per branch
        val saleAttempt = graph.salesRepo.registerSale(
            idempotencyKey = "isolated-stock-test",
            items = listOf(CartItem(productId, "Aceite Sintético 1L", "ACE-1L", null, 14900, 8500, 1.0, availableStock = 0.0)),
            globalDiscountCents = 0L,
            taxRatePercent = 16.0,
            taxIncludedInPrice = true,
            payment = PaymentBreakdown(PaymentMethod.CASH, cashAmountCents = 15000, amountReceivedCents = 15000)
        )
        assertThat(saleAttempt.isFailure).isTrue()
    }

    @Test
    fun `inter-terminal cash transfer balances source and target shifts accurately`() = runTest {
        // Abrir Caja 1 en Matriz
        val shift1Id = graph.cashRepo.openShift(initialFundCents = 50_000).getOrThrow()
        // Cambiar a Caja 2 en Matriz y abrir turno
        graph.activeContextHolder.switchContext(branchId = 1L, terminalId = terminal2Id).getOrThrow()
        val shift2Id = graph.cashRepo.openShift(initialFundCents = 20_000).getOrThrow()

        // Volver a Caja 1 y trasladar $150.00 (15,000 cents) hacia Caja 2
        graph.activeContextHolder.switchContext(branchId = 1L, terminalId = 1L).getOrThrow()
        graph.cashRepo.transferCashBetweenTerminals(
            sourceShiftId = shift1Id,
            targetTerminalId = terminal2Id,
            amountCents = 15_000L,
            reason = "Dotación de cambio"
        ).getOrThrow()

        val closed1 = graph.cashRepo.closeShift(countedCashCents = 35_000L, notes = "OK").getOrThrow()
        assertThat(closed1.expectedCashCents).isEqualTo(35_000L)
        assertThat(closed1.differenceCents).isEqualTo(0L)

        graph.activeContextHolder.switchContext(branchId = 1L, terminalId = terminal2Id).getOrThrow()
        val closed2 = graph.cashRepo.closeShift(countedCashCents = 35_000L, notes = "OK").getOrThrow()
        assertThat(closed2.expectedCashCents).isEqualTo(35_000L)
        assertThat(closed2.differenceCents).isEqualTo(0L)
        val movements2 = graph.cashShiftDao.getMovementsForShift(shift2Id)
        assertThat(movements2.any { it.type == CashMovementType.TERMINAL_TRANSFER_IN && it.amountCents == 15_000L }).isTrue()
    }
}
