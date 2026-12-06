package com.example.runtime.data.run

import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.RecordRunRequest
import com.example.runtime.data.remote.RunRecord
import com.example.runtime.data.repository.CommunityRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class PendingRunUploaderTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = UploadApi()
    private val queue = InMemoryPendingRunQueue()
    private var user: String? = "runner"
    private var refreshes = 0
    private val uploader = PendingRunUploader(
        queue = { queue },
        upload = { CommunityRepository(api).recordRun(it) },
        currentUser = { user },
        onUploaded = { refreshes++ },
    )

    private fun pending(clientId: String, queuedAt: Long, owner: String = "runner") = PendingRun(
        owner = owner,
        request = RecordRunRequest(routeId = 42, distanceMeters = 3000, durationSeconds = 1200, clientId = clientId),
        queuedAtMillis = queuedAt,
    )

    @Test
    fun queue_replacesARunWithTheSameClientId() {
        queue.add(pending("a", 1))
        queue.add(pending("a", 2))
        queue.add(pending("b", 3))

        assertEquals(listOf("a" to 2L, "b" to 3L), queue.all().map { it.request.clientId to it.queuedAtMillis })
    }

    @Test
    fun queue_ignoresRunsWithoutAClientId() {
        queue.add(pending("a", 1).let { it.copy(request = it.request.copy(clientId = null)) })

        assertTrue(queue.all().isEmpty())
    }

    @Test
    fun uploadAll_sendsTheOldestFirstAndRemovesEachSavedRun() = runTest {
        queue.add(pending("new", 20))
        queue.add(pending("old", 10))

        assertEquals(2, uploader.uploadAll())

        assertEquals(listOf("old", "new"), api.uploaded.map { it.clientId })
        assertTrue(queue.all().isEmpty())
        assertEquals(1, refreshes)
    }

    @Test
    fun uploadAll_stopsAndKeepsRunsWhenTheNetworkFails() = runTest {
        queue.add(pending("a", 1))
        queue.add(pending("b", 2))
        api.failures["a"] = { throw IOException("offline") }

        assertEquals(0, uploader.uploadAll())

        assertEquals(listOf("a"), api.uploaded.map { it.clientId })
        assertEquals(listOf("a", "b"), queue.all().map { it.request.clientId })
        assertEquals(0, refreshes)
    }

    @Test
    fun uploadAll_keepsRunsOnServerErrors() = runTest {
        queue.add(pending("a", 1))
        api.failures["a"] = { throw http(500) }

        uploader.uploadAll()

        assertEquals(listOf("a"), queue.all().map { it.request.clientId })
    }

    @Test
    fun uploadAll_dropsRunsTheServerRejects() = runTest {
        queue.add(pending("bad", 1))
        queue.add(pending("good", 2))
        api.failures["bad"] = { throw http(400) }

        assertEquals(1, uploader.uploadAll())

        assertEquals(listOf("bad", "good"), api.uploaded.map { it.clientId })
        assertTrue(queue.all().isEmpty())
    }

    @Test
    fun uploadAll_keepsRunsWhenTheSessionIsRejected() = runTest {
        queue.add(pending("a", 1))
        api.failures["a"] = { throw http(401) }

        uploader.uploadAll()

        assertEquals(1, queue.all().size)
    }

    @Test
    fun uploadAll_onlySendsTheCurrentUsersRuns() = runTest {
        queue.add(pending("mine", 1))
        queue.add(pending("theirs", 2, owner = "someone"))

        uploader.uploadAll()

        assertEquals(listOf("mine"), api.uploaded.map { it.clientId })
        assertEquals(listOf("theirs"), queue.all().map { it.request.clientId })
    }

    @Test
    fun uploadAll_waitsForALoggedInUser() = runTest {
        user = null
        queue.add(pending("a", 1))

        assertEquals(0, uploader.uploadAll())

        assertTrue(api.uploaded.isEmpty())
        assertEquals(1, queue.all().size)
    }

    @Test
    fun start_uploadsWhenOnlineAndAgainAfterReconnecting() = runTest {
        val online = MutableStateFlow(false)
        queue.add(pending("a", 1))
        val job = uploader.start(this, online)
        testScheduler.runCurrent()
        assertTrue(api.uploaded.isEmpty())

        online.value = true
        testScheduler.runCurrent()
        assertTrue(queue.all().isEmpty())

        queue.add(pending("b", 2))
        online.value = false
        testScheduler.runCurrent()
        online.value = true
        testScheduler.runCurrent()

        assertEquals(listOf("a", "b"), api.uploaded.map { it.clientId })
        job.cancel()
    }

    private fun http(code: Int) = HttpException(Response.error<Any>(code, "{}".toResponseBody()))

    private class UploadApi : FakeApiService() {
        val uploaded = mutableListOf<RecordRunRequest>()
        val failures = mutableMapOf<String, () -> Nothing>()

        override suspend fun recordRun(body: RecordRunRequest): ApiResponse<RunRecord> {
            uploaded += body
            failures[body.clientId]?.invoke()
            return ApiResponse(status = "success", data = RunRecord(id = uploaded.size, routeId = 42))
        }
    }
}
