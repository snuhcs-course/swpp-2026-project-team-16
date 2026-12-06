package com.example.runtime.ui.club

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.R
import com.example.runtime.data.remote.MeetupReview
import com.example.runtime.data.remote.RunningClub
import com.example.runtime.data.repository.ClubRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import com.example.runtime.ui.group.GroupActionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class ClubFilter(val key: String, @StringRes val label: Int) {
    ALL("all", R.string.club_filter_all),
    MINE("mine", R.string.club_filter_mine),
}

const val MAX_CLUB_NAME_LENGTH = 40
const val MAX_CLUB_DESCRIPTION_LENGTH = 300
const val MAX_CLUB_AREA_LENGTH = 30

class ClubsViewModel(
    private val repository: ClubRepository = ClubRepository(),
) : ViewModel() {

    var showingClubs by mutableStateOf(false)

    var clubs by mutableStateOf<List<RunningClub>>(emptyList())
        private set

    var filter by mutableStateOf(ClubFilter.ALL)
        private set

    var query by mutableStateOf("")
        private set

    var isLoading by mutableStateOf(false)
        private set

    var error by mutableStateOf<UiText?>(null)
        private set

    var detail by mutableStateOf<RunningClub?>(null)
        private set

    var detailError by mutableStateOf<UiText?>(null)
        private set

    var reviews by mutableStateOf<List<MeetupReview>?>(null)
        private set

    var actionState by mutableStateOf<GroupActionState>(GroupActionState.Idle)
        private set

    var createState by mutableStateOf<GroupActionState>(GroupActionState.Idle)
        private set

    private var refreshJob: Job? = null
    private var detailJob: Job? = null

    fun changeFilter(filter: ClubFilter) {
        if (filter == this.filter) return
        this.filter = filter
        reload()
    }

    fun search(query: String) {
        val trimmed = query.trim()
        if (trimmed == this.query) return
        this.query = trimmed
        reload()
    }

    private fun reload() {
        refreshJob?.cancel()
        isLoading = false
        refresh()
    }

    fun refresh() {
        if (isLoading) return
        isLoading = true
        error = null
        val filter = filter
        val query = query.ifBlank { null }
        refreshJob = viewModelScope.launch {
            try {
                clubs = repository.clubs(filter.key, query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            } finally {
                isLoading = false
            }
        }
    }

    fun loadDetail(clubId: Int) {
        detailJob?.cancel()
        if (detail?.id != clubId) {
            detail = clubs.firstOrNull { it.id == clubId }
            reviews = null
        }
        detailError = null
        actionState = GroupActionState.Idle
        detailJob = viewModelScope.launch {
            try {
                showDetail(repository.club(clubId))
                reviews = repository.reviews(clubId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detailError = e.toUiText()
            }
        }
    }

    private fun showDetail(club: RunningClub) {
        detail = club
        val summary = club.copy(members = emptyList(), upcomingMeetups = emptyList(), pastMeetups = emptyList())
        clubs = when {
            filter == ClubFilter.MINE && !club.isMember -> clubs.filterNot { it.id == club.id }
            else -> clubs.map { if (it.id == club.id) summary else it }
        }
    }

    fun join(onJoined: () -> Unit = {}) = act({ repository.join(it) }, onJoined)

    fun leave(onLeft: () -> Unit = {}) = act({ repository.leave(it) }, onLeft)

    private fun act(call: suspend (Int) -> RunningClub, onDone: () -> Unit) {
        val clubId = detail?.id ?: return
        if (actionState == GroupActionState.Working) return
        actionState = GroupActionState.Working
        viewModelScope.launch {
            actionState = try {
                showDetail(call(clubId))
                onDone()
                GroupActionState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                GroupActionState.Failed(e.toUiText())
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val clubId = detail?.id ?: return
        if (actionState == GroupActionState.Working) return
        actionState = GroupActionState.Working
        viewModelScope.launch {
            actionState = try {
                repository.delete(clubId)
                clubs = clubs.filterNot { it.id == clubId }
                detail = null
                reviews = null
                onDeleted()
                GroupActionState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                GroupActionState.Failed(e.toUiText())
            }
        }
    }

    fun resetCreate() {
        createState = GroupActionState.Idle
    }

    fun create(name: String, description: String, area: String, onCreated: (Int) -> Unit) {
        if (createState == GroupActionState.Working) return
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            createState = GroupActionState.Failed(UiText.Resource(R.string.error_club_name_required))
            return
        }
        createState = GroupActionState.Working
        viewModelScope.launch {
            createState = try {
                val club = repository.create(
                    trimmedName.take(MAX_CLUB_NAME_LENGTH),
                    description.trim().take(MAX_CLUB_DESCRIPTION_LENGTH),
                    area.trim().take(MAX_CLUB_AREA_LENGTH),
                )
                detail = club
                reviews = emptyList()
                clubs = emptyList()
                onCreated(club.id)
                GroupActionState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                GroupActionState.Failed(e.toUiText())
            }
        }
    }

    fun reset() {
        refreshJob?.cancel()
        detailJob?.cancel()
        isLoading = false
        clubs = emptyList()
        detail = null
        reviews = null
        filter = ClubFilter.ALL
        query = ""
        showingClubs = false
    }
}
