package com.example.runtime.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CourseLeaderboard(
    @SerialName("route_distance") val routeDistance: Int = 0,
    @SerialName("completion_distance_m") val completionDistance: Int = 0,
    @SerialName("runner_count") val runnerCount: Int = 0,
    val entries: List<LeaderboardEntry> = emptyList(),
    val me: LeaderboardEntry? = null,
)

@Serializable
data class LeaderboardEntry(
    val rank: Int,
    @SerialName("run_id") val runId: Int = 0,
    val username: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("duration_s") val durationSeconds: Int,
    @SerialName("distance_m") val distanceMeters: Int = 0,
    @SerialName("pace_s_per_km") val paceSecondsPerKm: Int = 0,
    @SerialName("finished_at") val finishedAt: String = "",
    @SerialName("is_me") val isMe: Boolean = false,
)

@Serializable
data class CourseRecord(
    @SerialName("duration_s") val durationSeconds: Int,
    @SerialName("best_duration_s") val bestDurationSeconds: Int,
    @SerialName("previous_best_s") val previousBestSeconds: Int? = null,
    @SerialName("is_first") val isFirst: Boolean = false,
    @SerialName("is_personal_best") val isPersonalBest: Boolean = false,
    @SerialName("improvement_s") val improvementSeconds: Int? = null,
    val rank: Int,
)
