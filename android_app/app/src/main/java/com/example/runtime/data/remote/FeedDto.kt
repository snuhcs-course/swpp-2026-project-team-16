package com.example.runtime.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class FeedUser(
    val username: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class FeedRun(
    val id: Int,
    val user: FeedUser,
    @SerialName("finished_at") val finishedAt: String,
    @SerialName("distance_m") val distanceMeters: Int,
    @SerialName("duration_s") val durationSeconds: Long,
    @SerialName("average_pace_s_per_km") val averagePaceSeconds: Int? = null,
    @SerialName("start_name") val startName: String = "",
    @SerialName("end_name") val endName: String = "",
    @SerialName("shared_title") val sharedTitle: String = "",
    val path: List<List<Double>> = emptyList(),
    @SerialName("kudos_count") val kudosCount: Int = 0,
    @SerialName("has_kudos") val hasKudos: Boolean = false,
)

@Serializable
data class FeedPage(
    val items: List<FeedRun>,
    @SerialName("next_before") val nextBefore: Int? = null,
)

@Serializable
data class KudosState(
    val id: Int,
    @SerialName("kudos_count") val kudosCount: Int,
    @SerialName("has_kudos") val hasKudos: Boolean,
)

@Serializable
data class PrivacySettings(
    @SerialName("share_runs") val shareRuns: Boolean,
)
