package com.chowdash.customer.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.supabase.AuthRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode {
    SIGN_IN,
    SIGN_UP,
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.SIGN_IN,
    val email: String = "",
    val password: String = "",
    val fullName: String = "",
    val phone: String = "",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface AuthEvent {
    data class AuthSuccess(val returnToCheckout: Boolean) : AuthEvent
}

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val returnToCheckout: Boolean,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _events = Channel<AuthEvent>(Channel.BUFFERED)
    val events: Flow<AuthEvent> = _events.receiveAsFlow()

    fun setMode(mode: AuthMode) {
        _uiState.update { it.copy(mode = mode, errorMessage = null) }
    }

    fun onEmailChange(value: String) {
        _uiState.update { it.copy(email = value, errorMessage = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun onFullNameChange(value: String) {
        _uiState.update { it.copy(fullName = value, errorMessage = null) }
    }

    fun onPhoneChange(value: String) {
        _uiState.update { it.copy(phone = value, errorMessage = null) }
    }

    fun submit() {
        val snapshot = _uiState.value
        if (snapshot.isSubmitting) return

        val validationError = validate(snapshot)
        if (validationError != null) {
            _uiState.update { it.copy(errorMessage = validationError) }
            return
        }

        val cleanEmail = snapshot.email.trim()
        val cleanName = snapshot.fullName.trim()
        val cleanPhone = snapshot.phone.trim()

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }

            val result = when (snapshot.mode) {
                AuthMode.SIGN_IN -> authRepository.signIn(
                    email = cleanEmail,
                    password = snapshot.password,
                )
                AuthMode.SIGN_UP -> authRepository.signUp(
                    email = cleanEmail,
                    password = snapshot.password,
                    fullName = cleanName,
                    phone = cleanPhone,
                )
            }

            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _events.send(AuthEvent.AuthSuccess(returnToCheckout = returnToCheckout))
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = error.message ?: "Authentication failed. Please try again.",
                        )
                    }
                },
            )
        }
    }

    private fun validate(state: AuthUiState): String? {
        if (state.mode == AuthMode.SIGN_UP) {
            if (state.fullName.isBlank()) {
                return "Please enter your full name."
            }
            if (state.phone.isBlank()) {
                return "Please enter your phone number."
            }
        }
        val cleanEmail = state.email.trim()
        if (!EMAIL_REGEX.matches(cleanEmail)) {
            return "Please enter a valid email address."
        }
        if (state.password.length < MIN_PASSWORD_LENGTH) {
            return "Password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        return null
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6
        val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
