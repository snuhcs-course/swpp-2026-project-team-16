package com.example.runtime.ui.mypage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val MAX_AVATAR_ZOOM = 5f
private const val CROP_SOURCE_MAX_SIDE = 2048
private const val AVATAR_OUTPUT_SIDE = 512
private const val AVATAR_JPEG_QUALITY = 85

data class CropSquare(val left: Int, val top: Int, val size: Int)

class AvatarCropFrame(
    private val viewport: Float,
    private val circle: Float,
    private val imageWidth: Int,
    private val imageHeight: Int,
) {
    private val baseScale = circle / min(imageWidth, imageHeight)

    fun displayScale(zoom: Float): Float = baseScale * zoom

    fun clampOffset(offset: Offset, zoom: Float): Offset {
        val scale = displayScale(zoom)
        val maxX = max(0f, (imageWidth * scale - circle) / 2f)
        val maxY = max(0f, (imageHeight * scale - circle) / 2f)
        return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }

    fun zoomAround(offset: Offset, zoom: Float, newZoom: Float, focus: Offset, pan: Offset): Pair<Float, Offset> {
        val clampedZoom = newZoom.coerceIn(1f, MAX_AVATAR_ZOOM)
        val fromCenter = focus - Offset(viewport / 2f, viewport / 2f)
        val moved = (offset - fromCenter) * (clampedZoom / zoom) + fromCenter + pan
        return clampedZoom to clampOffset(moved, clampedZoom)
    }

    fun imageTopLeft(offset: Offset, zoom: Float): Offset {
        val scale = displayScale(zoom)
        return Offset(
            viewport / 2f - imageWidth * scale / 2f + offset.x,
            viewport / 2f - imageHeight * scale / 2f + offset.y,
        )
    }

    fun cropSquare(offset: Offset, zoom: Float): CropSquare {
        val scale = displayScale(zoom)
        val topLeft = imageTopLeft(offset, zoom)
        val circleStart = viewport / 2f - circle / 2f
        val size = min((circle / scale).roundToInt(), min(imageWidth, imageHeight)).coerceAtLeast(1)
        val left = ((circleStart - topLeft.x) / scale).roundToInt().coerceIn(0, imageWidth - size)
        val top = ((circleStart - topLeft.y) / scale).roundToInt().coerceIn(0, imageHeight - size)
        return CropSquare(left, top, size)
    }
}

suspend fun Context.loadPhotoForCrop(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
            val scale = CROP_SOURCE_MAX_SIDE.toFloat() / maxOf(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()
}

suspend fun Bitmap.cropAvatar(square: CropSquare): ByteArray = withContext(Dispatchers.Default) {
    val cropped = Bitmap.createBitmap(this@cropAvatar, square.left, square.top, square.size, square.size)
    val side = min(square.size, AVATAR_OUTPUT_SIDE)
    val scaled = if (side == square.size) cropped else Bitmap.createScaledBitmap(cropped, side, side, true)
    ByteArrayOutputStream().use { out ->
        scaled.compress(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, out)
        out.toByteArray()
    }
}
