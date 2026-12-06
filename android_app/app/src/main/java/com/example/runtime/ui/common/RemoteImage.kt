package com.example.runtime.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import com.example.runtime.data.remote.ApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val PHOTO_MAX_SIDE = 1600
private const val PHOTO_JPEG_QUALITY = 82
private const val CACHE_MEMORY_FRACTION = 8

private object RemoteImageCache {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / CACHE_MEMORY_FRACTION).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

suspend fun Context.compressPhoto(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
            val scale = PHOTO_MAX_SIDE.toFloat() / maxOf(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, PHOTO_JPEG_QUALITY, out)
            out.toByteArray()
        }
    }.getOrNull()
}

fun decodeSampled(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

@Composable
fun RemoteImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxSide: Int = PHOTO_MAX_SIDE,
    contentScale: ContentScale = ContentScale.Crop,
    onImageSize: ((IntSize) -> Unit)? = null,
) {
    val key = "$url@$maxSide"
    val bitmap by produceState(RemoteImageCache.get(key), key) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                ApiClient.api.download(url).use { decodeSampled(it.bytes(), maxSide) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }?.also { RemoteImageCache.put(key, it) }
    }
    val image = bitmap
    LaunchedEffect(image) { image?.let { onImageSize?.invoke(IntSize(it.width, it.height)) } }
    if (image == null) {
        Box(modifier = modifier.placeholder(MaterialTheme.shapes.small))
    } else {
        Image(image.asImageBitmap(), contentDescription = contentDescription, contentScale = contentScale, modifier = modifier)
    }
}

@Composable
fun LocalImage(bytes: ByteArray, contentDescription: String?, modifier: Modifier = Modifier, maxSide: Int = 256) {
    val bitmap by produceState<Bitmap?>(null, bytes) {
        value = withContext(Dispatchers.Default) { decodeSampled(bytes, maxSide) }
    }
    bitmap?.let {
        Image(it.asImageBitmap(), contentDescription = contentDescription, contentScale = ContentScale.Crop, modifier = modifier)
    } ?: Box(modifier = modifier.placeholder(MaterialTheme.shapes.small)) { Box(Modifier.fillMaxSize()) }
}
