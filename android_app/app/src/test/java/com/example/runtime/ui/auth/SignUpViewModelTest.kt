package com.example.runtime.ui.auth

import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.NameAvailability
import com.example.runtime.data.repository.NameAvailabilityRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SignUpViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = NameApi()
    private val viewModel = SignUpViewModel(NameAvailabilityRepository(api))

    @Test
    fun checkNickname_waitsForTypingToPauseThenAsksOnce() = runTest(mainDispatcherRule.dispatcher) {
        viewModel.checkNickname("Ru")
        advanceTimeBy(SignUpViewModel.CHECK_DELAY_MS / 2)
        viewModel.checkNickname(" Runner ")

        assertEquals(NameStatus.Checking, viewModel.nicknameStatus)
        advanceUntilIdle()

        assertEquals(listOf("Runner"), api.requests)
        assertEquals(NameStatus.Available, viewModel.nicknameStatus)
    }

    @Test
    fun takenNicknamesAreReported() = runTest(mainDispatcherRule.dispatcher) {
        api.taken += "alice"

        viewModel.checkNickname("Alice")
        advanceUntilIdle()

        assertEquals(NameStatus.Taken, viewModel.nicknameStatus)
    }

    @Test
    fun blankNicknamesClearTheStatusWithoutAsking() = runTest(mainDispatcherRule.dispatcher) {
        viewModel.checkNickname("bob")
        advanceUntilIdle()
        viewModel.checkNickname("  ")
        advanceUntilIdle()

        assertEquals(NameStatus.Idle, viewModel.nicknameStatus)
        assertEquals(listOf("bob"), api.requests)
    }

    @Test
    fun failedChecksShowNothingAndRetryOnTheNextChange() = runTest(mainDispatcherRule.dispatcher) {
        api.failing = true
        viewModel.checkNickname("erin")
        advanceUntilIdle()
        assertEquals(NameStatus.Idle, viewModel.nicknameStatus)

        api.failing = false
        viewModel.checkNickname("erin")
        advanceUntilIdle()

        assertEquals(NameStatus.Available, viewModel.nicknameStatus)
        assertEquals(2, api.requests.size)
    }

    private class NameApi : FakeApiService() {
        val requests = mutableListOf<String>()
        val taken = mutableSetOf<String>()
        var failing = false

        override suspend fun nameAvailability(nickname: String): ApiResponse<NameAvailability> {
            requests += nickname
            if (failing) throw IOException("offline")
            return ApiResponse(status = "success", data = NameAvailability(nickname.lowercase() !in taken))
        }
    }
}
