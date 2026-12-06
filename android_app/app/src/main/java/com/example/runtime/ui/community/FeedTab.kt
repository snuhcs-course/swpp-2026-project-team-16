package com.example.runtime.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.FeedRun
import com.example.runtime.data.remote.FollowUser
import com.example.runtime.ui.common.EmptyState
import com.example.runtime.ui.common.LocalAppMessages
import com.example.runtime.ui.common.RefreshableEmpty
import com.example.runtime.ui.common.RemoteImage
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.formatDateTime
import com.example.runtime.ui.common.formatDistance
import com.example.runtime.ui.common.formatDuration
import com.example.runtime.ui.common.formatPace
import com.example.runtime.ui.common.formatPaceSeconds
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.common.routeTitle
import com.example.runtime.ui.mypage.ProfileAvatar
import com.example.runtime.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedTab(
    feedViewModel: FeedViewModel,
    isLoggedIn: Boolean,
    onOpenUser: (String) -> Unit,
    onFindRunners: () -> Unit,
    onLogInRequired: () -> Unit,
) {
    if (!isLoggedIn) {
        RefreshableEmpty { fill ->
            EmptyState(
                icon = R.drawable.ic_directions_run,
                title = stringResource(R.string.feed_guest_title),
                message = stringResource(R.string.feed_guest_message),
                modifier = fill,
            ) {
                Button(onClick = onLogInRequired) { Text(stringResource(R.string.action_log_in)) }
            }
        }
        return
    }

    LaunchedEffect(Unit) { feedViewModel.refresh() }
    val messages = LocalAppMessages.current
    val kudosError = feedViewModel.kudosError?.asString()
    LaunchedEffect(kudosError) {
        if (kudosError != null) {
            messages?.show(kudosError)
            feedViewModel.clearKudosError()
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.m)) {
        feedViewModel.error?.let {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Spacing.s)) {
                Text(
                    it.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f).padding(Spacing.s),
                )
                TextButton(onClick = feedViewModel::refresh) { Text(stringResource(R.string.action_retry)) }
            }
        }
        PullToRefreshBox(
            isRefreshing = feedViewModel.isLoading && feedViewModel.items.isNotEmpty(),
            onRefresh = feedViewModel::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                !feedViewModel.hasLoaded && feedViewModel.error == null -> Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                    modifier = Modifier.padding(top = Spacing.m),
                ) {
                    repeat(3) { Box(modifier = Modifier.fillMaxWidth().height(240.dp).placeholder(MaterialTheme.shapes.medium)) }
                }
                feedViewModel.items.isEmpty() && feedViewModel.error == null -> RefreshableEmpty { fill ->
                    EmptyState(
                        icon = R.drawable.ic_groups,
                        title = stringResource(R.string.feed_empty_title),
                        message = stringResource(R.string.feed_empty_message),
                        modifier = fill,
                    ) {
                        OutlinedButton(onClick = onFindRunners) { Text(stringResource(R.string.feed_find_runners)) }
                    }
                }
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                    contentPadding = PaddingValues(vertical = Spacing.m),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(feedViewModel.items, key = { it.id }) { run ->
                        FeedRunCard(
                            run = run,
                            onOpenUser = { onOpenUser(run.user.username) },
                            onToggleKudos = { feedViewModel.toggleKudos(run.id) },
                            onOpenKudos = { feedViewModel.openKudos(run.id) },
                        )
                    }
                    if (feedViewModel.canLoadMore) {
                        item(key = "load-more") {
                            LaunchedEffect(feedViewModel.nextBefore) { feedViewModel.loadMore() }
                            Box(modifier = Modifier.fillMaxWidth().padding(Spacing.m), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (feedViewModel.kudosRunId != null) {
        KudosSheet(
            users = feedViewModel.kudosUsers,
            error = feedViewModel.kudosUsersError?.asString(),
            onDismiss = feedViewModel::closeKudos,
            onOpenUser = { user ->
                feedViewModel.closeKudos()
                onOpenUser(user.username)
            },
        )
    }
}

@Composable
fun FeedRunCard(
    run: FeedRun,
    onOpenUser: () -> Unit,
    onToggleKudos: () -> Unit,
    onOpenKudos: () -> Unit,
) {
    val name = run.user.displayName.ifBlank { run.user.username }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Spacing.m)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenUser),
            ) {
                FeedAvatar(url = run.user.avatarUrl, name = name, size = 40.dp)
                Spacer(modifier = Modifier.width(Spacing.m))
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        formatDateTime(run.finishedAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(Spacing.s))
            Text(
                run.sharedTitle.ifBlank { routeTitle(run.startName, run.endName, run.distanceMeters) },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (run.path.size >= 2) {
                Spacer(modifier = Modifier.height(Spacing.s))
                RunPathPreview(
                    path = run.path,
                    contentDescription = stringResource(R.string.feed_path_preview),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            }
            Spacer(modifier = Modifier.height(Spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                FeedFigure(stringResource(R.string.run_stat_distance), formatDistance(run.distanceMeters))
                FeedFigure(stringResource(R.string.run_stat_time), formatDuration(run.durationSeconds))
                FeedFigure(
                    stringResource(R.string.run_stat_pace),
                    run.averagePaceSeconds?.let(::formatPaceSeconds)
                        ?: formatPace(run.distanceMeters / run.durationSeconds.coerceAtLeast(1L).toDouble()),
                )
            }
            Spacer(modifier = Modifier.height(Spacing.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconToggleButton(checked = run.hasKudos, onCheckedChange = { onToggleKudos() }) {
                    Icon(
                        painterResource(if (run.hasKudos) R.drawable.ic_thumb_up_filled else R.drawable.ic_thumb_up),
                        contentDescription = stringResource(if (run.hasKudos) R.string.feed_kudos_given else R.string.feed_kudos_give),
                        tint = if (run.hasKudos) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onOpenKudos, enabled = run.kudosCount > 0) {
                    Text(pluralStringResource(R.plurals.feed_kudos_people, run.kudosCount, run.kudosCount))
                }
            }
        }
    }
}

@Composable
private fun FeedFigure(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun FeedAvatar(url: String?, name: String, size: Dp) {
    if (url == null) {
        ProfileAvatar(bytes = null, initial = name, size = size)
    } else {
        RemoteImage(
            url = url,
            contentDescription = null,
            maxSide = 128,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KudosSheet(
    users: List<FollowUser>?,
    error: String?,
    onDismiss: () -> Unit,
    onOpenUser: (FollowUser) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.feed_kudos_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = Spacing.m),
        )
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 480.dp)) {
            when {
                error != null -> Text(
                    error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center).padding(Spacing.m),
                )
                users == null -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                users.isEmpty() -> Text(
                    stringResource(R.string.feed_kudos_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(contentPadding = PaddingValues(vertical = Spacing.s)) {
                    items(users, key = { it.username }) { user ->
                        val name = user.displayName.ifBlank { user.username }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenUser(user) }
                                .padding(horizontal = Spacing.m, vertical = Spacing.s),
                        ) {
                            FeedAvatar(url = user.avatarUrl, name = name, size = 40.dp)
                            Spacer(modifier = Modifier.width(Spacing.m))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleSmall)
                                if (user.displayName.isNotBlank()) {
                                    Text(
                                        user.username,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(Spacing.l))
    }
}
