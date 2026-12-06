package com.example.runtime.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RunningClub(
    val id: Int,
    val name: String,
    val description: String = "",
    val area: String = "",
    val owner: String,
    @SerialName("member_count") val memberCount: Int = 0,
    @SerialName("upcoming_meetup_count") val upcomingMeetupCount: Int = 0,
    @SerialName("is_member") val isMember: Boolean = false,
    @SerialName("is_owner") val isOwner: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    val members: List<String> = emptyList(),
    @SerialName("upcoming_meetups") val upcomingMeetups: List<RunningGroup> = emptyList(),
    @SerialName("past_meetups") val pastMeetups: List<RunningGroup> = emptyList(),
)

@Serializable
data class CreateClubRequest(
    val name: String,
    val description: String,
    val area: String,
)

@Serializable
data class MeetupReview(
    val id: Int,
    val rating: Int,
    val comment: String = "",
    val author: String,
    @SerialName("created_at") val createdAt: String,
    val edited: Boolean = false,
    @SerialName("is_mine") val isMine: Boolean = false,
    @SerialName("meetup_id") val meetupId: Int? = null,
    @SerialName("meetup_title") val meetupTitle: String? = null,
    @SerialName("meetup_meet_at") val meetupMeetAt: String? = null,
) {
    fun asRouteReview(): RouteReview = RouteReview(id, rating, comment, author, createdAt, edited, isMine)
}
