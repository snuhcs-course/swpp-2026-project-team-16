package com.example.runtime.ui.mypage

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class AvatarCropFrameTest {

    private val frame = AvatarCropFrame(viewport = 1000f, circle = 800f, imageWidth = 2000, imageHeight = 1000)

    @Test
    fun startsWithTheCenteredSquareCoveringTheCircle() {
        assertEquals(CropSquare(left = 500, top = 0, size = 1000), frame.cropSquare(Offset.Zero, zoom = 1f))
    }

    @Test
    fun draggingMovesTheCropButNeverPastTheEdges() {
        val right = frame.clampOffset(Offset(-10_000f, 0f), zoom = 1f)

        assertEquals(Offset(-400f, 0f), right)
        assertEquals(CropSquare(left = 1000, top = 0, size = 1000), frame.cropSquare(right, zoom = 1f))
        assertEquals(0f, frame.clampOffset(Offset(0f, 300f), zoom = 1f).y)
    }

    @Test
    fun zoomingInCropsASmallerSquare() {
        val (zoom, offset) = frame.zoomAround(Offset.Zero, zoom = 1f, newZoom = 2f, focus = Offset(500f, 500f), pan = Offset.Zero)

        assertEquals(2f, zoom)
        assertEquals(CropSquare(left = 750, top = 250, size = 500), frame.cropSquare(offset, zoom))
    }

    @Test
    fun zoomStaysBetweenOneAndTheMaximum() {
        assertEquals(1f, frame.zoomAround(Offset.Zero, 1f, 0.2f, Offset(500f, 500f), Offset.Zero).first)
        assertEquals(MAX_AVATAR_ZOOM, frame.zoomAround(Offset.Zero, 1f, 50f, Offset(500f, 500f), Offset.Zero).first)
    }

    @Test
    fun zoomKeepsThePointUnderTheFingers() {
        val focus = Offset(700f, 500f)
        val (zoom, offset) = frame.zoomAround(Offset.Zero, 1f, 2f, focus, Offset.Zero)
        val before = (focus - frame.imageTopLeft(Offset.Zero, 1f)) / frame.displayScale(1f)
        val after = (focus - frame.imageTopLeft(offset, zoom)) / frame.displayScale(zoom)

        assertEquals(before.x, after.x, 0.01f)
        assertEquals(before.y, after.y, 0.01f)
    }
}
