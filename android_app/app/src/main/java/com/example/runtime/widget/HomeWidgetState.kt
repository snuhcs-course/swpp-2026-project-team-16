package com.example.runtime.widget

import com.example.runtime.data.remote.ChallengeSummary
import com.example.runtime.data.remote.RunHistoryItem
import com.example.runtime.ui.common.parseInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class WidgetWeek(val start: LocalDate, val end: LocalDate) {
    fun contains(instant: Instant, zone: ZoneId): Boolean {
        val day = instant.atZone(zone).toLocalDate()
        return !day.isBefore(start) && !day.isAfter(end)
    }

    companion object {
        fun of(today: LocalDate): WidgetWeek {
            val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return WidgetWeek(start, start.plusDays(6))
        }

        fun of(now: Instant, zone: ZoneId): WidgetWeek = of(now.atZone(zone).toLocalDate())
    }
}

@Serializable
sealed interface HomeWidgetState {

    @Serializable
    @SerialName("logged_out")
    data object LoggedOut : HomeWidgetState

    @Serializable
    @SerialName("week")
    data class Week(
        @SerialName("week_start") val weekStart: String,
        @SerialName("distance_m") val distanceMeters: Int = 0,
        val runs: Int = 0,
        @SerialName("goal_m") val goalMeters: Int = 0,
        @SerialName("streak_days") val streakDays: Int = 0,
    ) : HomeWidgetState {

        val hasGoal: Boolean get() = goalMeters > 0

        val goalProgress: Float
            get() = if (goalMeters <= 0) 0f else (distanceMeters.toFloat() / goalMeters).coerceIn(0f, 1f)

        val goalPercent: Int
            get() = if (goalMeters <= 0) 0 else (distanceMeters.toLong() * 100 / goalMeters).toInt()

        val goalReached: Boolean get() = hasGoal && distanceMeters >= goalMeters

        fun forWeek(week: WidgetWeek): Week {
            val start = week.start.toString()
            if (weekStart == start) return this
            return Week(weekStart = start, goalMeters = goalMeters)
        }
    }

    companion object {
        fun emptyWeek(week: WidgetWeek): Week = Week(weekStart = week.start.toString())
    }
}

object HomeWidgetMapper {

    fun map(
        runs: List<RunHistoryItem>,
        summary: ChallengeSummary?,
        previous: HomeWidgetState?,
        week: WidgetWeek,
        zone: ZoneId,
    ): HomeWidgetState.Week {
        val thisWeek = runs.filter { run -> parseInstant(run.finishedAt)?.let { week.contains(it, zone) } == true }
        val last = (previous as? HomeWidgetState.Week)?.forWeek(week)
        return HomeWidgetState.Week(
            weekStart = week.start.toString(),
            distanceMeters = thisWeek.sumOf { it.distanceMeters.coerceAtLeast(0) },
            runs = thisWeek.size,
            goalMeters = summary?.goals?.weeklyGoalMeters ?: last?.goalMeters ?: 0,
            streakDays = summary?.streak?.current ?: last?.streakDays ?: 0,
        )
    }
}

fun widgetKm(meters: Int): String =
    BigDecimal(meters.coerceAtLeast(0))
        .divide(BigDecimal(1000))
        .setScale(1, RoundingMode.DOWN)
        .let { String.format(Locale.US, "%.1f", it) }

fun widgetGoalKm(meters: Int): String =
    BigDecimal(meters.coerceAtLeast(0))
        .divide(BigDecimal(1000))
        .setScale(1, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
