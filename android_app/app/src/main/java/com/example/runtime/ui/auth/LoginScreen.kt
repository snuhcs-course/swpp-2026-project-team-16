package com.example.runtime.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.example.runtime.R
import com.example.runtime.ui.theme.Spacing

// 3. Login Screen (화면 3)
@Composable
fun LoginScreen(
    authViewModel: AuthViewModel,
    onLoginSuccess: () -> Unit,
    onSignUpClick: () -> Unit,
    onForgotPassword: () -> Unit,
    onNotNow: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val uiState = authViewModel.uiState

    fun leave() {
        authViewModel.clearError()
        onNotNow()
    }

    BackHandler(onBack = ::leave)

    AuthLayout(title = stringResource(R.string.title_log_in)) {
        AuthTextField(
            value = email,
            onValueChange = { email = it },
            label = stringResource(R.string.label_email),
            keyboardType = KeyboardType.Email
        )
        Spacer(modifier = Modifier.height(Spacing.m))
        PasswordField(value = password, onValueChange = { password = it }, label = stringResource(R.string.label_password))
        TextButton(
            onClick = {
                authViewModel.clearError()
                onForgotPassword()
            },
            enabled = !uiState.isLoading,
            modifier = Modifier.align(Alignment.End)
        ) {
            Text(stringResource(R.string.forgot_password))
        }
        Spacer(modifier = Modifier.height(Spacing.s))
        PrimaryAuthButton(
            text = stringResource(R.string.action_log_in),
            isLoading = uiState.isLoading,
            error = uiState.error,
            onClick = { authViewModel.login(email, password, onLoginSuccess) }
        )
        OrDivider()
        GoogleSignInButton(
            authViewModel = authViewModel,
            enabled = !uiState.isLoading,
            onSuccess = onLoginSuccess
        )
        Spacer(modifier = Modifier.height(Spacing.s))
        TextButton(
            onClick = {
                authViewModel.clearError()
                onSignUpClick()
            },
            enabled = !uiState.isLoading
        ) {
            Text(stringResource(R.string.switch_to_sign_up))
        }
        TextButton(onClick = ::leave, enabled = !uiState.isLoading) {
            Text(stringResource(R.string.action_not_now))
        }
    }
}
