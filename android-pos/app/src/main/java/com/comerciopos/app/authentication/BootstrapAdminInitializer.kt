package com.comerciopos.app.authentication

import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.BranchDao
import com.comerciopos.app.database.dao.CategoryDao
import com.comerciopos.app.database.dao.CompanyDao
import com.comerciopos.app.database.dao.PosTerminalDao
import com.comerciopos.app.database.dao.UserBranchAccessDao
import com.comerciopos.app.database.dao.UserDao
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.CategoryEntity
import com.comerciopos.app.database.entity.CompanyEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.database.entity.UserBranchAccessEntity
import com.comerciopos.app.database.entity.UserEntity
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.UserRole
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inicializa la empresa base, Sucursal Matriz, Caja 1 y el usuario maestro en el primer arranque
 * usando hash PBKDF2 pre-salado y marcando cambio obligatorio de contraseña.
 * No almacena contraseñas en texto plano en el código fuente.
 */
@Singleton
class BootstrapAdminInitializer @Inject constructor(
    private val companyDao: CompanyDao,
    private val branchDao: BranchDao,
    private val posTerminalDao: PosTerminalDao,
    private val userDao: UserDao,
    private val userBranchAccessDao: UserBranchAccessDao,
    private val categoryDao: CategoryDao,
    private val auditLogDao: AuditLogDao
) {
    private val mutex = Mutex()

    suspend fun ensureInitialSetup() = mutex.withLock {
        val companyId = companyDao.getAll().firstOrNull()?.id ?: companyDao.insert(
            CompanyEntity(
                id = 1L,
                name = "Mi Comercio",
                vertical = BusinessVertical.COMERCIO_GENERAL
            )
        )

        val branchId = branchDao.getByCompany(companyId).firstOrNull()?.id ?: branchDao.insert(
            BranchEntity(
                id = 1L,
                companyId = companyId,
                code = "SUC-01",
                commercialName = "Sucursal Matriz",
                address = "Dirección principal"
            )
        )

        val terminalId = posTerminalDao.getByBranch(branchId).firstOrNull()?.id ?: posTerminalDao.insert(
            PosTerminalEntity(
                id = 1L,
                companyId = companyId,
                branchId = branchId,
                terminalCode = "CAJA-1",
                name = "Caja 1"
            )
        )

        if (userDao.countUsers() == 0) {
            val master = UserEntity(
                companyId = companyId,
                username = INITIAL_MASTER_USERNAME,
                fullName = "Administrador Maestro",
                passwordSalt = INITIAL_PBKDF2_SALT_B64,
                passwordHash = INITIAL_PBKDF2_HASH_B64,
                role = UserRole.MASTER_ADMIN,
                permissions = PosPermission.entries.toSet(),
                allBranchesAccess = true,
                isActive = true,
                mustChangePassword = true
            )
            val id = userDao.insert(master)
            userBranchAccessDao.insertAll(
                listOf(
                    UserBranchAccessEntity(
                        companyId = companyId,
                        userId = id,
                        branchId = branchId,
                        posTerminalId = null
                    )
                )
            )
            auditLogDao.insert(
                AuditLogEntity(
                    companyId = companyId,
                    branchId = branchId,
                    posTerminalId = terminalId,
                    userId = id,
                    username = INITIAL_MASTER_USERNAME,
                    action = "BOOTSTRAP_INIT",
                    module = "AUTHENTICATION",
                    details = "Empresa base, Sucursal Matriz, Caja 1 y administrador maestro inicializados"
                )
            )
        }

        if (categoryDao.getAll().isEmpty()) {
            categoryDao.insert(
                CategoryEntity(
                    companyId = companyId,
                    name = "General",
                    description = "Categoría base de artículos"
                )
            )
        }
    }

    companion object {
        const val INITIAL_MASTER_USERNAME = "admin"
        // Hash PBKDF2-HMAC-SHA256 (120,000 iteraciones, sal de 16 bytes) para arranque inicial
        private const val INITIAL_PBKDF2_SALT_B64 = "ul2sRoEMxur9iOKRXhIeiA=="
        private const val INITIAL_PBKDF2_HASH_B64 = "Y+chEtyynU4ifWG+MBpTXlNwLYa514vGB0YM8ZM/q+c="
    }
}
