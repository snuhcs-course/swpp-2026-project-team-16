package com.example.runtime.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RecentSearchesTest {

    @Test
    fun addPutsNewestFirst() {
        val result = listOf("a", "b").let { RecentSearches.add(it, "c") }
        assertEquals(listOf("c", "a", "b"), result)
    }

    @Test
    fun addTrimsAndCollapsesWhitespace() {
        assertEquals(listOf("han river"), RecentSearches.add(emptyList(), "  han   river  "))
    }

    @Test
    fun addIgnoresBlankQueries() {
        val current = listOf("a")
        assertSame(current, RecentSearches.add(current, "   "))
        assertSame(current, RecentSearches.add(current, ""))
    }

    @Test
    fun addDeduplicatesCaseInsensitivelyAndMovesToTop() {
        val result = RecentSearches.add(listOf("Seoul", "Busan", "Jeju"), "busan")
        assertEquals(listOf("busan", "Seoul", "Jeju"), result)
    }

    @Test
    fun addCapsAtEightItems() {
        var list = emptyList<String>()
        (1..10).forEach { list = RecentSearches.add(list, "q$it") }
        assertEquals(RecentSearches.MAX_ITEMS, list.size)
        assertEquals(listOf("q10", "q9", "q8", "q7", "q6", "q5", "q4", "q3"), list)
    }

    @Test
    fun readdingExistingItemAtCapKeepsSize() {
        val full = (8 downTo 1).map { "q$it" }
        val result = RecentSearches.add(full, "Q1")
        assertEquals(listOf("Q1", "q8", "q7", "q6", "q5", "q4", "q3", "q2"), result)
    }

    @Test
    fun removeDropsMatchingItemIgnoringCase() {
        assertEquals(listOf("a", "c"), RecentSearches.remove(listOf("a", "B", "c"), "b"))
    }

    @Test
    fun removeMissingItemKeepsList() {
        assertEquals(listOf("a", "b"), RecentSearches.remove(listOf("a", "b"), "z"))
    }

    @Test
    fun removeLastItemLeavesEmptyList() {
        assertEquals(emptyList<String>(), RecentSearches.remove(listOf("a"), "a"))
    }

    @Test
    fun normalizeReturnsNullForBlank() {
        assertNull(RecentSearches.normalize(" \t "))
    }

    @Test
    fun encodeDecodeRoundTrips() {
        val items = listOf("한강 공원", "trail run", "5k")
        assertEquals(items, RecentSearches.decode(RecentSearches.encode(items)))
    }

    @Test
    fun decodeHandlesMissingAndEmptyValues() {
        assertEquals(emptyList<String>(), RecentSearches.decode(null))
        assertEquals(emptyList<String>(), RecentSearches.decode(""))
    }

    @Test
    fun decodeSkipsBlankEntriesAndCapsSize() {
        val raw = (listOf("", " a ") + (1..10).map { "q$it" }).joinToString("\n")
        val decoded = RecentSearches.decode(raw)
        assertEquals(RecentSearches.MAX_ITEMS, decoded.size)
        assertEquals("a", decoded.first())
    }
}
