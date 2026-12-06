package com.example.runtime.data.search

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class RecentSearchScope(val key: String) {
    ROUTES("routes"),
    GROUPS("groups"),
    BOARD("board"),
}

object RecentSearches {
    const val MAX_ITEMS = 8
    private const val SEPARATOR = "\n"

    fun add(current: List<String>, query: String, max: Int = MAX_ITEMS): List<String> {
        val normalized = normalize(query) ?: return current
        val rest = current.filterNot { it.equals(normalized, ignoreCase = true) }
        return (listOf(normalized) + rest).take(max)
    }

    fun remove(current: List<String>, query: String): List<String> =
        current.filterNot { it.equals(query.trim(), ignoreCase = true) }

    fun normalize(query: String): String? =
        query.replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }

    fun encode(items: List<String>): String = items.joinToString(SEPARATOR)

    fun decode(raw: String?): List<String> =
        raw.orEmpty().split(SEPARATOR).mapNotNull(::normalize).take(MAX_ITEMS)
}

private val Context.recentSearchDataStore by preferencesDataStore(name = "recent_searches")

class RecentSearchStorage(private val context: Context) {

    private fun keyOf(scope: RecentSearchScope) = stringPreferencesKey("recent_${scope.key}")

    fun recent(scope: RecentSearchScope): Flow<List<String>> =
        context.recentSearchDataStore.data.map { RecentSearches.decode(it[keyOf(scope)]) }

    suspend fun record(scope: RecentSearchScope, query: String) = update(scope) { RecentSearches.add(it, query) }

    suspend fun remove(scope: RecentSearchScope, query: String) = update(scope) { RecentSearches.remove(it, query) }

    suspend fun clear(scope: RecentSearchScope) {
        context.recentSearchDataStore.edit { it.remove(keyOf(scope)) }
    }

    suspend fun clearAll() {
        context.recentSearchDataStore.edit { it.clear() }
    }

    private suspend fun update(scope: RecentSearchScope, transform: (List<String>) -> List<String>) {
        val key = keyOf(scope)
        context.recentSearchDataStore.edit { prefs ->
            val next = transform(RecentSearches.decode(prefs[key]))
            if (next.isEmpty()) prefs.remove(key) else prefs[key] = RecentSearches.encode(next)
        }
    }
}
