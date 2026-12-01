package com.example.runtime.ui.mypage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtime.R
import com.example.runtime.data.remote.ReportArchiveItem
import com.example.runtime.data.remote.RunPlan
import com.example.runtime.ui.common.EmptyState
import com.example.runtime.ui.common.asString
import com.example.runtime.ui.common.formatDistance
import com.example.runtime.ui.common.formatDuration
import com.example.runtime.ui.common.placeholder
import com.example.runtime.ui.common.routeTitle
import com.example.runtime.ui.route.ReportState
import com.example.runtime.ui.route.RunRecordState
import com.example.runtime.ui.route.RunReportScreen
import com.example.runtime.ui.route.RunType
import com.example.runtime.ui.route.formatPaceClock
import com.example.runtime.ui.theme.Spacing
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

private val ARCHIVE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")

@Composable
fun ReportArchiveScreen(
    viewModel: ReportArchiveViewModel,
    onBack: () -> Unit,
    onOpen: (ReportArchiveItem) -> Unit,
) {
    LaunchedEffect(Unit) { viewModel.load() }
    BackHandler(onBack = onBack)

    Column(modifier = Modifier.fillMaxSize()) {
        ArchiveTopBar(stringResource(R.string.report_archive_title), onBack)
        Text(
            stringResource(R.string.report_archive_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.l)
        )
        viewModel.error?.let {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.l)
            ) {
                Text(it.asString(), color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(onClick = viewModel::load) { Text(stringResource(R.string.action_retry)) }
            }
        }
        val reports = viewModel.reports
        when {
            reports == null && viewModel.error == null -> Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.padding(Spacing.m)
            ) {
                repeat(4) { Box(modifier = Modifier.fillMaxWidth().height(120.dp).placeholder(MaterialTheme.shapes.medium)) }
            }
            reports == null -> Unit
            reports.isEmpty() -> EmptyState(
                icon = R.drawable.ic_rate_review,
                title = stringResource(R.string.report_archive_empty_title),
                message = stringResource(R.string.report_archive_empty_message),
                modifier = Modifier.fillMaxSize()
            )
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                contentPadding = PaddingValues(Spacing.m)
            ) {
                items(reports, key = { it.runId }) { item ->
                    ReportArchiveCard(item = item, onClick = { onOpen(item) })
                }
            }
        }
    }
}

@Composable
private fun ArchiveTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ReportArchiveCard(item: ReportArchiveItem, onClick: () -> Unit) {
    val runType = RunType.from(item.runType)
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
                    formatArchiveTime(item.finishedAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (runType != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = MaterialTheme.shapes.extraLarge
                    ) {
                        Text(
                            stringResource(runType.label),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = Spacing.xs)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(Spacing.xs))
            Text(
                item.sharedTitle.ifBlank { routeTitle(item.startName, item.endName, item.routeDistance) },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(
                    formatDistance(item.distanceMeters),
                    formatDuration(item.durationSeconds),
                    item.averagePaceSeconds?.let { "${formatPaceClock(it)} /km" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium
            )
            if (item.judgedSplitCount > 0) {
                Text(
                    stringResource(R.string.report_archive_in_range, item.inRangeCount, item.judgedSplitCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.comment.isNotBlank()) {
                Spacer(modifier = Modifier.height(Spacing.s))
                Row {
                    Icon(
                        painterResource(R.drawable.ic_rate_review),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp).padding(top = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.s))
                    Text(
                        item.comment,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ArchivedReportScreen(
    viewModel: ReportArchiveViewModel,
    onBack: () -> Unit,
    onPlanNextRun: (RunPlan) -> Unit,
    onPlanSimilar: (Int) -> Unit,
) {
    BackHandler(onBack = onBack)
    val state = viewModel.opened ?: return
    Column(modifier = Modifier.fillMaxSize()) {
        ArchiveTopBar(stringResource(R.string.report_detail_title), onBack)
        when (state) {
            is ArchivedReportState.Loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is ArchivedReportState.Failed -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(Spacing.l)
            ) {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::retryOpen) { Text(stringResource(R.string.action_retry)) }
            }
            is ArchivedReportState.Loaded -> {
                val reportState = remember(state.report) { ReportState.Loaded(state.report) }
                RunReportScreen(
                    result = state.result,
                    plan = state.report.plan,
                    isLoggedIn = true,
                    recordState = RunRecordState.Idle,
                    reportState = reportState,
                    onRetryReport = viewModel::retryOpen,
                    onPlanNextRun = onPlanNextRun,
                    onDone = onBack,
                    shareAction = {},
                    isFree = state.target.source == "free",
                    onPlanSimilar = { onPlanSimilar(state.result.distanceMeters) },
                )
            }
        }
    }
}

private fun formatArchiveTime(finishedAt: String): String =
    try {
        OffsetDateTime.parse(finishedAt).atZoneSameInstant(ZoneId.systemDefault()).format(ARCHIVE_TIME_FORMAT)
    } catch (e: DateTimeParseException) {
        finishedAt.take(16).replace('T', ' ')
    }
