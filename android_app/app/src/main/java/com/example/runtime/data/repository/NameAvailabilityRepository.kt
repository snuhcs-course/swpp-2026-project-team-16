package com.example.runtime.data.repository

import com.example.runtime.data.remote.ApiClient
import com.example.runtime.data.remote.ApiService

class NameAvailabilityRepository(private val api: ApiService = ApiClient.api) {

    suspend fun isNicknameAvailable(nickname: String): Boolean =
        api.nameAvailability(nickname).requireData().available
}
