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

    var nicknameStatus by mutableStateOf(NameStatus.Idle)
        private set

    private var checked: String? = null
    private var job: Job? = null

    fun checkNickname(raw: String) {
        val name = raw.trim()
        if (name == checked) return
        checked = name
        job?.cancel()
        if (name.isEmpty()) {
            nicknameStatus = NameStatus.Idle
            return
        }
        nicknameStatus = NameStatus.Checking
        job = viewModelScope.launch {
            delay(CHECK_DELAY_MS)
            nicknameStatus = try {
                if (repository.isNicknameAvailable(name)) NameStatus.Available else NameStatus.Taken
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                checked = null
                NameStatus.Idle
            }
        }
    }

    companion object {
        const val CHECK_DELAY_MS = 400L
    }
}
