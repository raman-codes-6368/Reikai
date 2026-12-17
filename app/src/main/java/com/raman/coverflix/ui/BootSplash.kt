package com.raman.coverflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private fun ease(x: Float): Float { val k = 1f - x; return 1f - k * k * k }
private fun seg(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

/**
 * Boot animation, in the same language as the level ring: an accent arc draws itself around the mark as it settles in,
 * a single hairline ripple leaves when the ring closes, and the wordmark rises letter by letter. Flat, no glow.
 * Skipped when animations are turned off; Back is ignored while it plays.
 */
@Composable
fun ReikaiBootSplash(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val logo: ImageBitmap = ImageBitmap.imageResource(com.raman.coverflix.R.drawable.reikai_logo)
    val t = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    val reduced = remember {
        runCatching {
            android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    BackHandler(enabled = true) { }
    LaunchedEffect(Unit) {
        if (reduced) { onFinished(); return@LaunchedEffect }
        t.animateTo(1f, tween(1700, easing = LinearEasing))
        delay(150)
        exit.animateTo(1f, tween(380, easing = FlixMotion.Standard))
        onFinished()
    }
    LaunchedEffect(Unit) {
        snapshotFlow { t.value }.first { it >= 0.55f }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Box(
        Modifier.fillMaxSize().background(cs.background)
            .scrimClickable { }
            .graphicsLayer {
                val e = exit.value
                scaleX = 1f + 0.12f * e; scaleY = 1f + 0.12f * e
                alpha = 1f - e
            },
        Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(188.dp)) {
                val v = t.value
                val draw = FastOutSlowInEasing.transform(seg(v, 0.04f, 0.55f))
                val width = 4.dp.toPx()
                val inset = width / 2 + 8.dp.toPx()
                val box = Size(size.width - inset * 2, size.height - inset * 2)
                val at = Offset(inset, inset)
                drawArc(cs.surfaceContainerHighest.copy(alpha = seg(v, 0f, 0.15f)), 0f, 360f, false, at, box, style = Stroke(width))
                if (draw > 0f) drawArc(cs.primary, -90f, 360f * draw, false, at, box, style = Stroke(width, cap = StrokeCap.Round))

                val ripple = seg(v, 0.55f, 0.9f)
                if (ripple > 0f && ripple < 1f) drawCircle(
                    cs.primary.copy(alpha = 0.5f * (1f - ripple)), box.width / 2 + 44.dp.toPx() * ease(ripple), style = Stroke(1.5.dp.toPx())
                )

                val pop = seg(v, 0.10f, 0.60f)
                // Slight overshoot, then settle.
                val scale = 0.7f + 0.3f * ease(pop) + 0.06f * sin(pop * PI.toFloat())
                val s = (size.width * 0.64f * scale).roundToInt()
                drawImage(
                    logo,
                    dstOffset = IntOffset((center.x - s / 2f).roundToInt(), (center.y - s / 2f).roundToInt()),
                    dstSize = IntSize(s, s),
                    alpha = seg(v, 0.10f, 0.35f),
                    filterQuality = FilterQuality.High
                )
            }
            Row(Modifier.padding(top = 24.dp)) {
                "REIKAI".forEachIndexed { i, letter ->
                    Text(
                        letter.toString(),
                        Modifier.padding(horizontal = 4.dp).graphicsLayer {
                            val p = ease(seg(t.value, 0.45f + i * 0.045f, 0.68f + i * 0.045f))
                            alpha = p; translationY = (1f - p) * 14.dp.toPx()
                        },
                        color = cs.onBackground,
                        style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Black)
                    )
                }
            }
            Text(
                "MOVIES · ANIME · MANGA",
                Modifier.padding(top = 10.dp).graphicsLayer { alpha = seg(t.value, 0.78f, 1f) },
                color = cs.onSurfaceVariant,
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
            )
        }
    }
}
