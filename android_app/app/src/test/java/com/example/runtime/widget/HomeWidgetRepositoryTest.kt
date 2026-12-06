package com.example.runtime.widget

import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.ChallengeSummary
import com.example.runtime.data.remote.RunHistoryItem
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

class HomeWidgetRepositoryTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = WidgetApi()
    private val tokens = mutableListOf<String>()
    private val repository = HomeWidgetRepository(
        apiFor = { token -> tokens += token; api },
        zone = { ZoneId.of("Asia/Seoul") },
        now = { Instant.parse("2026-12-02T03:00:00Z") },
    )

    @Test
    fun noToken_isLoggedOutWithoutCallingTheServer() = runTest {
        assertEquals(HomeWidgetState.LoggedOut, repository.load(null, previous = null))
        assertEquals(HomeWidgetState.LoggedOut, repository.load("", previous = null))
        assertTrue(tokens.isEmpty())
        assertEquals(0, api.calls)
    }

    @Test
    fun loggedIn_combinesRunsWithTheChallengeSummary() = runTest {
        val state = repository.load("abc", previous = null)

        assertEquals(listOf("abc"), tokens)
        assertEquals(listOf("Asia/Seoul"), api.zones)
        assertEquals(
            HomeWidgetState.Week("2026-11-30", distanceMeters = 5_000, runs = 1, goalMeters = 20_000, streakDays = 3),
            state,
        )
    }

    @Test
    fun offline_returnsNothingSoTheLastNumbersStay() = runTest {
        api.runsError = IOException("offline")

        assertNull(repository.load("abc", previous = HomeWidgetState.Week("2026-11-30", distanceMeters = 1_000)))
    }

    @Test
    fun serverError_returnsNothing() = runTest {
        api.runsError = httpError(500)

        assertNull(repository.load("abc", previous = null))
    }

    @Test
    fun expiredToken_showsTheLoggedOutState() = runTest {
        api.runsError = httpError(401)

        assertEquals(HomeWidgetState.LoggedOut, repository.load("abc", previous = null))
    }

    @Test
    fun summaryFailure_stillShowsRunsAndKeepsTheLastGoal() = runTest {
        api.summaryError = IOException("offline")
        val previous = HomeWidgetState.Week("2026-11-30", distanceMeters = 1_000, runs = 1, goalMeters = 12_000, streakDays = 2)

        val state = repository.load("abc", previous)

        assertEquals(
            HomeWidgetState.Week("2026-11-30", distanceMeters = 5_000, runs = 1, goalMeters = 12_000, streakDays = 2),
            state,
        )
    }

    private fun httpError(code: Int) =
        HttpException(Response.error<Any>(code, """{"status":"error","message":"nope"}""".toResponseBody()))

    private class WidgetApi : FakeApiService() {
        var calls = 0
        val zones = mutableListOf<String>()
        var runsError: Exception? = null
        var summaryError: Exception? = null

        override suspend fun runs(): ApiResponse<List<RunHistoryItem>> {
            calls++
            runsError?.let { throw it }
            return ApiResponse(
                "success",
                data = listOf(
                    HomeWidgetStateTest.run(1, 5_000, "2026-12-01T07:00:00+09:00"),
                    HomeWidgetStateTest.run(2, 9_000, "2026-11-28T07:00:00+09:00"),
                ),
            )
        }

        override suspend fun challenges(timeZone: String): ApiResponse<ChallengeSummary> {
            calls++
            zones += timeZone
            summaryError?.let { throw it }
            return ApiResponse("success", data = HomeWidgetStateTest.summary(goal = 20_000, streak = 3))
        }
    }
}
