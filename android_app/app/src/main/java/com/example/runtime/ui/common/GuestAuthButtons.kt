package com.example.runtime.ui.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.ui.theme.Spacing

@Composable
fun GuestAuthButtons(onLogIn: () -> Unit, onSignUp: () -> Unit) {
    AccentButton(
        text = stringResource(R.string.action_log_in),
        onClick = onLogIn,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(modifier = Modifier.height(Spacing.s))
    OutlinedButton(
        onClick = onSignUp,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().height(52.dp)
    ) {
        Text(stringResource(R.string.action_sign_up), style = MaterialTheme.typography.labelLarge)
    }
}
