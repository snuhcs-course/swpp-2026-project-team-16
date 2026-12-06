package com.example.runtime.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.example.runtime.ui.notifications.NotificationBell
import com.example.runtime.ui.common.currentLocation
import com.example.runtime.ui.common.hasLocationPermission
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.SharedRoute
import com.example.runtime.ui.common.EmptyState
import com.example.runtime.ui.common.RefreshableEmpty
import com.example.runtime.data.search.RecentSearchScope
import com.example.runtime.ui.common.RecentSearchBar
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.formatDistance
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.common.sharedElement
import com.example.runtime.ui.board.BoardTab
import com.example.runtime.ui.board.BoardViewModel
import com.example.runtime.ui.club.ClubsTab
import com.example.runtime.ui.club.ClubsViewModel
import com.example.runtime.ui.group.GroupsTab
import com.example.runtime.ui.group.GroupsViewModel
import com.example.runtime.ui.mypage.DistanceBadge
import com.example.runtime.ui.theme.Spacing

private const val TAB_ROUTES = 0
private const val TAB_CREWS = 1
private const val TAB_BOARD = 2
private const val TAB_FRIENDS = 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityScreen(
    communityViewModel: CommunityViewModel,
    groupsViewModel: GroupsViewModel,
    boardViewModel: BoardViewModel,
    feedViewModel: FeedViewModel,
    isLoggedIn: Boolean,
    onRouteClick: (Int) -> Unit,
    onGroupClick: (Int) -> Unit,
    onCreateGroup: () -> Unit,
    onPostClick: (Int) -> Unit,
    onWritePost: () -> Unit,
    onLogInRequired: () -> Unit,
    onOpenInvites: () -> Unit = {},
    onOpenUser: (String) -> Unit = {},
    unreadNotificationCount: Int = 0,
    onOpenNotifications: (() -> Unit)? = null,
    clubsViewModel: ClubsViewModel? = null,
    onClubClick: (Int) -> Unit = {},
    onCreateClub: () -> Unit = {},
) {
    val selectedTab = communityViewModel.selectedTab

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.s)
        ) {
            Text(
                stringResource(R.string.nav_community),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            if (onOpenNotifications != null) {
                NotificationBell(unreadCount = unreadNotificationCount, onClick = onOpenNotifications)
            }
        }
        PrimaryTabRow(selectedTabIndex = selectedTab, containerColor = MaterialTheme.colorScheme.background) {
            Tab(
                selected = selectedTab == TAB_ROUTES,
                onClick = { communityViewModel.selectedTab = TAB_ROUTES },
                text = { Text(stringResource(R.string.community_tab_routes), style = MaterialTheme.typography.titleSmall) }
            )
            Tab(
                selected = selectedTab == TAB_CREWS,
                onClick = { communityViewModel.selectedTab = TAB_CREWS },
                text = { Text(stringResource(R.string.community_tab_crews), style = MaterialTheme.typography.titleSmall) }
            )
            Tab(
                selected = selectedTab == TAB_BOARD,
                onClick = { communityViewModel.selectedTab = TAB_BOARD },
                text = { Text(stringResource(R.string.community_tab_board), style = MaterialTheme.typography.titleSmall) }
            )
            Tab(
                selected = selectedTab == TAB_FRIENDS,
                onClick = { communityViewModel.selectedTab = TAB_FRIENDS },
                text = { Text(stringResource(R.string.community_tab_friends), style = MaterialTheme.typography.titleSmall) }
            )
        }
        when (selectedTab) {
            TAB_ROUTES -> SharedRoutesTab(communityViewModel, isLoggedIn, onRouteClick, onLogInRequired)
            TAB_BOARD -> BoardTab(
                boardViewModel = boardViewModel,
                isLoggedIn = isLoggedIn,
                onPostClick = onPostClick,
                onWrite = onWritePost,
                onLogInRequired = onLogInRequired
            )
            TAB_FRIENDS -> FeedTab(
                feedViewModel = feedViewModel,
                isLoggedIn = isLoggedIn,
                onOpenUser = onOpenUser,
                onFindRunners = { communityViewModel.selectedTab = TAB_ROUTES },
                onLogInRequired = onLogInRequired
            )
            else -> Column(modifier = Modifier.fillMaxSize()) {
                val showingClubs = clubsViewModel?.showingClubs == true
                if (clubsViewModel != null) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth().padding(start = Spacing.m, end = Spacing.m, top = Spacing.m)
                    ) {
                        listOf(R.string.groups_segment_meetups, R.string.groups_segment_clubs).forEachIndexed { index, label ->
                            SegmentedButton(
                                selected = showingClubs == (index == 1),
                                onClick = { clubsViewModel.showingClubs = index == 1 },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                }
                if (showingClubs && clubsViewModel != null) {
                    ClubsTab(
                        clubsViewModel = clubsViewModel,
                        isLoggedIn = isLoggedIn,
                        onClubClick = onClubClick,
                        onCreateClub = onCreateClub,
                        onLogInRequired = onLogInRequired
                    )
                } else {
                    GroupsTab(
                        groupsViewModel = groupsViewModel,
                        isLoggedIn = isLoggedIn,
                        onGroupClick = onGroupClick,
                        onCreateGroup = onCreateGroup,
                        onLogInRequired = onLogInRequired,
                        onOpenInvites = onOpenInvites
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedRoutesTab(
    communityViewModel: CommunityViewModel,
    isLoggedIn: Boolean,
    onRouteClick: (Int) -> Unit,
    onLogInRequired: () -> Unit,
) {
    val context = LocalContext.current
    var search by rememberSaveable { mutableStateOf(communityViewModel.query) }
    LaunchedEffect(Unit) {
        communityViewModel.refresh()
        if (context.hasLocationPermission()) {
            context.currentLocation()?.let { communityViewModel.updateLocation(it.latitude, it.longitude) }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.m)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(top = Spacing.m)
        ) {
            FilterChip(
                selected = communityViewModel.followingOnly,
                onClick = { if (isLoggedIn) communityViewModel.toggleFollowingOnly() else onLogInRequired() },
                label = { Text(stringResource(R.string.filter_following)) },
                leadingIcon = if (communityViewModel.followingOnly) {
                    { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else null,
                shape = MaterialTheme.shapes.extraLarge
            )
            VerticalDivider(modifier = Modifier.height(32.dp).align(Alignment.CenterVertically))
            RouteSort.entries.forEach { sort ->
                FilterChip(
                    selected = communityViewModel.sort == sort,
                    onClick = { communityViewModel.changeSort(sort) },
                    label = { Text(stringResource(sort.label)) },
                    shape = MaterialTheme.shapes.extraLarge
                )
            }
        }
        RecentSearchBar(
            scope = RecentSearchScope.ROUTES,
            value = search,
            onValueChange = { search = it },
            onSearch = communityViewModel::search,
            placeholder = stringResource(R.string.route_search_placeholder),
            modifier = Modifier.padding(top = Spacing.s)
        )
        communityViewModel.error?.let {
            Text(
                it.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(Spacing.s)
            )
        }
        PullToRefreshBox(
            isRefreshing = communityViewModel.isLoading && communityViewModel.routes.isNotEmpty(),
            onRefresh = communityViewModel::refresh,
            modifier = Modifier.fillMaxSize()
        ) {
            when {
                communityViewModel.isLoading && communityViewModel.routes.isEmpty() -> Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                    modifier = Modifier.padding(top = Spacing.m)
                ) {
                    repeat(3) { Box(modifier = Modifier.fillMaxWidth().height(120.dp).placeholder(MaterialTheme.shapes.medium)) }
                }
                communityViewModel.routes.isEmpty() && communityViewModel.error == null -> RefreshableEmpty { fill ->
                    EmptyState(
                        icon = R.drawable.ic_route,
                        title = stringResource(
                            when {
                                communityViewModel.query.isNotEmpty() -> R.string.search_no_results
                                communityViewModel.followingOnly -> R.string.no_following_routes
                                else -> R.string.no_shared_routes
                            }
                        ),
                        message = stringResource(
                            if (communityViewModel.query.isNotEmpty()) R.string.search_no_results_message else R.string.no_shared_routes_message
                        ),
                        modifier = fill
                    )
                }
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                    contentPadding = PaddingValues(vertical = Spacing.m),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(communityViewModel.routes, key = { it.id }) { route ->
                        SharedRouteCard(
                            route = route,
                            reason = route.recommendReason.takeIf { communityViewModel.sort == RouteSort.RECOMMENDED },
                            onClick = { onRouteClick(route.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SharedRouteCard(route: SharedRoute, onClick: () -> Unit, reason: String? = null) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(R.drawable.ic_distance),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.width(Spacing.m))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        route.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.sharedElement("shared-title-${route.id}")
                    )
                    Text(
                        stringResource(R.string.shared_by, route.sharedBy, route.sharedAt.take(10)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(Spacing.s))
                DistanceBadge(formatDistance(route.distance))
            }
            reason?.let {
                Spacer(modifier = Modifier.height(Spacing.s))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_trending_up),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.xs))
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (route.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(Spacing.s))
                Text(
                    route.description,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(Spacing.s))
            RatingLabel(average = route.ratingAverage, count = route.reviewCount)
            Spacer(modifier = Modifier.height(Spacing.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_directions_run),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(Spacing.xs))
                Text(
                    pluralStringResource(R.plurals.run_count, route.runCount, route.runCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (route.startName.isNotBlank()) {
                    Text(
                        ", " + route.startName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
