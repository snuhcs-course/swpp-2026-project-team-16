package com.example.runtime.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.data.repository.NameAvailabilityRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class NameStatus { Idle, Checking, Available, Taken }

class SignUpViewModel(
    private val repository: NameAvailabilityRepository = NameAvailabilityRepository(),
) : ViewModel() {

    var usernameStatus by mutableStateOf(NameStatus.Idle)
        private set

    private var rawNicknameStatus by mutableStateOf(NameStatus.Idle)

    private val usernameCheck = NameCheck(repository::isUsernameAvailable) { usernameStatus = it }
    private val nicknameCheck = NameCheck(repository::isNicknameAvailable) { rawNicknameStatus = it }

    fun checkUsername(username: String) = usernameCheck.update(username)

    fun checkNickname(nickname: String) = nicknameCheck.update(nickname)

    fun nicknameStatus(username: String, nickname: String): NameStatus {
        val name = nickname.trim()
        return if (name.isNotEmpty() && name.equals(username.trim(), ignoreCase = true)) usernameStatus else rawNicknameStatus
    }

    private inner class NameCheck(
        private val lookup: suspend (String) -> Boolean,
        private val publish: (NameStatus) -> Unit,
    ) {
        private var checked: String? = null
        private var job: Job? = null

        fun update(raw: String) {
            val name = raw.trim()
            if (name == checked) return
            checked = name
            job?.cancel()
            if (name.isEmpty()) {
                publish(NameStatus.Idle)
                return
            }
            publish(NameStatus.Checking)
            job = viewModelScope.launch {
                delay(CHECK_DELAY_MS)
                val status = try {
                    if (lookup(name)) NameStatus.Available else NameStatus.Taken
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    checked = null
                    NameStatus.Idle
                }
                publish(status)
            }
        }
    }

    companion object {
        const val CHECK_DELAY_MS = 400L
    }
}
