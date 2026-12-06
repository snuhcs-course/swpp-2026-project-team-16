package com.example.runtime.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.BlockedUser
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.accentButtonColors
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.mypage.ProfileAvatar
import com.example.runtime.ui.theme.Spacing

private val BUTTON_WIDTH = 96.dp
private val BUTTON_PADDING = PaddingValues(horizontal = 16.dp)

@Composable
fun BlockedUsersScreen(
    viewModel: BlockedUsersViewModel,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    onUnblocked: (String) -> Unit,
    onBlocked: (String) -> Unit,
) {
    var confirming by remember { mutableStateOf<BlockedUser?>(null) }
    LaunchedEffect(Unit) { viewModel.load() }
    BackHandler(onBack = onBack)

    BlockListScaffold(
        title = stringResource(R.string.blocked_users_title),
        hint = stringResource(R.string.blocked_users_hint),
        error = viewModel.error,
        onRetry = viewModel::load,
        onBack = onBack,
        isLoading = viewModel.users == null && viewModel.error == null,
        isEmpty = viewModel.users?.isEmpty() == true,
        emptyText = stringResource(R.string.blocked_users_empty),
    ) {
        val users = viewModel.users.orEmpty()
        LazyColumn(contentPadding = PaddingValues(vertical = Spacing.s)) {
            item(key = "count") {
                Text(
                    pluralStringResource(R.plurals.blocked_users_count, viewModel.blockedCount, viewModel.blockedCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs),
                )
            }
            items(users, key = { it.username }) { user ->
                val isUnblocked = user.username in viewModel.unblocked
                val isWorking = user.username in viewModel.working
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenUser(user.username) }
                        .padding(horizontal = Spacing.m, vertical = Spacing.s),
                ) {
                    ProfileAvatar(bytes = null, initial = user.displayName.ifBlank { user.username }, size = 48.dp)
                    Spacer(Modifier.width(Spacing.m))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            user.displayName.ifBlank { user.username },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "@${user.username}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(Spacing.s))
                    if (isUnblocked) {
                        Button(
                            onClick = { confirming = user },
                            enabled = !isWorking,
                            colors = accentButtonColors(),
                            modifier = Modifier.widthIn(min = BUTTON_WIDTH),
                            contentPadding = BUTTON_PADDING,
                        ) { Text(stringResource(R.string.action_block), maxLines = 1) }
                    } else {
                        OutlinedButton(
                            onClick = { confirming = user },
                            enabled = !isWorking,
                            modifier = Modifier.widthIn(min = BUTTON_WIDTH),
                            contentPadding = BUTTON_PADDING,
                        ) { Text(stringResource(R.string.action_unblock), maxLines = 1) }
                    }
                }
            }
        }
    }

    confirming?.let { user ->
        val name = user.displayName.ifBlank { user.username }
        val reblock = user.username in viewModel.unblocked
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(stringResource(if (reblock) R.string.block_dialog_title else R.string.unblock_dialog_title, name)) },
            text = { Text(stringResource(if (reblock) R.string.block_dialog_message else R.string.unblock_dialog_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = null
                    if (reblock) viewModel.block(user.username, onBlocked) else viewModel.unblock(user.username, onUnblocked)
                }) {
                    Text(
                        stringResource(if (reblock) R.string.action_block else R.string.action_unblock),
                        color = if (reblock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
fun AnonymousBlocksScreen(
    viewModel: BlockedUsersViewModel,
    onBack: () -> Unit,
    onUnblocked: () -> Unit,
) {
    LaunchedEffect(Unit) { viewModel.loadAnonymous() }
    BackHandler(onBack = onBack)

    BlockListScaffold(
        title = stringResource(R.string.anonymous_blocks_title),
        hint = stringResource(R.string.anonymous_blocks_hint),
        error = viewModel.anonymousError,
        onRetry = viewModel::loadAnonymous,
        onBack = onBack,
        isLoading = viewModel.anonymousBlocks == null && viewModel.anonymousError == null,
        isEmpty = viewModel.anonymousBlocks?.isEmpty() == true,
        emptyText = stringResource(R.string.anonymous_blocks_empty),
    ) {
        LazyColumn(contentPadding = PaddingValues(vertical = Spacing.s)) {
            items(viewModel.anonymousBlocks.orEmpty(), key = { it.id }) { block ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s),
                ) {
                    ProfileAvatar(bytes = null, initial = "?", size = 48.dp)
                    Spacer(Modifier.width(Spacing.m))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.blocked_anonymous_item), style = MaterialTheme.typography.titleSmall)
                        if (block.sourceTitle.isNotBlank()) {
                            Text(
                                stringResource(R.string.blocked_anonymous_source, block.sourceTitle),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(Spacing.s))
                    OutlinedButton(
                        onClick = { viewModel.unblockAnonymous(block.id, onUnblocked) },
                        enabled = block.id !in viewModel.unblockingAnonymous,
                        modifier = Modifier.widthIn(min = BUTTON_WIDTH),
                            contentPadding = BUTTON_PADDING,
                    ) { Text(stringResource(R.string.action_unblock), maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun BlockListScaffold(
    title: String,
    hint: String,
    error: UiText?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    isLoading: Boolean,
    isEmpty: Boolean,
    emptyText: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Text(
            hint,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.m),
        )
        Spacer(Modifier.height(Spacing.s))
        error?.let {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.m),
            ) {
                Text(it.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                isEmpty -> Text(
                    emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = Spacing.l),
                )
                else -> content()
            }
        }
    }
}
