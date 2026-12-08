package com.raman.coverflix.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Reikai spinner: a thin faint ring with a comet arc that fades out behind its head. The arc keeps rotating while
 * its length breathes in and out, so it never looks like a stock indeterminate ring. Pass [progress] (0..1) while the
 * user is still pulling to refresh: the arc then draws itself and winds up with the finger instead of spinning.
 */
@Composable
fun FlixSpinner(
    modifier: Modifier = Modifier.size(32.dp),
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = color.copy(alpha = 0.14f),
    strokeWidth: Dp = 3.dp,
    progress: Float? = null
) {
    val t = rememberInfiniteTransition(label = "flixSpinner")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin")
    val breathe by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(850, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)), RepeatMode.Reverse), label = "breathe"
    )
    Canvas(modifier) {
        val w = strokeWidth.toPx() * 1.5f // thicker ring
        val d = size.minDimension - w
        val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
        val box = Size(d, d)
        drawArc(trackColor, 0f, 360f, false, tl, box, style = Stroke(w))
        val sweep = if (progress != null) 300f * progress.coerceIn(0f, 1f) else 90f + 210f * breathe
        val rot = if (progress != null) -90f + 200f * progress.coerceIn(0f, 1f) else spin
        // The old arc used a round cap at its transparent tail; the sweep gradient wraps around, so that cap picked up
        // the solid colour from the far end and drew a stray dot behind the comet. Butt cap + gradient that is
        // transparent on both sides of the arc removes it; the head gets its own round end cap.
        rotate(rot, center) {
            val f = (sweep / 360f).coerceIn(0.05f, 0.98f)
            drawArc(
                brush = Brush.sweepGradient(
                    0f to Color.Transparent, f to color, (f + 0.0001f).coerceAtMost(1f) to Color.Transparent, 1f to Color.Transparent,
                    center = center
                ),
                startAngle = 0f, sweepAngle = sweep, useCenter = false, topLeft = tl, size = box,
                style = Stroke(w, cap = StrokeCap.Butt)
            )
            val r = d / 2f
            val a = Math.toRadians(sweep.toDouble())
            if (sweep > 4f) drawCircle(
                color, w / 2f,
                Offset(center.x + (r * Math.cos(a)).toFloat(), center.y + (r * Math.sin(a)).toFloat())
            )
        }
    }
}
