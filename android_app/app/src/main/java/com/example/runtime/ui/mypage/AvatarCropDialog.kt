package com.example.runtime.ui.mypage

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.runtime.R
import com.example.runtime.ui.common.accentButtonColors
import com.example.runtime.ui.theme.Spacing
import kotlin.math.roundToInt

private const val CIRCLE_FRACTION = 0.86f

@Composable
fun AvatarCropDialog(
    bitmap: Bitmap,
    isSaving: Boolean,
    onCancel: () -> Unit,
    onConfirm: (CropSquare) -> Unit,
) {
    Dialog(
        onDismissRequest = { if (!isSaving) onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(enabled = !isSaving, onBack = onCancel)
        val image = remember(bitmap) { bitmap.asImageBitmap() }
        var zoom by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var frame by remember { mutableStateOf<AvatarCropFrame?>(null) }

        Column(
            modifier = Modifier.fillMaxSize().background(Color.Black).systemBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.s, vertical = Spacing.xs),
            ) {
                TextButton(onClick = onCancel, enabled = !isSaving) {
                    Text(stringResource(R.string.action_cancel), color = Color.White)
                }
                Text(
                    stringResource(R.string.avatar_crop_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(width = 72.dp, height = 1.dp))
            }
            Spacer(Modifier.weight(1f))
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()) {
                val viewport = with(LocalDensity.current) { maxWidth.toPx() }
                val circle = viewport * CIRCLE_FRACTION
                val current = remember(viewport, bitmap) {
                    AvatarCropFrame(viewport, circle, bitmap.width, bitmap.height).also { frame = it }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(current) {
                            detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                val (newZoom, newOffset) = current.zoomAround(offset, zoom, zoom * gestureZoom, centroid, pan)
                                zoom = newZoom
                                offset = newOffset
                            }
                        }
                ) {
                    val scale = current.displayScale(zoom)
                    val topLeft = current.imageTopLeft(offset, zoom)
                    drawImage(
                        image,
                        dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                        dstSize = IntSize((bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt()),
                    )
                }
                Canvas(modifier = Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
                    drawRect(Color.Black.copy(alpha = 0.6f))
                    drawCircle(Color.Transparent, radius = circle / 2f, blendMode = BlendMode.Clear)
                    drawCircle(Color.White.copy(alpha = 0.9f), radius = circle / 2f, style = Stroke(width = 2.dp.toPx()))
                }
            }
            Spacer(Modifier.height(Spacing.l))
            Text(
                stringResource(R.string.avatar_crop_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = Spacing.l),
            )
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { frame?.let { onConfirm(it.cropSquare(offset, zoom)) } },
                enabled = !isSaving,
                colors = accentButtonColors(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(Spacing.m).height(52.dp),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.avatar_crop_done), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
