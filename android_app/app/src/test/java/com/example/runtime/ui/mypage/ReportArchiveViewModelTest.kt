package com.example.runtime.ui.mypage

import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.ReportArchiveItem
import com.example.runtime.data.remote.RunHistoryItem
import com.example.runtime.data.remote.RunPlan
import com.example.runtime.data.remote.RunReport
import com.example.runtime.data.repository.CoachRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class ReportArchiveViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = ArchiveApi()
    private val viewModel = ReportArchiveViewModel(CoachRepository(api))

    @Test
    fun loadShowsTheArchiveAndAFailureCanBeRetried() {
        api.failList = true
        viewModel.load()
        assertNull(viewModel.reports)
        assertTrue(viewModel.error != null)

        api.failList = false
        viewModel.load()
        assertEquals(listOf(ITEM), viewModel.reports)
        assertNull(viewModel.error)
    }

    @Test
    fun openingAReportRebuildsTheRunForTheReportScreen() {
        viewModel.open(ITEM)

        val state = viewModel.opened as ArchivedReportState.Loaded
        assertEquals(REPORT, state.report)
        assertEquals(listOf(392L, 773L, 1139L), state.result.splitTimes)
        assertEquals(3200, state.result.distanceMeters)
        assertEquals(1210L, state.result.elapsedSeconds)
        assertEquals(1, state.result.offRouteCount)
        assertEquals(1796019123000L, state.result.finishedAtMillis)
        assertEquals(listOf(7), api.opened)
    }

    @Test
    fun aRunFromTheHistoryOpensItsReport() {
        val run = RunHistoryItem(
            id = 7,
            routeId = 3,
            distanceMeters = 3200,
            durationSeconds = 1210,
            finishedAt = "2026-11-30T15:12:03+09:00",
            routeDistance = 3000,
            source = "free",
        )

        viewModel.open(run)

        val state = viewModel.opened as ArchivedReportState.Loaded
        assertEquals("free", state.target.source)
        assertEquals(listOf(392L, 773L, 1139L), state.result.splitTimes)
        assertEquals(listOf(7), api.opened)
    }

    @Test
    fun aFailedOpenCanBeRetriedAndClosingForgetsIt() {
        api.failReport = true
        viewModel.open(ITEM)
        assertTrue(viewModel.opened is ArchivedReportState.Failed)

        api.failReport = false
        viewModel.retryOpen()
        assertTrue(viewModel.opened is ArchivedReportState.Loaded)

        viewModel.close()
        assertNull(viewModel.opened)
    }

    @Test
    fun resetForgetsEverything() {
        viewModel.load()
        viewModel.open(ITEM)

        viewModel.reset()

        assertNull(viewModel.reports)
        assertNull(viewModel.opened)
    }

    private class ArchiveApi : FakeApiService() {
        var failList = false
        var failReport = false
        val opened = mutableListOf<Int>()

        override suspend fun runReports(): ApiResponse<List<ReportArchiveItem>> {
            if (failList) throw IOException("offline")
            return ApiResponse(status = "success", data = listOf(ITEM))
        }

        override suspend fun runReport(runId: Int): ApiResponse<RunReport> {
            if (failReport) throw IOException("offline")
            opened += runId
            return ApiResponse(status = "success", data = REPORT)
        }
    }

    private companion object {
        val ITEM = ReportArchiveItem(runId = 7, finishedAt = "2026-11-30T15:12:03+09:00", distanceMeters = 3200, durationSeconds = 1210)
        val REPORT = RunReport(
            comment = "Steady run.",
            runId = 7,
            distanceMeters = 3200,
            durationSeconds = 1210,
            splitDurations = listOf(392, 381, 366),
            offRouteCount = 1,
            offRouteSeconds = 20,
            finishedAt = "2026-11-30T15:12:03+09:00",
            plan = RunPlan("easy", 3000, 360, 400),
        )
    }
}
