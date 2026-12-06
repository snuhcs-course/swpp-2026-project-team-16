package com.example.runtime.ui.community

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.min

internal fun normalizePath(
    coordinates: List<List<Double>>,
    width: Float,
    height: Float,
    padding: Float,
): List<Pair<Float, Float>> {
    val points = coordinates.filter { it.size >= 2 }
    if (points.isEmpty() || width <= 2 * padding || height <= 2 * padding) return emptyList()
    val meanLatitude = points.sumOf { it[1] } / points.size
    val xScale = cos(Math.toRadians(meanLatitude))
    val xs = points.map { it[0] * xScale }
    val ys = points.map { it[1] }
    val minX = xs.min()
    val minY = ys.min()
    val spanX = xs.max() - minX
    val spanY = ys.max() - minY
    val innerWidth = width - 2 * padding
    val innerHeight = height - 2 * padding
    val scale = when {
        spanX <= 0.0 && spanY <= 0.0 -> 0.0
        spanX <= 0.0 -> innerHeight / spanY
        spanY <= 0.0 -> innerWidth / spanX
        else -> min(innerWidth / spanX, innerHeight / spanY)
    }
    val offsetX = padding + (innerWidth - spanX * scale) / 2
    val offsetY = padding + (innerHeight - spanY * scale) / 2
    return xs.indices.map { index ->
        val x = offsetX + (xs[index] - minX) * scale
        val y = offsetY + (spanY - (ys[index] - minY)) * scale
        x.toFloat() to y.toFloat()
    }
}

@Composable
fun RunPathPreview(path: List<List<Double>>, contentDescription: String, modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.primary
    val startColor = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier.semantics { this.contentDescription = contentDescription }) {
        val padding = 8.dp.toPx()
        val points = normalizePath(path, size.width, size.height, padding)
        if (points.isEmpty()) return@Canvas
        val stroke = 3.dp.toPx()
        if (points.size > 1) {
            val line = Path().apply {
                moveTo(points[0].first, points[0].second)
                points.drop(1).forEach { lineTo(it.first, it.second) }
            }
            drawPath(line, lineColor, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawCircle(startColor, radius = stroke * 1.3f, center = Offset(points[0].first, points[0].second))
        drawCircle(lineColor, radius = stroke * 1.3f, center = Offset(points.last().first, points.last().second))
    }
}
