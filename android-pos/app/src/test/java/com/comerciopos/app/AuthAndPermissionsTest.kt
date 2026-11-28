package com.comerciopos.app

import com.comerciopos.app.data.repository.LoginResult
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.UserBranchAssignment
import com.comerciopos.app.domain.model.UserRole
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class AuthAndPermissionsTest {

    private lateinit var graph: TestPosGraph

    @Before
    fun setup() {
        graph = TestPosGraph()
    }

    @Test
    fun `initial admin login succeeds and forces password change`() = runTest {
        val result = graph.authRepo.login("admin", "123456".toCharArray())
        assertThat(result).isInstanceOf(LoginResult.Success::class.java)
        val success = result as LoginResult.Success
        assertThat(success.requiresPasswordChange).isTrue()
        assertThat(success.user.role).isEqualTo(UserRole.MASTER_ADMIN)
        assertThat(success.user.allBranchesAccess).isTrue()
        assertThat(success.user.permissions).containsExactlyElementsIn(PosPermission.entries)
        assertThat(graph.activeContextHolder.current.branchName).isEqualTo("Sucursal Matriz")
        assertThat(graph.activeContextHolder.current.posTerminalName).isEqualTo("Caja 1")
    }

    @Test
    fun `mandatory password change invalidates initial credential`() = runTest {
        graph.authRepo.login("admin", "123456".toCharArray())
        val changeResult = graph.authRepo.changeOwnPassword(
            "123456".toCharArray(),
            "ClaveSegura2026".toCharArray()
        )
        assertThat(changeResult.isSuccess).isTrue()

        graph.authRepo.logout()
        val oldAttempt = graph.authRepo.login("admin", "123456".toCharArray())
        assertThat(oldAttempt).isInstanceOf(LoginResult.Error::class.java)

        val newAttempt = graph.authRepo.login("admin", "ClaveSegura2026".toCharArray())
        assertThat(newAttempt).isInstanceOf(LoginResult.Success::class.java)
        assertThat((newAttempt as LoginResult.Success).requiresPasswordChange).isFalse()
    }

    @Test
    fun `five failed logins lock account temporarily`() = runTest {
        repeat(4) {
            val res = graph.authRepo.login("admin", "wrong".toCharArray())
            assertThat(res).isInstanceOf(LoginResult.Error::class.java)
        }
        val fifth = graph.authRepo.login("admin", "wrong".toCharArray())
        assertThat(fifth).isInstanceOf(LoginResult.Locked::class.java)
    }

    @Test
    fun `master admin cannot be deleted and cashier lacks admin permissions`() = runTest {
        graph.authRepo.login("admin", "123456".toCharArray())
        graph.authRepo.changeOwnPassword("123456".toCharArray(), "Master99!".toCharArray())

        val cashierId = graph.authRepo.createUser(
            username = "cajero1",
            fullName = "Juan Cajero",
            password = "Caja1234".toCharArray(),
            role = UserRole.CASHIER,
            permissions = PosPermission.defaultsForRole(UserRole.CASHIER),
            allBranchesAccess = false,
            branchAssignments = listOf(UserBranchAssignment(branchId = 1L, posTerminalId = 1L))
        ).getOrThrow()

        val masterId = graph.userDao.findByUsername("admin")!!.id
        val deleteMasterResult = graph.authRepo.deleteUser(masterId)
        assertThat(deleteMasterResult.isFailure).isTrue()

        graph.authRepo.logout()
        val cashierLogin = graph.authRepo.login("cajero1", "Caja1234".toCharArray()) as LoginResult.Success
        assertThat(cashierLogin.user.hasPermission(PosPermission.MAKE_SALES, 1L)).isTrue()
        assertThat(cashierLogin.user.hasPermission(PosPermission.MANAGE_USERS, 1L)).isFalse()
        assertThat(cashierLogin.user.canAccessBranch(1L)).isTrue()
        assertThat(cashierLogin.user.canAccessBranch(2L)).isFalse()

        val unauthorizedCreate = graph.authRepo.createUser(
            username = "otro",
            fullName = "Otro",
            password = "Password1".toCharArray(),
            role = UserRole.CASHIER,
            permissions = emptySet()
        )
        assertThat(unauthorizedCreate.isFailure).isTrue()
        assertThat(cashierId).isGreaterThan(0L)
    }
}
