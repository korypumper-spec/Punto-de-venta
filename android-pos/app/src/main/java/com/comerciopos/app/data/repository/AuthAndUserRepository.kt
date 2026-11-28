package com.comerciopos.app.data.repository

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.BootstrapAdminInitializer
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.core.security.PasswordHasher
import com.comerciopos.app.database.TransactionRunner
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.UserBranchAccessDao
import com.comerciopos.app.database.dao.UserDao
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.UserBranchAccessEntity
import com.comerciopos.app.database.entity.UserEntity
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.UserAccount
import com.comerciopos.app.domain.model.UserBranchAssignment
import com.comerciopos.app.domain.model.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

sealed interface LoginResult {
    data class Success(val user: UserAccount, val requiresPasswordChange: Boolean) : LoginResult
    data class Locked(val remainingMinutes: Long) : LoginResult
    data class Error(val message: String) : LoginResult
}

@Singleton
class AuthAndUserRepository @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val userDao: UserDao,
    private val userBranchAccessDao: UserBranchAccessDao,
    private val auditLogDao: AuditLogDao,
    private val passwordHasher: PasswordHasher,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder,
    private val bootstrapAdminInitializer: BootstrapAdminInitializer
) {

    fun observeUsers(): Flow<List<UserAccount>> {
        val companyId = activeContextHolder.current.companyId
        return combine(
            userDao.observeByCompany(companyId),
            userBranchAccessDao.observeByCompany(companyId)
        ) { users, accessList ->
            val byUser = accessList.filter { it.isActive }.groupBy { it.userId }
            users.map { entity ->
                entity.toDomain(
                    byUser[entity.id].orEmpty().map {
                        UserBranchAssignment(
                            branchId = it.branchId,
                            posTerminalId = it.posTerminalId,
                            permissionsOverride = it.permissionsOverride
                        )
                    }
                )
            }
        }
    }

    fun observeAuditLogs(limit: Int = 200): Flow<List<AuditLogEntity>> =
        auditLogDao.observeRecent(activeContextHolder.current.companyId, limit)

    fun observeUserActivity(userId: Long): Flow<List<AuditLogEntity>> =
        auditLogDao.observeByUser(userId)

    suspend fun login(usernameInput: String, passwordChars: CharArray): LoginResult {
        bootstrapAdminInitializer.ensureInitialSetup()
        val username = usernameInput.trim()
        if (username.isBlank() || passwordChars.isEmpty()) {
            return LoginResult.Error("Ingresa usuario y contraseña")
        }

        val entity = userDao.findByUsername(username)
            ?: return LoginResult.Error("Usuario o contraseña incorrectos")

        if (!entity.isActive) {
            return LoginResult.Error("Esta cuenta está desactivada. Contacta al administrador.")
        }

        val now = System.currentTimeMillis()
        if (entity.lockedUntilEpochMillis != null && entity.lockedUntilEpochMillis > now) {
            val remainingMin = ((entity.lockedUntilEpochMillis - now) / 60_000L) + 1L
            return LoginResult.Locked(remainingMin)
        }

        val verified = passwordHasher.verify(passwordChars, entity.passwordSalt, entity.passwordHash)
        passwordChars.fill('\u0000')

        if (!verified) {
            val attempts = entity.failedAttempts + 1
            val lockUntil = if (attempts >= MAX_FAILED_ATTEMPTS) {
                now + LOCKOUT_DURATION_MS
            } else {
                null
            }
            userDao.update(
                entity.copy(
                    failedAttempts = attempts,
                    lockedUntilEpochMillis = lockUntil
                )
            )
            auditLogDao.insert(
                AuditLogEntity(
                    companyId = entity.companyId,
                    userId = entity.id,
                    username = entity.username,
                    action = if (lockUntil != null) "LOGIN_LOCKED" else "LOGIN_FAILED",
                    module = "AUTHENTICATION",
                    details = "Intento fallido #$attempts"
                )
            )
            return if (lockUntil != null) {
                LoginResult.Locked(LOCKOUT_DURATION_MS / 60_000L)
            } else {
                val remaining = MAX_FAILED_ATTEMPTS - attempts
                LoginResult.Error("Credenciales inválidas. Intentos restantes: $remaining")
            }
        }

        val updated = entity.copy(
            failedAttempts = 0,
            lockedUntilEpochMillis = null,
            lastLoginAtEpochMillis = now
        )
        userDao.update(updated)
        val assignments = userBranchAccessDao.getForUser(updated.id).map {
            UserBranchAssignment(
                branchId = it.branchId,
                posTerminalId = it.posTerminalId,
                permissionsOverride = it.permissionsOverride
            )
        }
        val domain = updated.toDomain(assignments)
        sessionManager.setSession(domain)
        val ctx = activeContextHolder.refreshContext()
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = updated.id,
                username = updated.username,
                action = "LOGIN_SUCCESS",
                module = "AUTHENTICATION",
                details = "Inicio de sesión exitoso (${updated.role.displayName}) en ${ctx.branchName} / ${ctx.posTerminalName}"
            )
        )
        return LoginResult.Success(domain, updated.mustChangePassword)
    }

    suspend fun changeOwnPassword(currentPassword: CharArray, newPassword: CharArray): Result<Unit> {
        val active = sessionManager.currentUser.value
            ?: return Result.failure(IllegalStateException("Sesión no iniciada"))
        val entity = userDao.findById(active.id)
            ?: return Result.failure(IllegalStateException("Usuario no encontrado"))

        if (!passwordHasher.verify(currentPassword, entity.passwordSalt, entity.passwordHash)) {
            currentPassword.fill('\u0000')
            newPassword.fill('\u0000')
            return Result.failure(IllegalArgumentException("La contraseña actual es incorrecta"))
        }
        currentPassword.fill('\u0000')

        val validationError = validatePasswordStrength(newPassword)
        if (validationError != null) {
            newPassword.fill('\u0000')
            return Result.failure(IllegalArgumentException(validationError))
        }
        if (passwordHasher.verify(newPassword, entity.passwordSalt, entity.passwordHash)) {
            newPassword.fill('\u0000')
            return Result.failure(IllegalArgumentException("La nueva contraseña debe ser diferente a la actual"))
        }

        val hashed = passwordHasher.hash(newPassword)
        newPassword.fill('\u0000')

        val updated = entity.copy(
            passwordSalt = hashed.saltBase64,
            passwordHash = hashed.hashBase64,
            mustChangePassword = false,
            version = entity.version + 1,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        userDao.update(updated)
        sessionManager.setSession(updated.toDomain(active.branchAssignments))
        val ctx = activeContextHolder.current
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = updated.id,
                username = updated.username,
                action = "PASSWORD_CHANGED",
                module = "AUTHENTICATION",
                details = "Contraseña actualizada por el usuario"
            )
        )
        return Result.success(Unit)
    }

    suspend fun createUser(
        username: String,
        fullName: String,
        password: CharArray,
        role: UserRole,
        permissions: Set<PosPermission>,
        allBranchesAccess: Boolean = false,
        branchAssignments: List<UserBranchAssignment> = emptyList()
    ): Result<Long> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_USERS)) {
            password.fill('\u0000')
            return Result.failure(SecurityException("Sin permiso para administrar usuarios"))
        }
        if (role == UserRole.MASTER_ADMIN) {
            password.fill('\u0000')
            return Result.failure(IllegalArgumentException("Solo puede existir un Administrador Maestro"))
        }
        val cleanUsername = username.trim()
        if (cleanUsername.length < 3) {
            password.fill('\u0000')
            return Result.failure(IllegalArgumentException("El nombre de usuario debe tener al menos 3 caracteres"))
        }
        if (fullName.trim().isBlank()) {
            password.fill('\u0000')
            return Result.failure(IllegalArgumentException("El nombre completo es obligatorio"))
        }
        if (userDao.findByUsername(cleanUsername) != null) {
            password.fill('\u0000')
            return Result.failure(IllegalArgumentException("El usuario '$cleanUsername' ya existe"))
        }
        val pwdError = validatePasswordStrength(password)
        if (pwdError != null) {
            password.fill('\u0000')
            return Result.failure(IllegalArgumentException(pwdError))
        }

        val ctx = activeContextHolder.current
        val effectiveAssignments = if (!allBranchesAccess && branchAssignments.isEmpty()) {
            listOf(UserBranchAssignment(branchId = ctx.branchId, posTerminalId = null))
        } else {
            branchAssignments
        }

        val hashed = passwordHasher.hash(password)
        password.fill('\u0000')

        val id = transactionRunner.runInTransaction {
            val userId = userDao.insert(
                UserEntity(
                    companyId = ctx.companyId,
                    username = cleanUsername,
                    fullName = fullName.trim(),
                    passwordSalt = hashed.saltBase64,
                    passwordHash = hashed.hashBase64,
                    role = role,
                    permissions = permissions,
                    allBranchesAccess = allBranchesAccess,
                    isActive = true,
                    mustChangePassword = false
                )
            )
            if (effectiveAssignments.isNotEmpty()) {
                userBranchAccessDao.insertAll(
                    effectiveAssignments.map {
                        UserBranchAccessEntity(
                            companyId = ctx.companyId,
                            userId = userId,
                            branchId = it.branchId,
                            posTerminalId = it.posTerminalId,
                            permissionsOverride = it.permissionsOverride
                        )
                    }
                )
            }
            auditLogDao.insert(
                AuditLogEntity(
                    companyId = ctx.companyId,
                    branchId = ctx.branchId,
                    posTerminalId = ctx.posTerminalId,
                    userId = actor.id,
                    username = actor.username,
                    action = "USER_CREATED",
                    module = "USERS",
                    details = "Creó usuario '$cleanUsername' (${role.displayName}, todasSucursales=$allBranchesAccess)"
                )
            )
            userId
        }
        return Result.success(id)
    }

    suspend fun updateUser(
        userId: Long,
        fullName: String,
        role: UserRole,
        permissions: Set<PosPermission>,
        isActive: Boolean,
        allBranchesAccess: Boolean? = null,
        branchAssignments: List<UserBranchAssignment>? = null
    ): Result<Unit> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_USERS)) {
            return Result.failure(SecurityException("Sin permiso para administrar usuarios"))
        }
        val target = userDao.findById(userId)
            ?: return Result.failure(IllegalArgumentException("Usuario no encontrado"))

        if (target.role == UserRole.MASTER_ADMIN) {
            if (!isActive || role != UserRole.MASTER_ADMIN) {
                return Result.failure(IllegalArgumentException("El Administrador Maestro no puede desactivarse ni degradarse"))
            }
        } else if (role == UserRole.MASTER_ADMIN) {
            return Result.failure(IllegalArgumentException("No se puede asignar el rol de Administrador Maestro"))
        }

        val finalPermissions = if (target.role == UserRole.MASTER_ADMIN) {
            PosPermission.entries.toSet()
        } else {
            permissions
        }
        val finalAllBranches = if (target.role == UserRole.MASTER_ADMIN) true else (allBranchesAccess ?: target.allBranchesAccess)
        val ctx = activeContextHolder.current

        transactionRunner.runInTransaction {
            val updated = target.copy(
                fullName = fullName.trim().ifBlank { target.fullName },
                role = role,
                permissions = finalPermissions,
                allBranchesAccess = finalAllBranches,
                isActive = isActive,
                version = target.version + 1,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
            userDao.update(updated)

            if (branchAssignments != null) {
                userBranchAccessDao.deleteForUser(updated.id)
                if (branchAssignments.isNotEmpty()) {
                    userBranchAccessDao.insertAll(
                        branchAssignments.map {
                            UserBranchAccessEntity(
                                companyId = updated.companyId,
                                userId = updated.id,
                                branchId = it.branchId,
                                posTerminalId = it.posTerminalId,
                                permissionsOverride = it.permissionsOverride
                            )
                        }
                    )
                }
            }

            if (actor.id == updated.id) {
                val assignments = userBranchAccessDao.getForUser(updated.id).map {
                    UserBranchAssignment(it.branchId, it.posTerminalId, it.permissionsOverride)
                }
                sessionManager.setSession(updated.toDomain(assignments))
            }

            auditLogDao.insert(
                AuditLogEntity(
                    companyId = ctx.companyId,
                    branchId = ctx.branchId,
                    posTerminalId = ctx.posTerminalId,
                    userId = actor.id,
                    username = actor.username,
                    action = "USER_UPDATED",
                    module = "USERS",
                    details = "Actualizó usuario '${target.username}' (activo=$isActive, rol=${role.displayName})"
                )
            )
        }
        return Result.success(Unit)
    }

    suspend fun resetPasswordByAdmin(targetUserId: Long, temporaryPassword: CharArray, forceChangeOnLogin: Boolean = true): Result<Unit> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_USERS)) {
            temporaryPassword.fill('\u0000')
            return Result.failure(SecurityException("Sin permiso para restablecer contraseñas"))
        }
        val target = userDao.findById(targetUserId) ?: run {
            temporaryPassword.fill('\u0000')
            return Result.failure(IllegalArgumentException("Usuario no encontrado"))
        }
        if (target.role == UserRole.MASTER_ADMIN && actor.role != UserRole.MASTER_ADMIN) {
            temporaryPassword.fill('\u0000')
            return Result.failure(SecurityException("Solo el Administrador Maestro puede restablecer su propia contraseña"))
        }
        val err = validatePasswordStrength(temporaryPassword)
        if (err != null) {
            temporaryPassword.fill('\u0000')
            return Result.failure(IllegalArgumentException(err))
        }
        val hashed = passwordHasher.hash(temporaryPassword)
        temporaryPassword.fill('\u0000')

        userDao.update(
            target.copy(
                passwordSalt = hashed.saltBase64,
                passwordHash = hashed.hashBase64,
                mustChangePassword = forceChangeOnLogin,
                failedAttempts = 0,
                lockedUntilEpochMillis = null,
                version = target.version + 1,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
        )
        val ctx = activeContextHolder.current
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor.id,
                username = actor.username,
                action = "PASSWORD_RECOVERY",
                module = "USERS",
                details = "Restableció acceso para '${target.username}'"
            )
        )
        return Result.success(Unit)
    }

    suspend fun unlockUser(targetUserId: Long): Result<Unit> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_USERS)) {
            return Result.failure(SecurityException("Sin permiso para desbloquear usuarios"))
        }
        val target = userDao.findById(targetUserId)
            ?: return Result.failure(IllegalArgumentException("Usuario no encontrado"))
        userDao.update(target.copy(failedAttempts = 0, lockedUntilEpochMillis = null))
        val ctx = activeContextHolder.current
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor.id,
                username = actor.username,
                action = "USER_UNLOCKED",
                module = "USERS",
                details = "Desbloqueó la cuenta '${target.username}'"
            )
        )
        return Result.success(Unit)
    }

    suspend fun deleteUser(targetUserId: Long): Result<Unit> {
        val actor = sessionManager.requireUser()
        if (!actor.hasPermission(PosPermission.MANAGE_USERS)) {
            return Result.failure(SecurityException("Sin permiso para eliminar usuarios"))
        }
        val target = userDao.findById(targetUserId)
            ?: return Result.failure(IllegalArgumentException("Usuario no encontrado"))
        if (target.role == UserRole.MASTER_ADMIN) {
            return Result.failure(IllegalStateException("El Administrador Maestro no puede ser eliminado"))
        }
        if (target.id == actor.id) {
            return Result.failure(IllegalStateException("No puedes eliminar tu propia sesión activa"))
        }
        userDao.deleteById(target.id)
        val ctx = activeContextHolder.current
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor.id,
                username = actor.username,
                action = "USER_DELETED",
                module = "USERS",
                details = "Eliminó usuario '${target.username}'"
            )
        )
        return Result.success(Unit)
    }

    suspend fun logAction(action: String, module: String, details: String) {
        val actor = sessionManager.currentUser.value
        val ctx = activeContextHolder.current
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor?.id,
                username = actor?.username ?: "system",
                action = action,
                module = module,
                details = details
            )
        )
    }

    fun logout() {
        sessionManager.clearSession()
    }

    private fun validatePasswordStrength(password: CharArray): String? {
        if (password.size < 6) return "La contraseña debe tener al menos 6 caracteres"
        return null
    }

    companion object {
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 5 * 60_000L
    }
}

fun UserEntity.toDomain(assignments: List<UserBranchAssignment> = emptyList()): UserAccount = UserAccount(
    id = id,
    globalId = globalId,
    companyId = companyId,
    username = username,
    fullName = fullName,
    role = role,
    permissions = permissions,
    allBranchesAccess = allBranchesAccess,
    branchAssignments = assignments,
    isActive = isActive,
    mustChangePassword = mustChangePassword,
    failedAttempts = failedAttempts,
    lockedUntilEpochMillis = lockedUntilEpochMillis,
    lastLoginAtEpochMillis = lastLoginAtEpochMillis,
    createdAtEpochMillis = createdAtEpochMillis
)
