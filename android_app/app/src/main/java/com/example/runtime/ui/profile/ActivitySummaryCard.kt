package com.example.runtime.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.ActivitySummary
import com.example.runtime.data.remote.SummaryBadge
import com.example.runtime.ui.challenge.BadgeMedal
import com.example.runtime.ui.common.formatDistance
import com.example.runtime.ui.theme.Spacing

@Composable
fun ActivitySummaryCard(
    summary: ActivitySummary,
    isOwner: Boolean,
    modifier: Modifier = Modifier,
) {
    var openBadge by remember { mutableStateOf<SummaryBadge?>(null) }
    val isPrivate = isOwner && !summary.public
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.profile_summary_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (isPrivate) PrivateChip()
            }
            if (isPrivate) {
                Text(
                    stringResource(R.string.profile_summary_private_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                SummaryStat(
                    stringResource(R.string.profile_summary_month_distance),
                    formatDistance(summary.monthDistanceMeters),
                    Modifier.weight(1f),
                )
                SummaryStat(
                    stringResource(R.string.profile_summary_month_runs),
                    pluralStringResource(R.plurals.profile_summary_runs, summary.monthRuns, summary.monthRuns),
                    Modifier.weight(1f),
                )
                SummaryStat(
                    stringResource(R.string.profile_summary_total_distance),
                    formatDistance(summary.totalDistanceMeters),
                    Modifier.weight(1f),
                )
                SummaryStat(
                    stringResource(R.string.profile_summary_streak),
                    pluralStringResource(R.plurals.profile_summary_days, summary.currentStreak, summary.currentStreak),
                    Modifier.weight(1f),
                )
            }
            if (summary.badges.isEmpty()) {
                Text(
                    stringResource(R.string.profile_summary_no_badges),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    stringResource(R.string.profile_summary_badges),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                    summary.badges.forEach { badge ->
                        BadgeChip(badge, onClick = { openBadge = badge }, modifier = Modifier.weight(1f))
                    }
                    repeat(MAX_BADGES - summary.badges.size.coerceAtMost(MAX_BADGES)) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    openBadge?.let { badge ->
        AlertDialog(
            onDismissRequest = { openBadge = null },
            icon = { BadgeMedal(earned = true, size = 56) },
            title = { Text(badge.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (badge.description.isNotBlank()) Text(badge.description)
                    badge.earnedAt?.let {
                        Text(
                            stringResource(R.string.challenge_badge_earned_on, it),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { openBadge = null }) { Text(stringResource(R.string.action_ok)) } },
        )
    }
}

private const val MAX_BADGES = 3

@Composable
private fun PrivateChip() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = Spacing.s, vertical = 2.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_lock),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            stringResource(R.string.profile_summary_private),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxHeight()) {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BadgeChip(badge: SummaryBadge, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(Spacing.xs),
    ) {
        BadgeMedal(earned = true, size = 24)
        Spacer(Modifier.width(Spacing.xs))
        Text(
            badge.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
