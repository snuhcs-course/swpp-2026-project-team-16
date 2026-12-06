package com.example.runtime.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.search.RecentSearchScope
import com.example.runtime.data.search.RecentSearchStorage
import com.example.runtime.data.search.RecentSearches
import com.example.runtime.ui.theme.Spacing
import kotlinx.coroutines.launch

@Composable
fun RecentSearchBar(
    scope: RecentSearchScope,
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val storage = remember(context) { RecentSearchStorage(context.applicationContext) }
    val recent by remember(storage, scope) { storage.recent(scope) }.collectAsState(initial = emptyList())
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }

    fun submit(query: String) {
        onSearch(query)
        if (RecentSearches.normalize(query) != null) {
            coroutineScope.launch { storage.record(scope, query) }
        }
    }

    Column(modifier = modifier.onFocusChanged { focused = it.hasFocus }) {
        ThinSearchBar(
            value = value,
            onValueChange = onValueChange,
            onSearch = ::submit,
            placeholder = placeholder,
        )
        AnimatedVisibility(visible = focused && value.isEmpty() && recent.isNotEmpty()) {
            RecentSearchList(
                items = recent,
                onSelect = { query ->
                    onValueChange(query)
                    submit(query)
                    focusManager.clearFocus()
                },
                onRemove = { query -> coroutineScope.launch { storage.remove(scope, query) } },
                onClearAll = { coroutineScope.launch { storage.clear(scope) } },
            )
        }
    }
}

@Composable
private fun RecentSearchList(
    items: List<String>,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.recent_search_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.xs).weight(1f)
            )
            TextButton(
                onClick = onClearAll,
                contentPadding = PaddingValues(horizontal = Spacing.s),
                modifier = Modifier.height(32.dp)
            ) {
                Text(stringResource(R.string.recent_search_clear_all), style = MaterialTheme.typography.labelMedium)
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            items.forEach { query ->
                RecentSearchChip(query = query, onSelect = { onSelect(query) }, onRemove = { onRemove(query) })
            }
        }
    }
}

@Composable
private fun RecentSearchChip(query: String, onSelect: () -> Unit, onRemove: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.height(32.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                query,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 200.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .clickable(onClick = onSelect)
                    .padding(start = 12.dp, end = Spacing.xs, top = 6.dp, bottom = 6.dp)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(end = Spacing.xs)
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
            ) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.recent_search_remove, query),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
