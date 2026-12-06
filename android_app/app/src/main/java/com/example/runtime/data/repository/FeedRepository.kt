package com.example.runtime.data.repository

import com.example.runtime.data.remote.ApiClient
import com.example.runtime.data.remote.ApiService
import com.example.runtime.data.remote.FeedPage
import com.example.runtime.data.remote.FollowUser
import com.example.runtime.data.remote.KudosState
import com.example.runtime.data.remote.PrivacySettings

class FeedRepository(private val api: ApiService = ApiClient.api) {

    suspend fun feed(before: Int? = null): FeedPage = api.friendsFeed(before).requireData()

    suspend fun setKudos(runId: Int, give: Boolean): KudosState =
        (if (give) api.giveKudos(runId) else api.removeKudos(runId)).requireData()

    suspend fun kudosUsers(runId: Int): List<FollowUser> = api.kudosUsers(runId).data.orEmpty()

    suspend fun shareRuns(): Boolean = api.privacySettings().requireData().shareRuns

    suspend fun setShareRuns(enabled: Boolean): Boolean =
        api.updatePrivacySettings(PrivacySettings(enabled)).requireData().shareRuns
}
