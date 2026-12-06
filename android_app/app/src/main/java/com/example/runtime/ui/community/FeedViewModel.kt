package com.example.runtime.ui.community

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.data.remote.FeedRun
import com.example.runtime.data.remote.FollowUser
import com.example.runtime.data.repository.FeedRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class FeedViewModel(
    private val repository: FeedRepository = FeedRepository(),
) : ViewModel() {

    var items by mutableStateOf<List<FeedRun>>(emptyList())
        private set
    var hasLoaded by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var isLoadingMore by mutableStateOf(false)
        private set
    var error by mutableStateOf<UiText?>(null)
        private set
    var kudosError by mutableStateOf<UiText?>(null)
        private set
    var nextBefore by mutableStateOf<Int?>(null)
        private set

    var kudosRunId by mutableStateOf<Int?>(null)
        private set
    var kudosUsers by mutableStateOf<List<FollowUser>?>(null)
        private set
    var kudosUsersError by mutableStateOf<UiText?>(null)
        private set

    private val pendingKudos = mutableSetOf<Int>()
    private var refreshJob: Job? = null
    private var moreJob: Job? = null
    private var kudosUsersJob: Job? = null

    val canLoadMore: Boolean get() = nextBefore != null

    fun refresh() {
        if (isLoading) return
        isLoading = true
        error = null
        moreJob?.cancel()
        isLoadingMore = false
        refreshJob = viewModelScope.launch {
            try {
                val page = repository.feed()
                items = page.items
                nextBefore = page.nextBefore
                hasLoaded = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            } finally {
                isLoading = false
            }
        }
    }

    fun loadMore() {
        val before = nextBefore ?: return
        if (isLoading || isLoadingMore) return
        isLoadingMore = true
        moreJob = viewModelScope.launch {
            try {
                val page = repository.feed(before)
                val known = items.map { it.id }.toSet()
                items = items + page.items.filterNot { it.id in known }
                nextBefore = page.nextBefore
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            } finally {
                isLoadingMore = false
            }
        }
    }

    fun toggleKudos(runId: Int) {
        val run = items.firstOrNull { it.id == runId } ?: return
        if (!pendingKudos.add(runId)) return
        val give = !run.hasKudos
        kudosError = null
        update(runId) { it.copy(hasKudos = give, kudosCount = (it.kudosCount + if (give) 1 else -1).coerceAtLeast(0)) }
        viewModelScope.launch {
            try {
                val state = repository.setKudos(runId, give)
                update(runId) { it.copy(hasKudos = state.hasKudos, kudosCount = state.kudosCount) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update(runId) { it.copy(hasKudos = run.hasKudos, kudosCount = run.kudosCount) }
                kudosError = e.toUiText()
            } finally {
                pendingKudos.remove(runId)
            }
        }
    }

    fun clearKudosError() {
        kudosError = null
    }

    fun openKudos(runId: Int) {
        kudosUsersJob?.cancel()
        kudosRunId = runId
        kudosUsers = null
        kudosUsersError = null
        kudosUsersJob = viewModelScope.launch {
            try {
                kudosUsers = repository.kudosUsers(runId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                kudosUsersError = e.toUiText()
            }
        }
    }

    fun closeKudos() {
        kudosUsersJob?.cancel()
        kudosRunId = null
        kudosUsers = null
        kudosUsersError = null
    }

    fun reset() {
        refreshJob?.cancel()
        moreJob?.cancel()
        closeKudos()
        items = emptyList()
        hasLoaded = false
        isLoading = false
        isLoadingMore = false
        error = null
        kudosError = null
        nextBefore = null
        pendingKudos.clear()
    }

    private fun update(runId: Int, change: (FeedRun) -> FeedRun) {
        items = items.map { if (it.id == runId) change(it) else it }
    }
}
