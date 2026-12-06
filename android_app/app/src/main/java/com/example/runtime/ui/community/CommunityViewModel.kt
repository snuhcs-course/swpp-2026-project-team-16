package com.example.runtime.ui.community

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.R
import com.example.runtime.data.remote.CourseLeaderboard
import com.example.runtime.data.remote.RouteReview
import com.example.runtime.data.remote.SharedRoute
import com.example.runtime.data.repository.CommunityRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import com.example.runtime.ui.route.SaveState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class RouteSort(val key: String, @StringRes val label: Int) {
    RECOMMENDED("recommended", R.string.sort_recommended),
    LATEST("latest", R.string.sort_latest),
    POPULAR("popular", R.string.sort_popular),
    RATING("rating", R.string.sort_rating),
    REVIEWS("reviews", R.string.sort_reviews),
}

sealed interface ReviewSubmitState {
    data object Idle : ReviewSubmitState
    data object Submitting : ReviewSubmitState
    data class Failed(val message: UiText) : ReviewSubmitState
}

sealed interface LeaderboardState {
    data object Loading : LeaderboardState
    data class Loaded(val leaderboard: CourseLeaderboard) : LeaderboardState
    data object Failed : LeaderboardState
}

class CommunityViewModel(
    private val repository: CommunityRepository = CommunityRepository(),
) : ViewModel() {

    var routes by mutableStateOf<List<SharedRoute>>(emptyList())
        private set

    var sort by mutableStateOf(RouteSort.RECOMMENDED)
        private set

    private var location: Pair<Double, Double>? = null

    fun updateLocation(latitude: Double, longitude: Double) {
        val changed = location == null
        location = latitude to longitude
        if (changed && sort == RouteSort.RECOMMENDED) {
            refreshJob?.cancel()
            isLoading = false
            refresh()
        }
    }

    var followingOnly by mutableStateOf(false)
        private set

    var selectedTab by mutableIntStateOf(0)

    var isLoading by mutableStateOf(false)
        private set

    var error by mutableStateOf<UiText?>(null)
        private set

    var detail by mutableStateOf<SharedRoute?>(null)
        private set

    var detailError by mutableStateOf<UiText?>(null)
        private set

    var saveState by mutableStateOf<SaveState>(SaveState.Idle)
        private set

    var isDeleting by mutableStateOf(false)
        private set

    var reviews by mutableStateOf<List<RouteReview>>(emptyList())
        private set

    var reviewSubmitState by mutableStateOf<ReviewSubmitState>(ReviewSubmitState.Idle)
        private set

    var leaderboardState by mutableStateOf<LeaderboardState>(LeaderboardState.Loading)
        private set

    private var detailJob: Job? = null
    private var leaderboardJob: Job? = null
    private var refreshJob: Job? = null

    fun changeSort(sort: RouteSort) {
        if (sort == this.sort) return
        this.sort = sort
        refreshJob?.cancel()
        isLoading = false
        refresh()
    }

    var query by mutableStateOf("")
        private set

    fun search(query: String) {
        val trimmed = query.trim()
        if (trimmed == this.query) return
        this.query = trimmed
        refreshJob?.cancel()
        isLoading = false
        refresh()
    }

    fun toggleFollowingOnly() {
        followingOnly = !followingOnly
        refreshJob?.cancel()
        isLoading = false
        refresh()
    }

    fun refresh() {
        if (isLoading) return
        isLoading = true
        error = null
        val sort = sort
        val filter = if (followingOnly) FOLLOWING_FILTER else null
        val origin = location.takeIf { sort == RouteSort.RECOMMENDED }
        val query = query
        refreshJob = viewModelScope.launch {
            try {
                routes = repository.sharedRoutes(sort.key, filter, origin?.first, origin?.second, query.ifBlank { null })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            } finally {
                if (
                    this@CommunityViewModel.sort == sort &&
                    this@CommunityViewModel.followingOnly == (filter != null) &&
                    this@CommunityViewModel.query == query
                ) isLoading = false
            }
        }
    }

    fun loadDetail(sharedRouteId: Int) {
        detailJob?.cancel()
        detail = routes.firstOrNull { it.id == sharedRouteId }
        reviews = emptyList()
        detailError = null
        saveState = SaveState.Idle
        reviewSubmitState = ReviewSubmitState.Idle
        detailJob = viewModelScope.launch { fetchDetail(sharedRouteId) }
        loadLeaderboard(sharedRouteId)
    }

    fun loadLeaderboard(sharedRouteId: Int) {
        leaderboardJob?.cancel()
        leaderboardState = LeaderboardState.Loading
        leaderboardJob = viewModelScope.launch {
            leaderboardState = try {
                LeaderboardState.Loaded(repository.leaderboard(sharedRouteId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LeaderboardState.Failed
            }
        }
    }

    private suspend fun fetchDetail(sharedRouteId: Int) {
        try {
            val (route, routeReviews) = coroutineScope {
                val route = async { repository.sharedRoute(sharedRouteId) }
                val routeReviews = async { repository.reviews(sharedRouteId) }
                route.await() to routeReviews.await()
            }
            detail = route
            reviews = routeReviews
            routes = routes.map { if (it.id == route.id) route.copy(route = emptyList()) else it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            detailError = e.toUiText()
        }
    }

    fun submitReview(rating: Int, comment: String, onDone: () -> Unit) {
        val route = detail ?: return
        if (rating !in 1..5 || reviewSubmitState == ReviewSubmitState.Submitting) return
        reviewSubmitState = ReviewSubmitState.Submitting
        viewModelScope.launch {
            try {
                val myReviewId = route.myReviewId
                if (myReviewId == null) {
                    repository.createReview(route.id, rating, comment.trim())
                } else {
                    repository.updateReview(myReviewId, rating, comment.trim())
                }
                reviewSubmitState = ReviewSubmitState.Idle
                onDone()
                fetchDetail(route.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reviewSubmitState = ReviewSubmitState.Failed(e.toUiText())
            }
        }
    }

    fun deleteReview(reviewId: Int, onDeleted: () -> Unit) {
        val route = detail ?: return
        viewModelScope.launch {
            try {
                repository.deleteReview(reviewId)
                onDeleted()
                fetchDetail(route.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detailError = e.toUiText()
            }
        }
    }

    fun save() {
        val route = detail ?: return
        if (saveState == SaveState.Saving || saveState == SaveState.Saved) return
        saveState = SaveState.Saving
        viewModelScope.launch {
            saveState = try {
                repository.saveRoute(route.routeId)
                SaveState.Saved
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SaveState.Failed(e.toUiText())
            }
        }
    }

    fun delete(sharedRouteId: Int, onDeleted: () -> Unit) {
        if (isDeleting) return
        isDeleting = true
        detailError = null
        viewModelScope.launch {
            try {
                repository.deleteSharedRoute(sharedRouteId)
                routes = routes.filterNot { it.id == sharedRouteId }
                detail = null
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detailError = e.toUiText()
            } finally {
                isDeleting = false
            }
        }
    }

    fun reset() {
        detailJob?.cancel()
        leaderboardJob?.cancel()
        leaderboardState = LeaderboardState.Loading
        refreshJob?.cancel()
        isLoading = false
        followingOnly = false
        query = ""
        routes = emptyList()
        error = null
        detail = null
        reviews = emptyList()
        detailError = null
        saveState = SaveState.Idle
        reviewSubmitState = ReviewSubmitState.Idle
    }
}

const val FOLLOWING_FILTER = "following"
