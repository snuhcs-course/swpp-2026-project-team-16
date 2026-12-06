package com.example.runtime.ui.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.data.remote.AnonymousBlock
import com.example.runtime.data.remote.BlockedUser
import com.example.runtime.data.repository.SocialRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class BlockedUsersViewModel(
    private val repository: SocialRepository = SocialRepository(),
) : ViewModel() {

    var users by mutableStateOf<List<BlockedUser>?>(null)
        private set
    var error by mutableStateOf<UiText?>(null)
        private set
    var unblocked by mutableStateOf<Set<String>>(emptySet())
        private set
    var working by mutableStateOf<Set<String>>(emptySet())
        private set

    var anonymousBlocks by mutableStateOf<List<AnonymousBlock>?>(null)
        private set
    var anonymousError by mutableStateOf<UiText?>(null)
        private set
    var unblockingAnonymous by mutableStateOf<Set<Int>>(emptySet())
        private set

    private var loadJob: Job? = null
    private var anonymousJob: Job? = null

    val blockedCount: Int
        get() = users.orEmpty().count { it.username !in unblocked }

    fun load() {
        error = null
        unblocked = emptySet()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                users = repository.blockedUsers()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            }
        }
    }

    fun unblock(username: String, onUnblocked: (String) -> Unit = {}) {
        change(username) {
            repository.unblock(username)
            unblocked = unblocked + username
            onUnblocked(username)
        }
    }

    fun block(username: String, onBlocked: (String) -> Unit = {}) {
        change(username) {
            repository.block(username)
            unblocked = unblocked - username
            onBlocked(username)
        }
    }

    private fun change(username: String, action: suspend () -> Unit) {
        if (username in working) return
        working = working + username
        error = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            } finally {
                working = working - username
            }
        }
    }

    fun loadAnonymous() {
        anonymousError = null
        anonymousJob?.cancel()
        anonymousJob = viewModelScope.launch {
            try {
                anonymousBlocks = repository.anonymousBlocks()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                anonymousError = e.toUiText()
            }
        }
    }

    fun unblockAnonymous(blockId: Int, onUnblocked: () -> Unit = {}) {
        if (blockId in unblockingAnonymous) return
        unblockingAnonymous = unblockingAnonymous + blockId
        anonymousError = null
        viewModelScope.launch {
            try {
                anonymousBlocks = repository.unblockAnonymous(blockId)
                onUnblocked()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                anonymousError = e.toUiText()
            } finally {
                unblockingAnonymous = unblockingAnonymous - blockId
            }
        }
    }

    fun reset() {
        loadJob?.cancel()
        anonymousJob?.cancel()
        users = null
        error = null
        unblocked = emptySet()
        working = emptySet()
        anonymousBlocks = null
        anonymousError = null
        unblockingAnonymous = emptySet()
    }
}
