package com.example.runtime.ui.auth

import android.app.Application
import android.util.Patterns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.R
import com.example.runtime.data.auth.GuestTrialStorage
import com.example.runtime.data.auth.TokenStorage
import com.example.runtime.data.repository.AuthRepository
import com.example.runtime.data.telemetry.Telemetry
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val error: UiText? = null,
)

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AuthRepository(TokenStorage(application))
    private val guestTrialStorage = GuestTrialStorage(application)

    var uiState by mutableStateOf(AuthUiState())
        private set

    var isLoggedIn by mutableStateOf(false)
        private set

    var isGuestTrialUsed by mutableStateOf(false)
        private set

    fun markGuestTrialUsed() {
        if (isLoggedIn || isGuestTrialUsed) return
        isGuestTrialUsed = true
        viewModelScope.launch { guestTrialStorage.markTrialUsed() }
    }

    fun login(email: String, password: String, onSuccess: () -> Unit) {
        if (email.isBlank() || password.isEmpty()) {
            uiState = AuthUiState(error = UiText.Resource(R.string.error_email_password_required))
            return
        }
        authenticate(onSuccess) { repository.login(email.trim(), password) }
    }

    fun checkAccount(email: String, password: String, passwordConfirm: String): Boolean {
        val error = accountError(email, password, passwordConfirm)
        uiState = AuthUiState(error = error?.let { UiText.Resource(it) })
        return error == null
    }

    fun register(
        email: String,
        password: String,
        passwordConfirm: String,
        onSuccess: () -> Unit,
        displayName: String = "",
    ) {
        if (!checkAccount(email, password, passwordConfirm)) return
        authenticate(onSuccess) { repository.register(email.trim(), password, displayName.trim()) }
    }

    private fun accountError(email: String, password: String, passwordConfirm: String): Int? = when {
        email.isBlank() || password.isEmpty() || passwordConfirm.isEmpty() -> R.string.error_all_fields_required
        !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> R.string.error_email_invalid
        password.length < MIN_PASSWORD_LENGTH -> R.string.error_password_short
        password != passwordConfirm -> R.string.error_password_mismatch
        else -> null
    }

    fun googleLogin(idToken: String, onSuccess: () -> Unit) {
        authenticate(onSuccess) { repository.googleLogin(idToken) }
    }

    fun showError(message: UiText) {
        uiState = AuthUiState(error = message)
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            val token = repository.clearSession()
            uiState = AuthUiState()
            isLoggedIn = false
            onDone()
            token?.let { repository.revokeToken(it) }
        }
    }

    fun onSessionExpired(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.clearSession()
            uiState = AuthUiState(error = UiText.Resource(R.string.error_auth_required))
            isLoggedIn = false
            onDone()
        }
    }

    fun clearError() {
        uiState = uiState.copy(error = null)
    }

    fun restoreSession(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            isGuestTrialUsed = guestTrialStorage.isTrialUsed()
            isLoggedIn = repository.restoreSession()
            onResult(isLoggedIn)
        }
    }

    private fun authenticate(
        onSuccess: () -> Unit,
        request: suspend () -> Unit,
    ) {
        if (uiState.isLoading) return
        uiState = AuthUiState(isLoading = true)
        val startedAt = Telemetry.startTime()
        Telemetry.track("authentication", "started")
        viewModelScope.launch {
            try {
                request()
                Telemetry.track("authentication", "succeeded", Telemetry.startTime() - startedAt)
                uiState = AuthUiState()
                isLoggedIn = true
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Telemetry.track("authentication", "failed", Telemetry.startTime() - startedAt, Telemetry.failureCategory(e))
                uiState = AuthUiState(error = e.toUiText())
            }
        }
    }

    companion object {
        private const val MIN_PASSWORD_LENGTH = 8
    }
}
