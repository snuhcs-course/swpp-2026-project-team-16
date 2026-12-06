package com.example.runtime.ui.club

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.RunningClub
import com.example.runtime.ui.common.EmptyState
import com.example.runtime.ui.common.RefreshableEmpty
import com.example.runtime.ui.common.ThinSearchBar
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.group.GroupInfoRow
import com.example.runtime.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClubsTab(
    clubsViewModel: ClubsViewModel,
    isLoggedIn: Boolean,
    onClubClick: (Int) -> Unit,
    onCreateClub: () -> Unit,
    onLogInRequired: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf(clubsViewModel.query) }

    LaunchedEffect(Unit) {
        clubsViewModel.refresh()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.m)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.padding(top = Spacing.m)
            ) {
                ClubFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = clubsViewModel.filter == filter,
                        onClick = {
                            if (filter == ClubFilter.MINE && !isLoggedIn) onLogInRequired()
                            else clubsViewModel.changeFilter(filter)
                        },
                        label = { Text(stringResource(filter.label)) },
                        shape = MaterialTheme.shapes.extraLarge
                    )
                }
            }
            ThinSearchBar(
                value = search,
                onValueChange = { search = it },
                onSearch = clubsViewModel::search,
                placeholder = stringResource(R.string.club_search_placeholder),
                modifier = Modifier.padding(top = Spacing.s)
            )
            clubsViewModel.error?.let {
                Text(
                    it.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(Spacing.s)
                )
            }
            PullToRefreshBox(
                isRefreshing = clubsViewModel.isLoading && clubsViewModel.clubs.isNotEmpty(),
                onRefresh = clubsViewModel::refresh,
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    clubsViewModel.isLoading && clubsViewModel.clubs.isEmpty() -> Column(
                        verticalArrangement = Arrangement.spacedBy(Spacing.m),
                        modifier = Modifier.padding(top = Spacing.m)
                    ) {
                        repeat(3) { Box(modifier = Modifier.fillMaxWidth().height(110.dp).placeholder(MaterialTheme.shapes.medium)) }
                    }
                    clubsViewModel.clubs.isEmpty() && clubsViewModel.error == null -> RefreshableEmpty { fill ->
                        val searching = clubsViewModel.query.isNotEmpty()
                        val mine = clubsViewModel.filter == ClubFilter.MINE
                        EmptyState(
                            icon = R.drawable.ic_groups,
                            title = stringResource(
                                when {
                                    searching -> R.string.search_no_results
                                    mine -> R.string.no_my_clubs
                                    else -> R.string.no_clubs
                                }
                            ),
                            message = stringResource(
                                when {
                                    searching -> R.string.search_no_results_message
                                    mine -> R.string.no_my_clubs_message
                                    else -> R.string.no_clubs_message
                                }
                            ),
                            modifier = fill
                        )
                    }
                    else -> LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(Spacing.m),
                        contentPadding = PaddingValues(top = Spacing.m, bottom = 88.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(clubsViewModel.clubs, key = { it.id }) { club ->
                            ClubCard(club = club, onClick = { onClubClick(club.id) })
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { if (isLoggedIn) onCreateClub() else onLogInRequired() },
            icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
            text = { Text(stringResource(R.string.action_create_club)) },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.m)
        )
    }
}

@Composable
fun ClubCard(club: RunningClub, onClick: () -> Unit) {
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
                Text(
                    club.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (club.isMember) {
                    Spacer(modifier = Modifier.width(Spacing.s))
                    ClubBadge(stringResource(if (club.isOwner) R.string.club_owner_badge else R.string.club_member_badge))
                }
            }
            if (club.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(Spacing.xs))
                Text(
                    club.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(Spacing.s))
            if (club.area.isNotBlank()) {
                GroupInfoRow(R.drawable.ic_my_location, club.area)
                Spacer(modifier = Modifier.height(Spacing.xs))
            }
            GroupInfoRow(
                R.drawable.ic_groups,
                pluralStringResource(R.plurals.club_member_count, club.memberCount, club.memberCount) + " · " +
                    pluralStringResource(R.plurals.club_upcoming_count, club.upcomingMeetupCount, club.upcomingMeetupCount)
            )
        }
    }
}

@Composable
fun ClubBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = Spacing.xs))
    }
}
