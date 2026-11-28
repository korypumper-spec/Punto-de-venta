package com.comerciopos.app.authentication

import com.comerciopos.app.database.dao.BranchDao
import com.comerciopos.app.database.dao.CompanyDao
import com.comerciopos.app.database.dao.PosTerminalDao
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.BusinessVertical
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

interface ContextPreferencesStore {
    suspend fun getSavedContextIds(): Triple<Long, Long, Long>
    suspend fun saveActiveContext(companyId: Long, branchId: Long, terminalId: Long)
}

@Singleton
class ActiveContextHolder @Inject constructor(
    private val companyDao: CompanyDao,
    private val branchDao: BranchDao,
    private val posTerminalDao: PosTerminalDao,
    private val sessionManager: SessionManager,
    private val preferencesStore: ContextPreferencesStore
) {
    private val _context = MutableStateFlow(ActivePosContext())
    val activeContext: StateFlow<ActivePosContext> = _context.asStateFlow()

    val current: ActivePosContext get() = _context.value

    suspend fun refreshContext(): ActivePosContext {
        val (savedCompanyId, savedBranchId, savedTerminalId) = preferencesStore.getSavedContextIds()
        val user = sessionManager.currentUser.value

        val companies = companyDao.getAll().filter { it.isActive }
        val company = companies.firstOrNull { it.id == (user?.companyId ?: savedCompanyId) }
            ?: companies.firstOrNull()

        val companyId = company?.id ?: 1L
        val allBranches = branchDao.getByCompany(companyId).filter { it.isActive }
        val allowedBranches = if (user != null) {
            allBranches.filter { user.canAccessBranch(it.id) }
        } else {
            allBranches
        }
        val branch = allowedBranches.firstOrNull { it.id == savedBranchId }
            ?: allowedBranches.firstOrNull()
            ?: allBranches.firstOrNull()

        val branchId = branch?.id ?: 1L
        val allTerminals = posTerminalDao.getByBranch(branchId).filter { it.isActive }
        val allowedTerminals = if (user != null) {
            allTerminals.filter { user.canAccessTerminal(branchId, it.id) }
        } else {
            allTerminals
        }
        val terminal = allowedTerminals.firstOrNull { it.id == savedTerminalId }
            ?: allowedTerminals.firstOrNull()
            ?: allTerminals.firstOrNull()

        val resolved = ActivePosContext(
            companyId = companyId,
            companyGlobalId = company?.globalId.orEmpty(),
            companyName = company?.name ?: "Mi Comercio",
            branchId = branchId,
            branchGlobalId = branch?.globalId.orEmpty(),
            branchName = branch?.commercialName ?: "Sucursal Matriz",
            posTerminalId = terminal?.id ?: 1L,
            posTerminalGlobalId = terminal?.globalId.orEmpty(),
            posTerminalName = terminal?.name ?: "Caja 1",
            vertical = company?.vertical ?: BusinessVertical.COMERCIO_GENERAL
        )
        _context.value = resolved
        preferencesStore.saveActiveContext(resolved.companyId, resolved.branchId, resolved.posTerminalId)
        return resolved
    }

    suspend fun switchContext(branchId: Long, terminalId: Long? = null): Result<ActivePosContext> {
        val user = sessionManager.requireUser()
        val branch = branchDao.findById(branchId)
            ?: return Result.failure(IllegalArgumentException("Sucursal no encontrada"))
        if (!branch.isActive) {
            return Result.failure(IllegalStateException("La sucursal '${branch.commercialName}' está desactivada"))
        }
        if (branch.companyId != user.companyId) {
            return Result.failure(SecurityException("No puedes cambiar a una sucursal de otra empresa"))
        }
        if (!user.canAccessBranch(branch.id)) {
            return Result.failure(SecurityException("Tu usuario no tiene acceso a '${branch.commercialName}'"))
        }

        val terminals = posTerminalDao.getByBranch(branch.id).filter { it.isActive }
        val targetTerminal = if (terminalId != null) {
            terminals.firstOrNull { it.id == terminalId }
                ?: return Result.failure(IllegalArgumentException("Punto de venta no encontrado o inactivo"))
        } else {
            terminals.firstOrNull { user.canAccessTerminal(branch.id, it.id) }
                ?: return Result.failure(IllegalStateException("No hay puntos de venta activos asignados en esta sucursal"))
        }

        if (!user.canAccessTerminal(branch.id, targetTerminal.id)) {
            return Result.failure(SecurityException("Sin acceso al punto de venta '${targetTerminal.name}'"))
        }

        preferencesStore.saveActiveContext(branch.companyId, branch.id, targetTerminal.id)
        return Result.success(refreshContext())
    }
}
