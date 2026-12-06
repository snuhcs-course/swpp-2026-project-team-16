package com.example.runtime.ui.club

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.MeetupReview
import com.example.runtime.data.remote.RunningClub
import com.example.runtime.ui.common.AccentButton
import com.example.runtime.ui.common.LocalAppMessages
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.formatDateTime
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.community.ReviewItem
import com.example.runtime.ui.group.GroupActionState
import com.example.runtime.ui.group.GroupCard
import com.example.runtime.ui.group.GroupInfoRow
import com.example.runtime.ui.profile.BlockMenuButton
import com.example.runtime.ui.theme.Spacing

private const val TAB_MEETUPS = 0
private const val TAB_REVIEWS = 1
private const val TAB_MEMBERS = 2

@Composable
fun ClubDetailScreen(
    clubsViewModel: ClubsViewModel,
    clubId: Int,
    isLoggedIn: Boolean,
    onBack: () -> Unit,
    onGroupClick: (Int) -> Unit,
    onCreateMeetup: (RunningClub) -> Unit,
    onLogInToJoin: () -> Unit,
    onOpenUser: (String) -> Unit = {},
    onBlockUser: (String) -> Unit = {},
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_MEETUPS) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val messages = LocalAppMessages.current
    val haptic = LocalHapticFeedback.current
    val joinedMessage = stringResource(R.string.club_joined_message)
    val leftMessage = stringResource(R.string.club_left_message)
    val deletedMessage = stringResource(R.string.club_deleted_message)
    val actionError = (clubsViewModel.actionState as? GroupActionState.Failed)?.message?.asString()
    val isWorking = clubsViewModel.actionState == GroupActionState.Working

    LaunchedEffect(clubId) {
        clubsViewModel.loadDetail(clubId)
    }
    LaunchedEffect(actionError) {
        actionError?.let { messages?.show(it) }
    }
    BackHandler(onBack = onBack)

    val club = clubsViewModel.detail?.takeIf { it.id == clubId }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
            if (club == null) {
                Box(modifier = Modifier.weight(1f)) {
                    Box(modifier = Modifier.size(width = 180.dp, height = 22.dp).placeholder())
                }
            } else {
                Text(
                    club.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (club.isOwner) {
                    IconButton(onClick = { showDeleteDialog = true }, enabled = !isWorking) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.action_delete_club))
                    }
                } else {
                    BlockMenuButton(stringResource(R.string.action_block_club_owner)) { onBlockUser(club.owner) }
                }
            }
        }

        if (club == null) {
            Column(modifier = Modifier.weight(1f).padding(horizontal = Spacing.m)) {
                clubsViewModel.detailError?.let {
                    Text(it.asString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                } ?: Box(modifier = Modifier.fillMaxWidth().height(160.dp).placeholder(MaterialTheme.shapes.large))
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = Spacing.m, vertical = Spacing.s)
        ) {
            item(key = "header") { ClubHeader(club, onOpenUser) }
            item(key = "tabs") {
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.background,
                    modifier = Modifier.padding(top = Spacing.m)
                ) {
                    listOf(R.string.club_tab_meetups, R.string.club_tab_reviews, R.string.club_tab_members).forEachIndexed { index, label ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(stringResource(label), style = MaterialTheme.typography.titleSmall) }
                        )
                    }
                }
            }
            when (selectedTab) {
                TAB_MEETUPS -> meetupsSection(club, onGroupClick, onCreateMeetup)
                TAB_REVIEWS -> reviewsSection(clubsViewModel.reviews, onGroupClick, onBlockUser)
                else -> membersSection(club, onOpenUser)
            }
            if (club.isMember && !club.isOwner) {
                item(key = "leave") {
                    TextButton(
                        onClick = { showLeaveDialog = true },
                        enabled = !isWorking,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.padding(top = Spacing.m)
                    ) {
                        Text(stringResource(R.string.action_leave_club))
                    }
                }
            }
        }

        if (!club.isMember) {
            AccentButton(
                text = stringResource(if (isWorking) R.string.joining else R.string.action_join_club),
                icon = R.drawable.ic_groups,
                onClick = {
                    if (!isLoggedIn) {
                        onLogInToJoin()
                    } else {
                        clubsViewModel.join {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            messages?.show(joinedMessage)
                        }
                    }
                },
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth().padding(Spacing.m)
            )
        }
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(stringResource(R.string.leave_club_title)) },
            text = { Text(stringResource(R.string.leave_club_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showLeaveDialog = false
                    clubsViewModel.leave { messages?.show(leftMessage) }
                }) {
                    Text(stringResource(R.string.action_leave_club), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.delete_club_title)) },
            text = { Text(stringResource(R.string.delete_club_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    clubsViewModel.delete {
                        messages?.show(deletedMessage)
                        onBack()
                    }
                }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ClubHeader(club: RunningClub, onOpenUser: (String) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (club.isMember) {
                ClubBadge(stringResource(if (club.isOwner) R.string.club_owner_badge else R.string.club_member_badge))
                Spacer(modifier = Modifier.width(Spacing.s))
            }
            Text(
                stringResource(R.string.club_owned_by, club.owner),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { onOpenUser(club.owner) }.padding(vertical = 4.dp)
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
        if (club.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(Spacing.m))
            Text(club.description, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun LazyListScope.sectionTitle(key: String, title: Int) {
    item(key = key) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = Spacing.m, bottom = Spacing.s)
        )
    }
}

private fun LazyListScope.hint(key: String, text: Int) {
    item(key = key) {
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = Spacing.s)
        )
    }
}

private fun LazyListScope.meetupsSection(
    club: RunningClub,
    onGroupClick: (Int) -> Unit,
    onCreateMeetup: (RunningClub) -> Unit,
) {
    if (club.isMember) {
        item(key = "create_meetup") {
            OutlinedButton(
                onClick = { onCreateMeetup(club) },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.m)
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(Spacing.s))
                Text(stringResource(R.string.action_create_club_meetup))
            }
        }
    }
    sectionTitle("upcoming_title", R.string.club_upcoming_title)
    if (club.upcomingMeetups.isEmpty()) {
        hint("upcoming_empty", if (club.isMember) R.string.club_no_upcoming_member else R.string.club_no_upcoming)
    } else {
        items(club.upcomingMeetups, key = { "upcoming_${it.id}" }) { group ->
            Box(modifier = Modifier.padding(bottom = Spacing.s)) {
                GroupCard(group = group, onClick = { onGroupClick(group.id) })
            }
        }
    }
    sectionTitle("past_title", R.string.club_past_title)
    if (club.pastMeetups.isEmpty()) {
        hint("past_empty", R.string.club_no_past)
    } else {
        items(club.pastMeetups, key = { "past_${it.id}" }) { group ->
            Box(modifier = Modifier.padding(bottom = Spacing.s)) {
                GroupCard(group = group, onClick = { onGroupClick(group.id) })
            }
        }
    }
}

private fun LazyListScope.reviewsSection(
    reviews: List<MeetupReview>?,
    onGroupClick: (Int) -> Unit,
    onBlockUser: (String) -> Unit,
) {
    when {
        reviews == null -> item(key = "reviews_loading") {
            Box(modifier = Modifier.fillMaxWidth().padding(top = Spacing.m).height(120.dp).placeholder(MaterialTheme.shapes.medium))
        }
        reviews.isEmpty() -> item(key = "reviews_empty") {
            Column(modifier = Modifier.padding(vertical = Spacing.m)) {
                Text(stringResource(R.string.club_no_reviews), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.club_no_reviews_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        else -> items(reviews, key = { "review_${it.id}" }) { review ->
            Column(modifier = Modifier.padding(top = Spacing.s)) {
                val meetupId = review.meetupId
                if (meetupId != null && review.meetupTitle != null) {
                    Text(
                        stringResource(
                            R.string.club_review_meetup,
                            review.meetupTitle,
                            review.meetupMeetAt?.let { formatDateTime(it) }.orEmpty()
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { onGroupClick(meetupId) }.padding(vertical = 2.dp)
                    )
                }
                // Reviews are edited from the meetup page, so the club list only offers blocking.
                ReviewItem(
                    review = review.asRouteReview().copy(isMine = false),
                    onEdit = {},
                    onDelete = {},
                    onBlock = if (review.isMine) null else ({ onBlockUser(review.author) })
                )
                HorizontalDivider()
            }
        }
    }
}

private fun LazyListScope.membersSection(club: RunningClub, onOpenUser: (String) -> Unit) {
    items(club.members, key = { "member_$it" }) { username ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenUser(username) }
                .padding(vertical = Spacing.m)
        ) {
            Icon(
                painterResource(R.drawable.ic_account_circle),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(Spacing.m))
            Text(username, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (username == club.owner) ClubBadge(stringResource(R.string.club_owner_badge))
        }
    }
}
