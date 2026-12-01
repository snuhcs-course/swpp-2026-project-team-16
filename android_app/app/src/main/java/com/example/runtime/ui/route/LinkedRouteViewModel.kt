package com.example.runtime.ui.route

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.data.remote.RouteLinkData
import com.example.runtime.data.repository.RouteRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface LinkedRouteState {
    val token: String

    data class Loading(override val token: String) : LinkedRouteState
    data class Loaded(override val token: String, val route: RouteLinkData) : LinkedRouteState
    data class Failed(override val token: String, val message: UiText) : LinkedRouteState
}

class LinkedRouteViewModel(
    private val repository: RouteRepository = RouteRepository(),
) : ViewModel() {

    var state by mutableStateOf<LinkedRouteState?>(null)
        private set
    var saveState by mutableStateOf<SaveState>(SaveState.Idle)
        private set

    private var loadJob: Job? = null

    fun open(token: String) {
        loadJob?.cancel()
        saveState = SaveState.Idle
        state = LinkedRouteState.Loading(token)
        loadJob = viewModelScope.launch {
            state = try {
                LinkedRouteState.Loaded(token, repository.routeLink(token))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LinkedRouteState.Failed(token, e.toUiText())
            }
        }
    }

    fun retry() {
        state?.token?.let(::open)
    }

    fun save() {
        val route = (state as? LinkedRouteState.Loaded)?.route ?: return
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

    fun reset() {
        loadJob?.cancel()
        state = null
        saveState = SaveState.Idle
    }
}
