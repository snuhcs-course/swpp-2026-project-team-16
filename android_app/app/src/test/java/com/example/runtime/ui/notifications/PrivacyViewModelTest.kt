package com.example.runtime.ui.notifications

import com.example.runtime.R
import com.example.runtime.data.remote.ApiResponse
import com.example.runtime.data.remote.PrivacySettings
import com.example.runtime.data.repository.FeedRepository
import com.example.runtime.testing.FakeApiService
import com.example.runtime.testing.MainDispatcherRule
import com.example.runtime.ui.common.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class PrivacyViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = PrivacyApi()
    private val viewModel by lazy { PrivacyViewModel(FeedRepository(api)) }

    @Test
    fun load_readsTheSetting() {
        viewModel.load()

        assertEquals(true, viewModel.shareRuns)
        assertNull(viewModel.error)
    }

    @Test
    fun load_failureShowsTheError() {
        api.fail = true

        viewModel.load()

        assertNull(viewModel.shareRuns)
        assertEquals(UiText.Resource(R.string.error_network), viewModel.error)
    }

    @Test
    fun setShareRuns_savesTheNewValue() {
        viewModel.load()

        viewModel.setShareRuns(false)

        assertEquals(listOf(false), api.updates)
        assertEquals(false, viewModel.shareRuns)
    }

    @Test
    fun setShareRuns_failureRestoresThePreviousValue() {
        viewModel.load()
        api.fail = true

        viewModel.setShareRuns(false)

        assertEquals(true, viewModel.shareRuns)
        assertEquals(UiText.Resource(R.string.error_network), viewModel.error)
    }

    @Test
    fun setShareRuns_isIgnoredBeforeTheSettingLoads() {
        viewModel.setShareRuns(false)

        assertEquals(emptyList<Boolean>(), api.updates)
        assertNull(viewModel.shareRuns)
    }

    @Test
    fun reset_forgetsTheSetting() {
        viewModel.load()

        viewModel.reset()

        assertNull(viewModel.shareRuns)
    }

    private class PrivacyApi : FakeApiService() {
        var fail = false
        var shareRuns = true
        val updates = mutableListOf<Boolean>()

        override suspend fun privacySettings(): ApiResponse<PrivacySettings> {
            if (fail) throw IOException("offline")
            return ApiResponse("success", data = PrivacySettings(shareRuns))
        }

        override suspend fun updatePrivacySettings(body: PrivacySettings): ApiResponse<PrivacySettings> {
            if (fail) throw IOException("offline")
            updates.add(body.shareRuns)
            shareRuns = body.shareRuns
            return ApiResponse("success", data = PrivacySettings(shareRuns))
        }
    }
}
