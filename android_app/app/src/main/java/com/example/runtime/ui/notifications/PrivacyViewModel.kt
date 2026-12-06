package com.example.runtime.ui.notifications

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtime.data.repository.FeedRepository
import com.example.runtime.ui.common.UiText
import com.example.runtime.ui.common.toUiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class PrivacyViewModel(
    private val repository: FeedRepository = FeedRepository(),
) : ViewModel() {

    var shareRuns by mutableStateOf<Boolean?>(null)
        private set
    var error by mutableStateOf<UiText?>(null)
        private set

    fun load() {
        error = null
        viewModelScope.launch {
            try {
                shareRuns = repository.shareRuns()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.toUiText()
            }
        }
    }

    fun setShareRuns(enabled: Boolean) {
        val previous = shareRuns ?: return
        shareRuns = enabled
        error = null
        viewModelScope.launch {
            try {
                shareRuns = repository.setShareRuns(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                shareRuns = previous
                error = e.toUiText()
            }
        }
    }

    fun reset() {
        shareRuns = null
        error = null
    }
}
