package com.comerciopos.app.authentication

import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.UserAccount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionManager @Inject constructor() {

    private val _currentUser = MutableStateFlow<UserAccount?>(null)
    val currentUser: StateFlow<UserAccount?> = _currentUser.asStateFlow()

    fun setSession(user: UserAccount) {
        _currentUser.value = user
    }

    fun clearSession() {
        _currentUser.value = null
    }

    fun requireUser(): UserAccount {
        return _currentUser.value ?: throw IllegalStateException("No hay sesión activa")
    }

    fun hasPermission(permission: PosPermission, branchId: Long? = null): Boolean {
        return _currentUser.value?.hasPermission(permission, branchId) == true
    }
}
