package com.comerciopos.app.users

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.data.repository.AuthAndUserRepository
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.UserAccount
import com.comerciopos.app.domain.model.UserBranchAssignment
import com.comerciopos.app.domain.model.UserRole
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UsersUiState(
    val users: List<UserAccount> = emptyList(),
    val branches: List<BranchEntity> = emptyList(),
    val terminals: List<PosTerminalEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val currentUser: UserAccount? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UsersViewModel @Inject constructor(
    private val authRepository: AuthAndUserRepository,
    organizationRepository: OrganizationRepository,
    activeContextHolder: ActiveContextHolder,
    sessionManager: SessionManager
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val branchesFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeBranches(ctx.companyId)
    }

    private val terminalsFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeTerminals(ctx.companyId)
    }

    val uiState: StateFlow<UsersUiState> = combine(
        authRepository.observeUsers(),
        branchesFlow,
        terminalsFlow,
        authRepository.observeAuditLogs(200),
        sessionManager.currentUser,
        _statusMessage,
        _errorMessage
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val users = arr[0] as List<UserAccount>
        @Suppress("UNCHECKED_CAST")
        val branches = arr[1] as List<BranchEntity>
        @Suppress("UNCHECKED_CAST")
        val terminals = arr[2] as List<PosTerminalEntity>
        @Suppress("UNCHECKED_CAST")
        val logs = arr[3] as List<AuditLogEntity>
        val current = arr[4] as UserAccount?
        val statusMsg = arr[5] as String?
        val errMsg = arr[6] as String?

        UsersUiState(
            users = users,
            branches = branches,
            terminals = terminals,
            auditLogs = logs,
            currentUser = current,
            statusMessage = statusMsg,
            errorMessage = errMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UsersUiState()
    )

    fun observeActivityForUser(userId: Long) = authRepository.observeUserActivity(userId)

    fun createUser(
        username: String,
        fullName: String,
        password: String,
        role: UserRole,
        permissions: Set<PosPermission>,
        allBranchesAccess: Boolean,
        branchAssignments: List<UserBranchAssignment>
    ) {
        viewModelScope.launch {
            authRepository.createUser(
                username = username,
                fullName = fullName,
                password = password.toCharArray(),
                role = role,
                permissions = permissions,
                allBranchesAccess = allBranchesAccess,
                branchAssignments = branchAssignments
            ).fold(
                onSuccess = { _statusMessage.value = "Usuario '$username' creado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al crear usuario" }
            )
        }
    }

    fun updateUser(
        userId: Long,
        fullName: String,
        role: UserRole,
        permissions: Set<PosPermission>,
        isActive: Boolean,
        allBranchesAccess: Boolean,
        branchAssignments: List<UserBranchAssignment>
    ) {
        viewModelScope.launch {
            authRepository.updateUser(
                userId = userId,
                fullName = fullName,
                role = role,
                permissions = permissions,
                isActive = isActive,
                allBranchesAccess = allBranchesAccess,
                branchAssignments = branchAssignments
            ).fold(
                onSuccess = { _statusMessage.value = "Usuario actualizado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al actualizar usuario" }
            )
        }
    }

    fun resetPassword(userId: Long, temporaryPassword: String) {
        viewModelScope.launch {
            authRepository.resetPasswordByAdmin(userId, temporaryPassword.toCharArray(), true).fold(
                onSuccess = { _statusMessage.value = "Contraseña restablecida; se solicitará cambio al ingresar" },
                onFailure = { _errorMessage.value = it.message ?: "Error al restablecer contraseña" }
            )
        }
    }

    fun unlockUser(userId: Long) {
        viewModelScope.launch {
            authRepository.unlockUser(userId).fold(
                onSuccess = { _statusMessage.value = "Cuenta desbloqueada" },
                onFailure = { _errorMessage.value = it.message ?: "Error al desbloquear" }
            )
        }
    }

    fun deleteUser(userId: Long) {
        viewModelScope.launch {
            authRepository.deleteUser(userId).fold(
                onSuccess = { _statusMessage.value = "Usuario eliminado" },
                onFailure = { _errorMessage.value = it.message ?: "Error al eliminar usuario" }
            )
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}
