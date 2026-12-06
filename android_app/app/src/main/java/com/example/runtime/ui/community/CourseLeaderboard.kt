package com.example.runtime.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.CourseLeaderboard
import com.example.runtime.data.remote.LeaderboardEntry
import com.example.runtime.ui.common.RemoteImage
import com.example.runtime.ui.common.formatDuration
import com.example.runtime.ui.common.formatKm
import com.example.runtime.ui.common.formatPaceSeconds
import com.example.runtime.ui.common.parseInstant
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.mypage.ProfileAvatar
import com.example.runtime.ui.theme.Spacing
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun CourseLeaderboardSection(
    state: LeaderboardState,
    isLoggedIn: Boolean,
    onRetry: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.leaderboard_title), style = MaterialTheme.typography.titleLarge)
        when (state) {
            LeaderboardState.Loading -> {
                Spacer(modifier = Modifier.height(Spacing.m))
                repeat(3) {
                    Box(modifier = Modifier.fillMaxWidth().height(44.dp).padding(vertical = Spacing.xs).placeholder())
                }
            }
            LeaderboardState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                LeaderboardHint(stringResource(R.string.leaderboard_failed), modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
            is LeaderboardState.Loaded -> LeaderboardContent(state.leaderboard, isLoggedIn, onOpenUser)
        }
    }
}

@Composable
private fun LeaderboardContent(leaderboard: CourseLeaderboard, isLoggedIn: Boolean, onOpenUser: (String) -> Unit) {
    Text(
        stringResource(R.string.leaderboard_rule, formatKm(leaderboard.completionDistance)),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.xs),
    )
    Spacer(modifier = Modifier.height(Spacing.s))
    if (leaderboard.entries.isEmpty()) {
        LeaderboardHint(stringResource(R.string.leaderboard_empty))
    }
    leaderboard.entries.forEach { entry ->
        LeaderboardRow(entry, onClick = { onOpenUser(entry.username) })
    }
    Spacer(modifier = Modifier.height(Spacing.s))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(Spacing.s))
    Text(
        stringResource(R.string.leaderboard_my_record),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val me = leaderboard.me
    when {
        me != null -> LeaderboardRow(
            me,
            onClick = { onOpenUser(me.username) },
            modifier = Modifier
                .padding(top = Spacing.xs)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainer),
        )
        isLoggedIn -> LeaderboardHint(stringResource(R.string.leaderboard_no_record))
        else -> LeaderboardHint(stringResource(R.string.leaderboard_log_in))
    }
}

@Composable
private fun LeaderboardRow(entry: LeaderboardEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = entry.displayName.ifBlank { entry.username }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.s, vertical = Spacing.s),
    ) {
        Text(
            stringResource(R.string.leaderboard_rank, entry.rank),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (entry.rank <= PODIUM) FontWeight.Bold else FontWeight.Normal,
            color = if (entry.rank <= PODIUM) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(40.dp),
        )
        LeaderboardAvatar(entry.avatarUrl, name)
        Spacer(modifier = Modifier.width(Spacing.s))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.isMe) {
                    Text(
                        stringResource(R.string.profile_me),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                formatRecordDate(entry.finishedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatDuration(entry.durationSeconds.toLong()), style = MaterialTheme.typography.titleSmall)
            Text(
                formatPaceSeconds(entry.paceSecondsPerKm),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LeaderboardAvatar(url: String?, name: String) {
    if (url == null) {
        ProfileAvatar(bytes = null, initial = name, size = AVATAR_SIZE)
    } else {
        RemoteImage(
            url = url,
            contentDescription = null,
            maxSide = AVATAR_MAX_SIDE,
            modifier = Modifier.size(AVATAR_SIZE).clip(CircleShape),
        )
    }
}

@Composable
private fun LeaderboardHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(vertical = Spacing.s),
    )
}

private fun formatRecordDate(value: String): String =
    parseInstant(value)?.atZone(ZoneId.systemDefault())
        ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
        ?: value.take(10)

private const val PODIUM = 3
private const val AVATAR_MAX_SIDE = 128
private val AVATAR_SIZE = 36.dp
