package com.example.runtime.data.repository

import com.example.runtime.data.remote.ApiClient
import com.example.runtime.data.remote.ApiService

class NameAvailabilityRepository(private val api: ApiService = ApiClient.api) {

    suspend fun isUsernameAvailable(username: String): Boolean =
        api.nameAvailability(username = username).requireData().available

    suspend fun isNicknameAvailable(nickname: String): Boolean =
        api.nameAvailability(nickname = nickname).requireData().available
}
