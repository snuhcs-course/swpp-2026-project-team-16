package com.example.runtime.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

private const val BODY_TOP_FRACTION = 0.26f

@Composable
fun CenteredGuestLayout(header: @Composable () -> Unit, body: @Composable () -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = maxHeight * BODY_TOP_FRACTION)
        ) { body() }
        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) { header() }
    }
}
