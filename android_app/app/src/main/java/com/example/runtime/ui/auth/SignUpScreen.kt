package com.example.runtime.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.runtime.R
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.theme.Spacing

private enum class SignUpStep { PROFILE, ACCOUNT }

@Composable
fun SignUpScreen(
    authViewModel: AuthViewModel,
    onSignUpSuccess: () -> Unit,
    onLogInClick: () -> Unit,
    signUpViewModel: SignUpViewModel = viewModel(),
) {
    var step by rememberSaveable { mutableStateOf(SignUpStep.PROFILE) }
    var username by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordConfirm by remember { mutableStateOf("") }
    var profileError by remember { mutableStateOf<UiText?>(null) }
    val uiState = authViewModel.uiState

    LaunchedEffect(username) { signUpViewModel.checkUsername(username) }
    LaunchedEffect(nickname) { signUpViewModel.checkNickname(nickname) }

    val usernameStatus = signUpViewModel.usernameStatus
    val nicknameStatus = signUpViewModel.nicknameStatus(username, nickname)

    fun goToLogIn() {
        authViewModel.clearError()
        onLogInClick()
    }

    fun continueToAccount() {
        profileError = when {
            username.isBlank() -> UiText.Resource(R.string.error_username_required)
            usernameStatus == NameStatus.Taken || nicknameStatus == NameStatus.Taken -> null
            else -> {
                authViewModel.clearError()
                step = SignUpStep.ACCOUNT
                null
            }
        }
    }

    BackHandler {
        if (step == SignUpStep.ACCOUNT) {
            authViewModel.clearError()
            step = SignUpStep.PROFILE
        } else {
            goToLogIn()
        }
    }

    AuthLayout(title = stringResource(R.string.title_sign_up)) {
        StepIndicator(current = step)
        Spacer(modifier = Modifier.height(Spacing.l))
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
            },
            label = "signUpStep"
        ) { current ->
            Column(modifier = Modifier.fillMaxWidth()) {
                when (current) {
                    SignUpStep.PROFILE -> ProfileStep(
                        username = username,
                        onUsernameChange = {
                            username = it.replace("\n", "")
                            profileError = null
                        },
                        usernameStatus = usernameStatus,
                        nickname = nickname,
                        onNicknameChange = { nickname = it.take(MAX_NICKNAME_LENGTH).replace("\n", "") },
                        nicknameStatus = nicknameStatus,
                        error = profileError,
                        isLoading = uiState.isLoading,
                        googleError = uiState.error,
                        authViewModel = authViewModel,
                        onNext = ::continueToAccount,
                        onSignUpSuccess = onSignUpSuccess,
                        onLogIn = ::goToLogIn,
                    )
                    SignUpStep.ACCOUNT -> AccountStep(
                        email = email,
                        onEmailChange = { email = it },
                        password = password,
                        onPasswordChange = { password = it },
                        passwordConfirm = passwordConfirm,
                        onPasswordConfirmChange = { passwordConfirm = it },
                        isLoading = uiState.isLoading,
                        error = uiState.error,
                        onSubmit = {
                            authViewModel.register(username, email, password, passwordConfirm, onSignUpSuccess, nickname)
                        },
                        onBack = {
                            authViewModel.clearError()
                            step = SignUpStep.PROFILE
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StepIndicator(current: SignUpStep) {
    val labels = listOf(R.string.signup_step_profile, R.string.signup_step_account)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SignUpStep.entries.forEachIndexed { index, step ->
            val reached = step.ordinal <= current.ordinal
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(
                            if (reached) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                )
                Text(
                    stringResource(R.string.signup_step_label, index + 1, stringResource(labels[index])),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (step == current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs)
                )
            }
        }
    }
}

@Composable
private fun ProfileStep(
    username: String,
    onUsernameChange: (String) -> Unit,
    usernameStatus: NameStatus,
    nickname: String,
    onNicknameChange: (String) -> Unit,
    nicknameStatus: NameStatus,
    error: UiText?,
    isLoading: Boolean,
    googleError: UiText?,
    authViewModel: AuthViewModel,
    onNext: () -> Unit,
    onSignUpSuccess: () -> Unit,
    onLogIn: () -> Unit,
) {
    AuthTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = stringResource(R.string.label_username),
        isError = usernameStatus == NameStatus.Taken,
        supportingText = stringResource(
            if (usernameStatus == NameStatus.Taken) R.string.error_username_exists else R.string.username_hint
        ),
        trailingIcon = { NameStatusBadge(usernameStatus) }
    )
    Spacer(modifier = Modifier.height(Spacing.s))
    AuthTextField(
        value = nickname,
        onValueChange = onNicknameChange,
        label = stringResource(R.string.label_nickname_optional),
        isError = nicknameStatus == NameStatus.Taken,
        supportingText = stringResource(
            if (nicknameStatus == NameStatus.Taken) R.string.error_nickname_taken else R.string.nickname_hint
        ),
        trailingIcon = { NameStatusBadge(nicknameStatus) }
    )
    Spacer(modifier = Modifier.height(Spacing.m))
    PrimaryAuthButton(
        text = stringResource(R.string.action_next),
        isLoading = false,
        error = error ?: googleError,
        onClick = onNext
    )
    OrDivider()
    GoogleSignInButton(
        authViewModel = authViewModel,
        enabled = !isLoading,
        onSuccess = onSignUpSuccess
    )
    Spacer(modifier = Modifier.height(Spacing.s))
    TextButton(onClick = onLogIn, enabled = !isLoading, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.switch_to_log_in))
    }
}

@Composable
private fun AccountStep(
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    passwordConfirm: String,
    onPasswordConfirmChange: (String) -> Unit,
    isLoading: Boolean,
    error: UiText?,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    AuthTextField(
        value = email,
        onValueChange = onEmailChange,
        label = stringResource(R.string.label_email),
        keyboardType = KeyboardType.Email
    )
    Spacer(modifier = Modifier.height(Spacing.m))
    PasswordField(value = password, onValueChange = onPasswordChange, label = stringResource(R.string.label_password))
    Text(
        stringResource(R.string.password_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = Spacing.m, top = Spacing.xs)
    )
    Spacer(modifier = Modifier.height(Spacing.s))
    PasswordField(
        value = passwordConfirm,
        onValueChange = onPasswordConfirmChange,
        label = stringResource(R.string.label_password_confirm)
    )
    Spacer(modifier = Modifier.height(Spacing.m))
    Text(
        stringResource(R.string.signup_activity_notice),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(modifier = Modifier.height(Spacing.m))
    PrimaryAuthButton(
        text = stringResource(R.string.action_sign_up),
        isLoading = isLoading,
        error = error,
        onClick = onSubmit
    )
    Spacer(modifier = Modifier.height(Spacing.s))
    TextButton(onClick = onBack, enabled = !isLoading, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.signup_previous_step))
    }
}

private const val MAX_NICKNAME_LENGTH = 30
