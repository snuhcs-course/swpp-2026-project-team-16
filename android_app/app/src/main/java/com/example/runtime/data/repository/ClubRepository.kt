package com.example.runtime.data.repository

import com.example.runtime.data.remote.ApiClient
import com.example.runtime.data.remote.ApiService
import com.example.runtime.data.remote.CreateClubRequest
import com.example.runtime.data.remote.MeetupReview
import com.example.runtime.data.remote.RunningClub

class ClubRepository(private val api: ApiService = ApiClient.api) {

    suspend fun clubs(filter: String, query: String? = null): List<RunningClub> = api.clubs(filter, query).data.orEmpty()

    suspend fun club(clubId: Int): RunningClub = api.club(clubId).requireData()

    suspend fun create(name: String, description: String, area: String): RunningClub =
        api.createClub(CreateClubRequest(name, description, area)).requireData()

    suspend fun delete(clubId: Int) {
        api.deleteClub(clubId)
    }

    suspend fun join(clubId: Int): RunningClub = api.joinClub(clubId).requireData()

    suspend fun leave(clubId: Int): RunningClub = api.leaveClub(clubId).requireData()

    suspend fun reviews(clubId: Int): List<MeetupReview> = api.clubReviews(clubId).data.orEmpty()
}
