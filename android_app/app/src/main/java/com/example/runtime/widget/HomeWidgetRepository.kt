package com.example.runtime.widget

import com.example.runtime.BuildConfig
import com.example.runtime.data.remote.ApiClient
import com.example.runtime.data.remote.ApiService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import retrofit2.HttpException
import java.time.Instant
import java.time.ZoneId

class HomeWidgetRepository(
    private val apiFor: (String) -> ApiService = { token ->
        ApiClient.create(BuildConfig.BASE_URL, tokenProvider = { token }, onUnauthorized = {})
    },
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Instant = Instant::now,
) {

    suspend fun load(token: String?, previous: HomeWidgetState?): HomeWidgetState? {
        if (token.isNullOrBlank()) return HomeWidgetState.LoggedOut
        val api = apiFor(token)
        val zoneId = zone()
        val week = WidgetWeek.of(now(), zoneId)
        return try {
            coroutineScope {
                val summary = async { optional { api.challenges(zoneId.id).requireData() } }
                val runs = api.runs().requireData()
                HomeWidgetMapper.map(runs, summary.await(), previous, week, zoneId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == HTTP_UNAUTHORIZED) HomeWidgetState.LoggedOut else null
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun <T> optional(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
    }
}
