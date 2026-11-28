package com.comerciopos.app.authentication

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comerciopos.app.data.repository.AuthAndUserRepository
import com.comerciopos.app.data.repository.LoginResult
import com.comerciopos.app.domain.model.UserAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val authenticatedUser: UserAccount? = null,
    val requiresPasswordChange: Boolean = false
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthAndUserRepository,
    sessionManager: SessionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    val currentSession: StateFlow<UserAccount?> = sessionManager.currentUser

    fun login(username: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val result = authRepository.login(username, password.toCharArray())) {
                is LoginResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            authenticatedUser = result.user,
                            requiresPasswordChange = result.requiresPasswordChange
                        )
                    }
                }
                is LoginResult.Locked -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Usuario bloqueado temporalmente por intentos fallidos. Intenta en ${result.remainingMinutes} min."
                        )
                    }
                }
                is LoginResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                }
            }
        }
    }

    fun completeMandatoryPasswordChange(currentPassword: String, newPassword: String, confirmPassword: String) {
        if (newPassword != confirmPassword) {
            _uiState.update { it.copy(errorMessage = "Las contraseñas nuevas no coinciden") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = authRepository.changeOwnPassword(
                currentPassword.toCharArray(),
                newPassword.toCharArray()
            )
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            requiresPasswordChange = false,
                            infoMessage = "Contraseña actualizada correctamente"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Error al cambiar contraseña")
                    }
                }
            )
        }
    }

    fun logout() {
        authRepository.logout()
        _uiState.value = AuthUiState()
    }
}
