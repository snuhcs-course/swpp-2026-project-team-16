package com.example.runtime.ui.mypage

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.runtime.R
import com.example.runtime.ui.common.CenteredGuestLayout
import com.example.runtime.ui.common.EmptyState
import com.example.runtime.ui.common.GuestAuthButtons
import com.example.runtime.ui.common.PreferenceButtons
import com.example.runtime.ui.theme.Spacing

@Composable
fun GuestMyPageScreen(onLogIn: () -> Unit, onSignUp: () -> Unit) {
    CenteredGuestLayout(
        header = {
            Box(modifier = Modifier.fillMaxWidth().padding(Spacing.s), contentAlignment = Alignment.TopEnd) {
                PreferenceButtons()
            }
        }
    ) {
        EmptyState(
            icon = R.drawable.ic_bookmark,
            title = stringResource(R.string.guest_my_page_title),
            message = stringResource(R.string.guest_my_page_message),
        ) {
            GuestAuthButtons(onLogIn = onLogIn, onSignUp = onSignUp)
        }
    }
}
