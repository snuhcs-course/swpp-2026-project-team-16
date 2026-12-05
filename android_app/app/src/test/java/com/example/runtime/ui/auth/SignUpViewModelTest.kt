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

        assertEquals(NameStatus.Checking, viewModel.nicknameStatus("", "Runner"))
        advanceUntilIdle()

        assertEquals(listOf("nickname:Runner"), api.requests)
        assertEquals(NameStatus.Available, viewModel.nicknameStatus("", "Runner"))
    }

    @Test
    fun takenNamesAreReported() = runTest(mainDispatcherRule.dispatcher) {
        api.taken += "alice"

        viewModel.checkUsername("alice")
        advanceUntilIdle()

        assertEquals(NameStatus.Taken, viewModel.usernameStatus)
        assertEquals(listOf("username:alice"), api.requests)
    }

    @Test
    fun blankNamesClearTheStatusWithoutAsking() = runTest(mainDispatcherRule.dispatcher) {
        viewModel.checkUsername("bob")
        advanceUntilIdle()
        viewModel.checkUsername("  ")
        advanceUntilIdle()

        assertEquals(NameStatus.Idle, viewModel.usernameStatus)
        assertEquals(listOf("username:bob"), api.requests)
    }

    @Test
    fun nicknameMatchingTheUsernameFollowsTheUsernameStatus() = runTest(mainDispatcherRule.dispatcher) {
        api.takenNicknames += "carol"

        viewModel.checkUsername("Carol")
        viewModel.checkNickname("carol")
        advanceUntilIdle()

        assertEquals(NameStatus.Available, viewModel.nicknameStatus("Carol", "carol"))
        assertEquals(NameStatus.Taken, viewModel.nicknameStatus("Dave", "carol"))
    }

    @Test
    fun failedChecksShowNothingAndRetryOnTheNextChange() = runTest(mainDispatcherRule.dispatcher) {
        api.failing = true
        viewModel.checkUsername("erin")
        advanceUntilIdle()
        assertEquals(NameStatus.Idle, viewModel.usernameStatus)

        api.failing = false
        viewModel.checkUsername("erin")
        advanceUntilIdle()

        assertEquals(NameStatus.Available, viewModel.usernameStatus)
        assertEquals(2, api.requests.size)
    }

    private class NameApi : FakeApiService() {
        val requests = mutableListOf<String>()
        val taken = mutableSetOf<String>()
        val takenNicknames = mutableSetOf<String>()
        var failing = false

        override suspend fun nameAvailability(username: String?, nickname: String?): ApiResponse<NameAvailability> {
            val name = username ?: nickname!!
            requests += if (username != null) "username:$name" else "nickname:$name"
            if (failing) throw IOException("offline")
            val blocked = if (nickname != null) taken + takenNicknames else taken
            return ApiResponse(status = "success", data = NameAvailability(name.lowercase() !in blocked))
        }
    }
}
