package com.raman.coverflix.ui

import androidx.compose.ui.composed
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * One look for everything that floats over the video: dark glass, a hairline rim, fully rounded corners. The pills
 * (resume, gesture feedback, skip, unlock) draw from here so they read as one family; the transport stays bare icons.
 */

internal val PlGlassFill = Color(0x8F000000)
internal val PlGlassRim = Color(0x26FFFFFF)

/** Length of the "skip in a moment" sweep on the skip button before it skips by itself. */
internal const val AutoSkipMs = 3_000

/** The playing video, recorded for the glass above it (null on TV, where the picture is a hardware overlay). */
internal val LocalPlayerBackdrop = androidx.compose.runtime.staticCompositionLocalOf<com.raman.coverflix.ui.glass.backdrops.LayerBackdrop?> { null }

/** Liquid glass over the video when it can be sampled; the old dark capsule otherwise. */
internal fun Modifier.plGlass(shape: Shape = RoundedCornerShape(50), fill: Color = PlGlassFill): Modifier = composed {
    val video = LocalPlayerBackdrop.current
    if (video != null && glassNavSupported()) {
        // A lighter tint than the old capsule: the blur and lens do the work of separating it from the picture.
        this.topGlass(video, shape, tint = fill.copy(alpha = fill.alpha * 0.55f)).border(0.75.dp, PlGlassRim, shape)
    } else this.clip(shape).background(fill).border(0.75.dp, PlGlassRim, shape)
}

/** The player's side / bottom panel surface: frosted over the video, or the solid [PlSurface]. */
internal fun Modifier.plPanelSurface(shape: Shape): Modifier = composed {
    val overlay = LocalOverlayGlass.current
    val video = LocalPlayerBackdrop.current
    if (overlay != null) {
        this.menuGlass(overlay.backdrop, shape)
    } else if (video != null && glassNavSupported()) {
        this.panelGlass(video, shape, tint = PlSurface.copy(alpha = 0.62f)).border(0.5.dp, PlGlassRim, shape)
    } else this.clip(shape).background(PlSurface)
}

/**
 * Bare round button: the transport (play, seek, episode step) and the top bar. No disc behind the icon (the look the
 * viewer asked for), just a generous touch target and the shared squeeze-on-press feedback.
 */
@Composable
internal fun PlBareButton(size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.size(size).bounceClick(onClick).clip(CircleShape), Alignment.Center, content = content)
}

private val FillerAmber = Color(0xFFFFB74D)

/** Marks an anime filler episode in the lists and on the player. */
@Composable
internal fun FillerBadge(modifier: Modifier = Modifier, compact: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Text(
        "FILLER",
        modifier.clip(shape).background(FillerAmber.copy(alpha = 0.16f)).border(0.75.dp, FillerAmber.copy(alpha = 0.55f), shape)
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 1.5.dp else 2.5.dp),
        color = FillerAmber, fontSize = if (compact) 9.sp else 10.sp, fontWeight = FontWeight.Black, letterSpacing = 0.6.sp, maxLines = 1
    )
}

/**
 * The skip intro / recap / outro button. With [auto] on, a light gradient sweeps across it for [AutoSkipMs] and then it
 * skips by itself; tapping skips right away. [token] identifies the segment so the sweep restarts for the next one.
 */
@Composable
internal fun SkipPill(
    label: String, compact: Boolean, auto: Boolean, token: Any, onSkip: () -> Unit, modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    val sweep = remember(token) { Animatable(0f) }
    val skip by rememberUpdatedState(onSkip)
    LaunchedEffect(token, auto) {
        sweep.snapTo(0f)
        if (auto) {
            sweep.animateTo(1f, tween(AutoSkipMs, easing = LinearEasing))
            skip()
        }
    }
    Row(
        modifier.bounceClick { skip() }.plGlass(shape, Color.Black.copy(alpha = 0.62f))
            .drawBehind {
                val w = size.width * sweep.value
                if (w > 0f) {
                    // Soft light that thickens towards the leading edge, with a thin bright edge as it advances.
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.42f)), startX = 0f, endX = w),
                        size = Size(w, size.height)
                    )
                    if (sweep.value < 0.999f) drawRect(Color.White.copy(alpha = 0.65f), Offset(w - 1.5.dp.toPx(), 0f), Size(1.5.dp.toPx(), size.height))
                }
            }
            .padding(horizontal = if (compact) 14.dp else 20.dp, vertical = if (compact) 8.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ti.PlayerForward, null, Modifier.size(if (compact) 16.dp else 20.dp), tint = Color.White)
        Text(
            label, Modifier.padding(start = 8.dp), color = Color.White,
            fontSize = if (compact) 13.sp else 15.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
    }
}
