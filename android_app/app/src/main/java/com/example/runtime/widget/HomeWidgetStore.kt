package com.example.runtime.widget

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.homeWidgetDataStore by preferencesDataStore(name = "home_widget")

class HomeWidgetStore(private val context: Context) {

    private val stateKey = stringPreferencesKey("state")
    private val refreshKey = intPreferencesKey("refresh")

    val state: Flow<HomeWidgetState?> =
        context.homeWidgetDataStore.data.map(::decode).distinctUntilChanged()

    val refreshRequests: Flow<Int> =
        context.homeWidgetDataStore.data.map { it[refreshKey] ?: 0 }.distinctUntilChanged()

    suspend fun load(): HomeWidgetState? = decode(context.homeWidgetDataStore.data.first())

    suspend fun save(state: HomeWidgetState) {
        context.homeWidgetDataStore.edit { it[stateKey] = HomeWidgetCodec.encode(state) }
    }

    suspend fun requestRefresh() {
        context.homeWidgetDataStore.edit { it[refreshKey] = (it[refreshKey] ?: 0) + 1 }
    }

    private fun decode(preferences: Preferences): HomeWidgetState? =
        preferences[stateKey]?.let(HomeWidgetCodec::decode)
}

object HomeWidgetCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(state: HomeWidgetState): String = json.encodeToString(HomeWidgetState.serializer(), state)

    fun decode(value: String): HomeWidgetState? =
        runCatching { json.decodeFromString(HomeWidgetState.serializer(), value) }.getOrNull()
}
