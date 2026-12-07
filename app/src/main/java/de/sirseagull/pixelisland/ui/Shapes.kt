package de.sirseagull.pixelisland.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Material-3-Expressive-artige Formen: Keks (Cookie), Sonne, Blume. */
fun scallopShape(lobes: Int, depth: Float) = GenericShape { size, _ ->
    val r = min(size.width, size.height) / 2f
    val cx = size.width / 2f
    val cy = size.height / 2f
    val steps = 144
    for (i in 0..steps) {
        val t = (2 * PI * i / steps).toFloat()
        val rr = r * (1f - depth * (1f - cos(lobes * t)) / 2f)
        val x = cx + rr * cos(t)
        val y = cy + rr * sin(t)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

val Cookie12 = scallopShape(12, 0.10f)
val Sunny8 = scallopShape(8, 0.18f)
val Flower5 = scallopShape(5, 0.28f)

/** Wellige Fortschrittsanzeige wie in Android 16. */
@Composable
fun WavyProgress(
    progress: Float,
    moving: Boolean,
    color: Color,
    track: Color,
    modifier: Modifier = Modifier,
) {
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "phase",
    )
    Canvas(modifier.fillMaxWidth().height(18.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 4.dp.toPx()
        val amp = if (moving) 3.dp.toPx() else 0f
        val wave = 22.dp.toPx()
        val gap = 6.dp.toPx()
        val p = progress.coerceIn(0f, 1f)
        val end = (w * p).coerceAtLeast(stroke)
        val path = Path()
        var x = stroke / 2
        path.moveTo(x, h / 2 + amp * sin(-phase))
        while (x < end) {
            x += 2f
            path.lineTo(min(x, end), h / 2 + amp * sin((2 * PI * x / wave).toFloat() - phase))
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        val restStart = end + gap + 4.dp.toPx()
        if (restStart < w - stroke) {
            drawLine(track, Offset(restStart, h / 2), Offset(w - stroke / 2, h / 2), stroke, StrokeCap.Round)
        }
        // Griff
        drawRoundRect(
            color,
            topLeft = Offset(end + gap / 2, 0f),
            size = Size(4.dp.toPx(), h),
            cornerRadius = CornerRadius(2.dp.toPx()),
        )
    }
}
