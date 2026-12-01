package com.example.runtime.ui.common

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize

@Composable
fun RefreshableEmpty(modifier: Modifier = Modifier, content: @Composable (Modifier) -> Unit) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        item { content(Modifier.fillParentMaxSize()) }
    }
}
