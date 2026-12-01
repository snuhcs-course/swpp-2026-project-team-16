package com.example.runtime.ui.mypage

import com.example.runtime.data.remote.RunHistoryItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneId

class RunHistoryGroupingTest {

    private val seoul = ZoneId.of("Asia/Seoul")

    @Test
    fun groupsRunsByLocalMonthInTheOrderTheyArrive() {
        val runs = listOf(
            run(1, "2026-12-01T08:00:00+09:00", 3000),
            run(2, "2026-11-30T16:30:00Z", 2000),
            run(3, "2026-11-28T03:35:00+09:00", 5000),
            run(4, "2026-10-04T07:00:00+09:00", 8000),
        )

        val months = groupRunsByMonth(runs, seoul)

        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11), YearMonth.of(2026, 10)), months.map { it.month })
        assertEquals(listOf(listOf(1, 2), listOf(3), listOf(4)), months.map { month -> month.runs.map { it.id } })
        assertEquals(5000, months[0].distanceMeters)
    }

    @Test
    fun runsWithAnUnreadableDateGoToAGroupWithoutAMonth() {
        val months = groupRunsByMonth(listOf(run(1, "not a date", 1000)), seoul)

        assertEquals(1, months.size)
        assertEquals(null, months.single().month)
    }

    private fun run(id: Int, finishedAt: String, distance: Int) =
        RunHistoryItem(id = id, routeId = id, distanceMeters = distance, durationSeconds = 600, finishedAt = finishedAt, routeDistance = distance)
}
