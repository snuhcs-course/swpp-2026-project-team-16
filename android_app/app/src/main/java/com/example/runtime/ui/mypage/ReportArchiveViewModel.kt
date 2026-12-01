package com.example.runtime.ui.mypage

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.data.remote.ReportArchiveItem
import com.example.runtime.data.remote.RunHistoryItem
import com.example.runtime.data.remote.RunReport
import com.example.runtime.data.repository.CoachRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import com.example.runtime.ui.route.RunResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

data class ReportTarget(
    val runId: Int,
    val finishedAt: String,
    val distanceMeters: Int,
    val durationSeconds: Long,
    val source: String,
)

fun ReportArchiveItem.toReportTarget() = ReportTarget(runId, finishedAt, distanceMeters, durationSeconds, source)

fun RunHistoryItem.toReportTarget() = ReportTarget(id, finishedAt, distanceMeters, durationSeconds, source)

sealed interface ArchivedReportState {
    val target: ReportTarget

    data class Loading(override val target: ReportTarget) : ArchivedReportState
    data class Loaded(override val target: ReportTarget, val report: RunReport, val result: RunResult) : ArchivedReportState
    data class Failed(override val target: ReportTarget, val message: UiText) : ArchivedReportState
}

fun RunReport.toRunResult(target: ReportTarget): RunResult = RunResult(
    distanceMeters = distanceMeters ?: target.distanceMeters,
    elapsedSeconds = durationSeconds ?: target.durationSeconds,
    splitTimes = splitDurations.runningReduce(Long::plus),
    offRouteCount = offRouteCount,
    offRouteSeconds = offRouteSeconds,
    finishedAtMillis = parseMillis(finishedAt ?: target.finishedAt),
)

private fun parseMillis(value: String): Long =
    try {
        OffsetDateTime.parse(value).toInstant().toEpochMilli()
    } catch (e: DateTimeParseException) {
        0L
    }

class ReportArchiveViewModel(
    private val repository: CoachRepository = CoachRepository(),
) : ViewModel() {

    var reports by mutableStateOf<List<ReportArchiveItem>?>(null)
        private set
    var error by mutableStateOf<UiText?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var opened by mutableStateOf<ArchivedReportState?>(null)
        private set

    private var loadJob: Job? = null
    private var openJob: Job? = null

    fun load() {
        error = null
        isLoading = true
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                reports = repository.runReports()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            } finally {
                isLoading = false
            }
        }
    }

    fun open(item: ReportArchiveItem) = open(item.toReportTarget())

    fun open(run: RunHistoryItem) = open(run.toReportTarget())

    fun open(target: ReportTarget) {
        openJob?.cancel()
        opened = ArchivedReportState.Loading(target)
        openJob = viewModelScope.launch {
            opened = try {
                val report = repository.runReport(target.runId)
                ArchivedReportState.Loaded(target, report, report.toRunResult(target))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ArchivedReportState.Failed(target, e.toUiText())
            }
        }
    }

    fun retryOpen() {
        opened?.target?.let(::open)
    }

    fun close() {
        openJob?.cancel()
        opened = null
    }

    fun reset() {
        loadJob?.cancel()
        openJob?.cancel()
        reports = null
        error = null
        isLoading = false
        opened = null
    }
}
