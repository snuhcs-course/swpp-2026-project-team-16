package com.example.runtime.ui.mypage

import com.example.runtime.data.remote.RunHistoryItem
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeParseException

data class RunMonth(val month: YearMonth?, val runs: List<RunHistoryItem>) {
    val distanceMeters: Int get() = runs.sumOf { it.distanceMeters }
}

fun runFinishedAt(run: RunHistoryItem, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime? =
    try {
        OffsetDateTime.parse(run.finishedAt).atZoneSameInstant(zone)
    } catch (e: DateTimeParseException) {
        null
    }

fun groupRunsByMonth(runs: List<RunHistoryItem>, zone: ZoneId = ZoneId.systemDefault()): List<RunMonth> =
    runs.groupBy { run -> runFinishedAt(run, zone)?.let(YearMonth::from) }
        .map { (month, monthRuns) -> RunMonth(month, monthRuns) }
