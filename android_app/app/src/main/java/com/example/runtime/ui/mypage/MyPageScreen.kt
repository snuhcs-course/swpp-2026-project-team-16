package com.example.runtime.ui.mypage

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.RunHistoryItem
import com.example.runtime.data.remote.SavedRoute
import com.example.runtime.ui.common.AccentButton
import com.example.runtime.ui.common.EmptyState
import com.example.runtime.ui.common.LocalAppMessages
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.formatDistance
import com.example.runtime.ui.common.formatDuration
import com.example.runtime.ui.common.formatPace
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.common.routeTitle
import com.example.runtime.ui.common.sharedElement
import com.example.runtime.ui.profile.ActivitySummaryCard
import com.example.runtime.ui.profile.FollowListType
import com.example.runtime.ui.theme.Spacing
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private const val TAB_SAVED = 0
private const val TAB_RUNS = 1
private val CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val SAVED_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy.MM.dd")

// 7. My Page Screen (화면 7)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyPageScreen(
    myPageViewModel: MyPageViewModel,
    onRouteClick: (Int) -> Unit,
    onSharedRouteClick: (Int) -> Unit,
    onOpenRunReport: (RunHistoryItem) -> Unit,
    onRunAgain: (RunHistoryItem) -> Unit,
    onCreateRoute: () -> Unit,
    onOpenRunningStyle: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenMyFollows: (String, FollowListType) -> Unit,
    onOpenInvites: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var revealedRouteId by remember { mutableStateOf<Int?>(null) }
    val messages = LocalAppMessages.current
    val haptic = LocalHapticFeedback.current
    val deletedMessage = stringResource(R.string.route_deleted_message)
    val selectedTab = myPageViewModel.selectedTab

    LaunchedEffect(Unit) {
        myPageViewModel.refresh()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Spacing.l)
    ) {
        item(key = "title") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.s),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.nav_my_page),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings_title))
                }
            }
        }
        item(key = "profile") {
            ProfileSection(
                myPageViewModel = myPageViewModel,
                modifier = Modifier.padding(horizontal = Spacing.m),
                onOpenFollowers = { myPageViewModel.username?.let { onOpenMyFollows(it, FollowListType.FOLLOWERS) } },
                onOpenFollowing = { myPageViewModel.username?.let { onOpenMyFollows(it, FollowListType.FOLLOWING) } }
            )
        }
        myPageViewModel.activitySummary?.let { summary ->
            item(key = "activity_summary") {
                ActivitySummaryCard(
                    summary = summary,
                    isOwner = true,
                    modifier = Modifier.padding(start = Spacing.m, end = Spacing.m, top = Spacing.s)
                )
            }
        }
        item(key = "shortcuts") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.m, vertical = Spacing.s)
            ) {
                ShortcutChip(
                    text = stringResource(R.string.running_style_title),
                    icon = R.drawable.ic_directions_run,
                    onClick = onOpenRunningStyle
                )
                ShortcutChip(
                    text = stringResource(R.string.report_archive_shortcut),
                    icon = R.drawable.ic_rate_review,
                    onClick = onOpenReports
                )
                if (myPageViewModel.inviteCount > 0) {
                    ShortcutChip(
                        text = pluralStringResource(R.plurals.group_invite_banner, myPageViewModel.inviteCount, myPageViewModel.inviteCount),
                        icon = R.drawable.ic_groups,
                        onClick = onOpenInvites,
                        highlighted = true
                    )
                }
            }
        }
        myPageViewModel.error?.let { error ->
            item(key = "error") {
                Text(
                    error.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s)
                )
            }
        }
        stickyHeader(key = "tabs") {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.padding(horizontal = Spacing.m)
            ) {
                Tab(
                    selected = selectedTab == TAB_SAVED,
                    onClick = { myPageViewModel.selectedTab = TAB_SAVED },
                    text = { Text(stringResource(R.string.my_page_tab_saved), style = MaterialTheme.typography.titleSmall) }
                )
                Tab(
                    selected = selectedTab == TAB_RUNS,
                    onClick = { myPageViewModel.selectedTab = TAB_RUNS },
                    text = { Text(stringResource(R.string.my_page_tab_runs), style = MaterialTheme.typography.titleSmall) }
                )
            }
        }
        if (selectedTab == TAB_RUNS) {
            runHistoryItems(
                runs = myPageViewModel.runs,
                isLoading = myPageViewModel.isLoading,
                hasError = myPageViewModel.error != null,
                onRunClick = onOpenRunReport,
                onOpenSharedRoute = onSharedRouteClick,
                onRunAgain = onRunAgain,
                onCreateRoute = onCreateRoute
            )
        } else {
            savedRouteItems(
                routes = myPageViewModel.routes,
                isLoading = myPageViewModel.isLoading,
                hasError = myPageViewModel.error != null,
                revealedRouteId = revealedRouteId,
                onRevealChange = { routeId, revealed ->
                    revealedRouteId = if (revealed) routeId else revealedRouteId.takeUnless { it == routeId }
                },
                onRouteClick = { routeId ->
                    if (revealedRouteId != null) revealedRouteId = null else onRouteClick(routeId)
                },
                onDelete = { routeId ->
                    revealedRouteId = null
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    myPageViewModel.deleteFromList(routeId)
                    messages?.show(deletedMessage)
                },
                onCreateRoute = onCreateRoute
            )
        }
    }
}

@Composable
private fun ShortcutChip(text: String, icon: Int, onClick: () -> Unit, highlighted: Boolean = false) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = Spacing.s)
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun LazyListScope.loadingPlaceholders(height: Int) {
    item(key = "loading") {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.m)
        ) {
            repeat(4) { Box(modifier = Modifier.fillMaxWidth().height(height.dp).placeholder(MaterialTheme.shapes.medium)) }
        }
    }
}

private fun LazyListScope.emptyItem(title: Int, message: Int, onCreateRoute: () -> Unit) {
    item(key = "empty") {
        EmptyState(
            icon = R.drawable.ic_directions_run,
            title = stringResource(title),
            message = stringResource(message),
            modifier = Modifier.padding(top = Spacing.l)
        ) {
            AccentButton(
                text = stringResource(R.string.action_create_route),
                icon = R.drawable.ic_route,
                onClick = onCreateRoute,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun LazyListScope.savedRouteItems(
    routes: List<SavedRoute>,
    isLoading: Boolean,
    hasError: Boolean,
    revealedRouteId: Int?,
    onRevealChange: (Int, Boolean) -> Unit,
    onRouteClick: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onCreateRoute: () -> Unit,
) {
    when {
        isLoading && routes.isEmpty() -> loadingPlaceholders(96)
        routes.isEmpty() && !hasError -> emptyItem(R.string.no_saved_routes, R.string.no_saved_routes_message, onCreateRoute)
        else -> {
            item(key = "saved-count") {
                Text(
                    stringResource(R.string.saved_routes_count, routes.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.xs)
                )
            }
            items(routes, key = { "route-${it.id}" }) { route ->
                SwipeToDeleteItem(
                    revealed = revealedRouteId == route.id,
                    onRevealChange = { onRevealChange(route.id, it) },
                    onDelete = { onDelete(route.id) },
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.m, vertical = Spacing.xs)
                ) {
                    SavedRouteCard(route = route, onClick = { onRouteClick(route.id) })
                }
            }
        }
    }
}

@Composable
private fun SavedRouteCard(route: SavedRoute, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(Spacing.m)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
            ) {
                Icon(
                    painterResource(R.drawable.ic_route),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(Spacing.m))
            Column(modifier = Modifier.weight(1f)) {
                val defaultTitle = routeTitle(route.startName, route.endName, route.distance)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = route.name.ifBlank { defaultTitle },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).sharedElement("route-title-${route.id}")
                    )
                    Spacer(modifier = Modifier.width(Spacing.s))
                    DistanceBadge(formatDistance(route.distance))
                }
                if (route.name.isNotBlank()) {
                    Text(
                        text = defaultTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (route.briefing.isNotBlank()) {
                    Spacer(modifier = Modifier.height(Spacing.xs))
                    Text(
                        text = route.briefing,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(Spacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_bookmark),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.xs))
                    Text(
                        text = formatSavedDate(route.savedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun LazyListScope.runHistoryItems(
    runs: List<RunHistoryItem>,
    isLoading: Boolean,
    hasError: Boolean,
    onRunClick: (RunHistoryItem) -> Unit,
    onOpenSharedRoute: (Int) -> Unit,
    onRunAgain: (RunHistoryItem) -> Unit,
    onCreateRoute: () -> Unit,
) {
    when {
        isLoading && runs.isEmpty() -> loadingPlaceholders(80)
        runs.isEmpty() && !hasError -> emptyItem(R.string.no_runs, R.string.no_runs_message, onCreateRoute)
        else -> {
            item(key = "totals") { RunTotals(runs) }
            groupRunsByMonth(runs).forEach { month ->
                month.month?.let { yearMonth ->
                    item(key = "month-$yearMonth") { MonthHeader(month) }
                }
                items(month.runs, key = { "run-${it.id}" }) { run ->
                    RunCard(
                        run = run,
                        onClick = { onRunClick(run) },
                        onOpenSharedRoute = { run.sharedRouteId?.let(onOpenSharedRoute) },
                        onRunAgain = { onRunAgain(run) },
                        modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs)
                    )
                }
            }
        }
    }
}

@Composable
private fun RunTotals(runs: List<RunHistoryItem>) {
    val distance = runs.sumOf { it.distanceMeters }
    val duration = runs.sumOf { it.durationSeconds }
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(start = Spacing.m, end = Spacing.m, top = Spacing.m)
    ) {
        Column(modifier = Modifier.padding(Spacing.m)) {
            Text(stringResource(R.string.run_total_hero), style = MaterialTheme.typography.labelMedium)
            Text(formatDistance(distance), style = MaterialTheme.typography.displaySmall)
            Spacer(modifier = Modifier.height(Spacing.s))
            Row {
                RunTotal(stringResource(R.string.run_total_count), runs.size.toString(), Modifier.weight(1f))
                RunTotal(stringResource(R.string.run_total_time), formatDuration(duration), Modifier.weight(1f))
                RunTotal(
                    stringResource(R.string.run_stat_pace),
                    formatPace(distance / duration.coerceAtLeast(1L).toDouble()),
                    Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun RunTotal(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun MonthHeader(month: RunMonth) {
    val locale = currentLocale()
    val pattern = stringResource(R.string.run_month_pattern)
    val label = remember(month.month, pattern, locale) {
        month.month?.format(DateTimeFormatter.ofPattern(pattern, locale)).orEmpty()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.l, top = Spacing.l, bottom = Spacing.xs)
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(
            pluralStringResource(R.plurals.run_month_summary, month.runs.size, month.runs.size, formatDistance(month.distanceMeters)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RunCard(
    run: RunHistoryItem,
    onClick: () -> Unit,
    onOpenSharedRoute: () -> Unit,
    onRunAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = currentLocale()
    val finishedAt = remember(run.finishedAt) { runFinishedAt(run) }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = Spacing.m, top = 12.dp, bottom = 12.dp, end = Spacing.s)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .size(52.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium)
            ) {
                Text(
                    finishedAt?.dayOfMonth?.toString() ?: "–",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    finishedAt?.dayOfWeek?.getDisplayName(TextStyle.SHORT, locale).orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(Spacing.m))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        run.sharedTitle.ifBlank { routeTitle(run.startName, run.endName, run.routeDistance) },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (run.sharedRouteId != null) {
                        IconButton(onClick = onOpenSharedRoute, modifier = Modifier.size(28.dp)) {
                            Icon(
                                painterResource(R.drawable.ic_share),
                                contentDescription = stringResource(R.string.run_shared_route),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        finishedAt?.format(CLOCK_FORMAT) ?: run.finishedAt.take(16).replace('T', ' '),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (run.kudosCount > 0) {
                        Spacer(modifier = Modifier.width(Spacing.s))
                        Text(
                            stringResource(R.string.run_kudos_badge, run.kudosCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    RunFigure(stringResource(R.string.run_stat_distance), formatDistance(run.distanceMeters))
                    RunFigure(stringResource(R.string.run_stat_time), formatDuration(run.durationSeconds))
                    RunFigure(
                        stringResource(R.string.run_stat_pace),
                        formatPace(run.distanceMeters / run.durationSeconds.coerceAtLeast(1L).toDouble())
                    )
                }
            }
            if (run.route.isNotEmpty()) {
                FilledTonalIconButton(
                    onClick = onRunAgain,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(
                        painterResource(R.drawable.ic_directions_run),
                        contentDescription = stringResource(R.string.action_run_again),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RunFigure(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

private fun formatSavedDate(savedAt: String): String =
    runCatching { OffsetDateTime.parse(savedAt).format(SAVED_DATE_FORMAT) }
        .getOrElse { savedAt.take(10) }

@Composable
fun DistanceBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = Spacing.xs)
        )
    }
}
