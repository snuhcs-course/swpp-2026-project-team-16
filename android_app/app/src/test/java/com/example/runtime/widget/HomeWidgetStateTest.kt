package com.example.runtime.widget

import com.example.runtime.data.remote.ChallengeGoals
import com.example.runtime.data.remote.ChallengeStreak
import com.example.runtime.data.remote.ChallengeSummary
import com.example.runtime.data.remote.ChallengeTotals
import com.example.runtime.data.remote.RunHistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class HomeWidgetStateTest {

    private val seoul = ZoneId.of("Asia/Seoul")
    private val week = WidgetWeek.of(LocalDate.of(2026, 12, 2))

    @Test
    fun week_startsOnMondayAndEndsOnSunday() {
        assertEquals(LocalDate.of(2026, 11, 30), week.start)
        assertEquals(LocalDate.of(2026, 12, 6), week.end)
        assertEquals(week, WidgetWeek.of(LocalDate.of(2026, 11, 30)))
        assertEquals(week, WidgetWeek.of(LocalDate.of(2026, 12, 6)))
        assertEquals(LocalDate.of(2026, 12, 7), WidgetWeek.of(LocalDate.of(2026, 12, 7)).start)
    }

    @Test
    fun week_usesThePhoneTimeZone() {
        val sundayNightInSeoul = Instant.parse("2026-12-06T14:30:00Z")
        assertEquals(LocalDate.of(2026, 11, 30), WidgetWeek.of(sundayNightInSeoul, seoul).start)
        assertEquals(LocalDate.of(2026, 12, 7), WidgetWeek.of(Instant.parse("2026-12-06T15:30:00Z"), seoul).start)
        assertEquals(LocalDate.of(2026, 11, 30), WidgetWeek.of(Instant.parse("2026-12-06T15:30:00Z"), ZoneId.of("UTC")).start)
    }

    @Test
    fun week_containsOnlyDaysFromMondayToSunday() {
        assertTrue(week.contains(Instant.parse("2026-11-29T15:00:00Z"), seoul))
        assertTrue(week.contains(Instant.parse("2026-12-06T14:59:59Z"), seoul))
        assertFalse(week.contains(Instant.parse("2026-11-29T14:59:59Z"), seoul))
        assertFalse(week.contains(Instant.parse("2026-12-06T15:00:00Z"), seoul))
    }

    @Test
    fun widgetKm_showsOneDecimalWithoutRoundingUp() {
        assertEquals("0.0", widgetKm(0))
        assertEquals("12.4", widgetKm(12_490))
        assertEquals("9.9", widgetKm(9_999))
        assertEquals("42.1", widgetKm(42_195))
        assertEquals("0.0", widgetKm(-50))
    }

    @Test
    fun widgetGoalKm_dropsTrailingZeros() {
        assertEquals("20", widgetGoalKm(20_000))
        assertEquals("12.5", widgetGoalKm(12_500))
        assertEquals("10", widgetGoalKm(9_999))
    }

    @Test
    fun goalProgress_isClampedAndPercentKeepsGoingPastTheGoal() {
        val halfway = HomeWidgetState.Week("2026-11-30", distanceMeters = 10_000, goalMeters = 20_000)
        assertEquals(0.5f, halfway.goalProgress, 0.0001f)
        assertEquals(50, halfway.goalPercent)
        assertFalse(halfway.goalReached)

        val beyond = halfway.copy(distanceMeters = 25_000)
        assertEquals(1f, beyond.goalProgress, 0.0001f)
        assertEquals(125, beyond.goalPercent)
        assertTrue(beyond.goalReached)
    }

    @Test
    fun noGoal_hasNoProgress() {
        val state = HomeWidgetState.Week("2026-11-30", distanceMeters = 5_000)
        assertFalse(state.hasGoal)
        assertEquals(0f, state.goalProgress, 0.0001f)
        assertEquals(0, state.goalPercent)
        assertFalse(state.goalReached)
    }

    @Test
    fun forWeek_resetsLastWeeksNumbersButKeepsTheGoal() {
        val current = HomeWidgetState.Week("2026-11-30", distanceMeters = 8_000, runs = 2, goalMeters = 20_000, streakDays = 3)
        assertSame(current, current.forWeek(week))

        val nextWeek = current.forWeek(WidgetWeek.of(LocalDate.of(2026, 12, 8)))
        assertEquals(HomeWidgetState.Week("2026-12-07", goalMeters = 20_000), nextWeek)
    }

    @Test
    fun codec_roundTripsBothStates() {
        val week = HomeWidgetState.Week("2026-11-30", distanceMeters = 8_000, runs = 2, goalMeters = 20_000, streakDays = 3)
        assertEquals(week, HomeWidgetCodec.decode(HomeWidgetCodec.encode(week)))
        assertEquals(HomeWidgetState.LoggedOut, HomeWidgetCodec.decode(HomeWidgetCodec.encode(HomeWidgetState.LoggedOut)))
        assertNull(HomeWidgetCodec.decode("not json"))
    }

    @Test
    fun mapper_countsOnlyThisWeeksRuns() {
        val runs = listOf(
            run(1, 5_200, "2026-12-06T14:00:00Z"),
            run(2, 3_100, "2026-11-30T09:00:00+09:00"),
            run(3, 10_000, "2026-11-29T23:59:00+09:00"),
            run(4, 7_000, "not a date"),
        )

        val state = HomeWidgetMapper.map(runs, summary(goal = 20_000, streak = 4), previous = null, week = week, zone = seoul)

        assertEquals(HomeWidgetState.Week("2026-11-30", distanceMeters = 8_300, runs = 2, goalMeters = 20_000, streakDays = 4), state)
    }

    @Test
    fun mapper_withoutSummaryKeepsThePreviousGoalAndStreak() {
        val previous = HomeWidgetState.Week("2026-11-30", distanceMeters = 1_000, runs = 1, goalMeters = 15_000, streakDays = 2)

        val state = HomeWidgetMapper.map(emptyList(), summary = null, previous = previous, week = week, zone = seoul)

        assertEquals(HomeWidgetState.Week("2026-11-30", goalMeters = 15_000, streakDays = 2), state)
    }

    @Test
    fun mapper_dropsAStaleStreakFromAnEarlierWeek() {
        val previous = HomeWidgetState.Week("2026-11-23", goalMeters = 15_000, streakDays = 6)

        val state = HomeWidgetMapper.map(emptyList(), summary = null, previous = previous, week = week, zone = seoul)

        assertEquals(HomeWidgetState.Week("2026-11-30", goalMeters = 15_000, streakDays = 0), state)
    }

    @Test
    fun mapper_afterLogoutStartsFromScratch() {
        val state = HomeWidgetMapper.map(emptyList(), summary = null, previous = HomeWidgetState.LoggedOut, week = week, zone = seoul)

        assertEquals(HomeWidgetState.emptyWeek(week), state)
    }

    companion object {
        fun run(id: Int, meters: Int, finishedAt: String) = RunHistoryItem(
            id = id,
            routeId = id,
            distanceMeters = meters,
            durationSeconds = 600,
            finishedAt = finishedAt,
            routeDistance = meters,
        )

        fun summary(goal: Int, streak: Int) = ChallengeSummary(
            goals = ChallengeGoals(weeklyGoalMeters = goal, weekMeters = 999_999),
            streak = ChallengeStreak(current = streak, best = streak),
            totals = ChallengeTotals(),
        )
    }
}
