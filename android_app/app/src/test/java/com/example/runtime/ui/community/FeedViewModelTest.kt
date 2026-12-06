package com.example.runtime.ui.community

import com.example.runtime.R
import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.FeedPage
import com.example.runtime.data.remote.FeedRun
import com.example.runtime.data.remote.FeedUser
import com.example.runtime.data.remote.FollowUser
import com.example.runtime.data.remote.KudosState
import com.example.runtime.data.repository.FeedRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import com.example.runtime.ui.common.UiText
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class FeedViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FeedApi()
    private val viewModel by lazy { FeedViewModel(FeedRepository(api)) }

    @Test
    fun refresh_loadsTheFirstPage() {
        viewModel.refresh()

        assertEquals(listOf(5, 4), viewModel.items.map { it.id })
        assertEquals(4, viewModel.nextBefore)
        assertTrue(viewModel.hasLoaded)
        assertTrue(viewModel.canLoadMore)
        assertNull(viewModel.error)
    }

    @Test
    fun loadMore_appendsTheNextPageWithoutDuplicates() {
        viewModel.refresh()

        viewModel.loadMore()
        viewModel.loadMore()

        assertEquals(listOf(5, 4, 3), viewModel.items.map { it.id })
        assertEquals(listOf(null, 4), api.befores)
        assertFalse(viewModel.canLoadMore)
    }

    @Test
    fun refresh_failureShowsTheError() {
        api.failFeed = true

        viewModel.refresh()

        assertEquals(UiText.Resource(R.string.error_network), viewModel.error)
        assertFalse(viewModel.hasLoaded)
        assertTrue(viewModel.items.isEmpty())
    }

    @Test
    fun toggleKudos_updatesTheCardBeforeTheServerAnswers() {
        viewModel.refresh()
        val gate = CompletableDeferred<Unit>()
        api.kudosGate = gate

        viewModel.toggleKudos(5)

        assertTrue(viewModel.items.first { it.id == 5 }.hasKudos)
        assertEquals(3, viewModel.items.first { it.id == 5 }.kudosCount)
        gate.complete(Unit)
        assertEquals(listOf(5), api.given)
        assertEquals(7, viewModel.items.first { it.id == 5 }.kudosCount)
    }

    @Test
    fun toggleKudos_removesAGivenKudos() {
        viewModel.refresh()

        viewModel.toggleKudos(4)

        assertEquals(listOf(4), api.removed)
        assertFalse(viewModel.items.first { it.id == 4 }.hasKudos)
        assertEquals(0, viewModel.items.first { it.id == 4 }.kudosCount)
    }

    @Test
    fun toggleKudos_failureRestoresTheCardAndShowsTheError() {
        viewModel.refresh()
        api.failKudos = true

        viewModel.toggleKudos(5)

        val run = viewModel.items.first { it.id == 5 }
        assertFalse(run.hasKudos)
        assertEquals(2, run.kudosCount)
        assertEquals(UiText.Resource(R.string.error_network), viewModel.kudosError)
        viewModel.clearKudosError()
        assertNull(viewModel.kudosError)
    }

    @Test
    fun toggleKudos_ignoresTapsWhileARequestIsPending() {
        viewModel.refresh()
        val gate = CompletableDeferred<Unit>()
        api.kudosGate = gate

        viewModel.toggleKudos(5)
        viewModel.toggleKudos(5)
        gate.complete(Unit)

        assertEquals(listOf(5), api.given)
        assertTrue(api.removed.isEmpty())
    }

    @Test
    fun openKudos_loadsWhoCheeredAndCloseClearsIt() {
        viewModel.refresh()

        viewModel.openKudos(4)

        assertEquals(4, viewModel.kudosRunId)
        assertEquals(listOf("amy"), viewModel.kudosUsers?.map { it.username })
        viewModel.closeKudos()
        assertNull(viewModel.kudosRunId)
        assertNull(viewModel.kudosUsers)
    }

    @Test
    fun openKudos_failureShowsTheError() {
        api.failKudos = true

        viewModel.openKudos(4)

        assertNull(viewModel.kudosUsers)
        assertEquals(UiText.Resource(R.string.error_network), viewModel.kudosUsersError)
    }

    @Test
    fun reset_forgetsTheFeed() {
        viewModel.refresh()
        viewModel.openKudos(4)

        viewModel.reset()

        assertTrue(viewModel.items.isEmpty())
        assertFalse(viewModel.hasLoaded)
        assertNull(viewModel.nextBefore)
        assertNull(viewModel.kudosRunId)
    }

    private class FeedApi : FakeApiService() {
        var failFeed = false
        var failKudos = false
        var kudosGate: CompletableDeferred<Unit>? = null
        val befores = mutableListOf<Int?>()
        val given = mutableListOf<Int>()
        val removed = mutableListOf<Int>()

        override suspend fun friendsFeed(before: Int?, limit: Int?): ApiResponse<FeedPage> {
            befores.add(before)
            if (failFeed) throw IOException("offline")
            return if (before == null) {
                ApiResponse("success", data = FeedPage(listOf(run(5, 2, false), run(4, 1, true)), nextBefore = 4))
            } else {
                ApiResponse("success", data = FeedPage(listOf(run(4, 1, true), run(3, 0, false)), nextBefore = null))
            }
        }

        override suspend fun giveKudos(runId: Int): ApiResponse<KudosState> {
            kudosGate?.await()
            if (failKudos) throw IOException("offline")
            given.add(runId)
            return ApiResponse("success", data = KudosState(runId, kudosCount = 7, hasKudos = true))
        }

        override suspend fun removeKudos(runId: Int): ApiResponse<KudosState> {
            kudosGate?.await()
            if (failKudos) throw IOException("offline")
            removed.add(runId)
            return ApiResponse("success", data = KudosState(runId, kudosCount = 0, hasKudos = false))
        }

        override suspend fun kudosUsers(runId: Int): ApiResponse<List<FollowUser>> {
            if (failKudos) throw IOException("offline")
            return ApiResponse("success", data = listOf(FollowUser(username = "amy")))
        }

        private fun run(id: Int, kudos: Int, hasKudos: Boolean) = FeedRun(
            id = id,
            user = FeedUser(username = "runner$id"),
            finishedAt = "2026-12-0${id}T07:00:00+09:00",
            distanceMeters = 5000,
            durationSeconds = 1800,
            kudosCount = kudos,
            hasKudos = hasKudos,
        )
    }
}
