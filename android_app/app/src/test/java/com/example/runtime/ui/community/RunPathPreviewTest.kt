package com.example.runtime.ui.community

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunPathPreviewTest {

    @Test
    fun emptyOrTooSmallInputsDrawNothing() {
        assertTrue(normalizePath(emptyList(), 100f, 100f, 10f).isEmpty())
        assertTrue(normalizePath(listOf(listOf(1.0)), 100f, 100f, 10f).isEmpty())
        assertTrue(normalizePath(listOf(listOf(127.0, 37.0), listOf(127.1, 37.1)), 20f, 100f, 10f).isEmpty())
    }

    @Test
    fun singlePointIsCentered() {
        val points = normalizePath(listOf(listOf(127.0, 37.5)), 200f, 100f, 10f)

        assertEquals(listOf(100f to 50f), points)
    }

    @Test
    fun pathFitsInsideThePaddedBoxAndNorthIsUp() {
        val path = listOf(listOf(0.0, 0.0), listOf(0.0, 1.0), listOf(1.0, 1.0), listOf(1.0, 0.0))

        val points = normalizePath(path, 220f, 120f, 10f)

        points.forEach { (x, y) ->
            assertTrue(x in 10f..210f)
            assertTrue(y in 10f..110f)
        }
        assertEquals(110f, points[0].second, 0.01f)
        assertEquals(10f, points[1].second, 0.01f)
        assertEquals(60f, points[0].first, 0.01f)
        assertEquals(160f, points[2].first, 0.01f)
    }

    @Test
    fun straightNorthSouthLineUsesTheFullHeight() {
        val path = listOf(listOf(127.0, 37.0), listOf(127.0, 37.01))

        val points = normalizePath(path, 100f, 100f, 10f)

        assertEquals(50f, points[0].first, 0.01f)
        assertEquals(90f, points[0].second, 0.01f)
        assertEquals(10f, points[1].second, 0.01f)
    }

    @Test
    fun longitudeIsShrunkByLatitude() {
        val path = listOf(listOf(0.0, 60.0), listOf(1.0, 60.0), listOf(1.0, 61.0))

        val points = normalizePath(path, 1000f, 1000f, 0f)

        val width = points[1].first - points[0].first
        val height = points[1].second - points[2].second
        assertTrue(width < height * 0.6f)
    }
}
