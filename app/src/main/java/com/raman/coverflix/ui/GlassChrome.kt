package com.raman.coverflix.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.composed
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.raman.coverflix.ui.glass.backdrops.LayerBackdrop
import com.raman.coverflix.ui.glass.backdrops.layerBackdrop
import com.raman.coverflix.ui.glass.backdrops.rememberLayerBackdrop
import com.raman.coverflix.ui.glass.drawBackdrop
import com.raman.coverflix.ui.glass.effects.blur
import com.raman.coverflix.ui.glass.effects.colorControls
import com.raman.coverflix.ui.glass.effects.lens
import com.raman.coverflix.ui.glass.highlight.Highlight

/**
 * Liquid glass for the buttons that float over a scrolling page (top bars, the details page's back button).
 * The page records its own scrolling content into a backdrop ([recordTopBackdrop]), hands it down through
 * [LocalTopBackdrop], and every [GlassIconButton] / [GlassPill] below it refracts that content.
 */
val LocalTopBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/** True inside a [GlassPill]: the pill is the glass, so the buttons in it draw no surface of their own. */
val LocalInGlassPill = staticCompositionLocalOf { false }

@Composable
fun rememberTopBackdrop(): LayerBackdrop {
    val bg = MaterialTheme.colorScheme.background
    return rememberLayerBackdrop { drawRect(bg); drawContent() }
}

/** Records this scrolling content for the glass above it. A no-op before Android 12, where there is no blur. */
fun Modifier.recordTopBackdrop(backdrop: LayerBackdrop): Modifier =
    if (glassNavSupported()) layerBackdrop(backdrop) else this

private const val SCALE = 0.33f

fun Modifier.topGlass(
    backdrop: LayerBackdrop, shape: Shape, tint: Color = Color(0xFF121212).copy(alpha = 0.40f), rim: Boolean = true
): Modifier = composed {
    val d = LocalDensity.current
    val blurPx = with(d) { 6.dp.toPx() } * SCALE
    val lensPx = with(d) { 14.dp.toPx() } * SCALE
    drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = 1.5f)
            blur(blurPx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens(refractionHeight = lensPx, refractionAmount = lensPx, depthEffect = true, chromaticAberration = false)
            }
        },
        highlight = if (rim) ({ Highlight.Default }) else null,
        shadow = null,
        onDrawSurface = { drawRect(tint, size = size) },
        backdropScale = SCALE
    )
}

/** One glass capsule around a top bar's buttons and the profile avatar, like BitChord's shared actions pill. */
@Composable
fun GlassPill(backdrop: LayerBackdrop, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = remember { androidx.compose.foundation.shape.RoundedCornerShape(percent = 50) }
    Row(
        modifier.topGlass(backdrop, shape).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically
    ) { CompositionLocalProvider(LocalInGlassPill provides true, content = content) }
}

/** A large frosted surface (sheets and panels): strong blur and saturation, no lens, no highlight. */
fun Modifier.panelGlass(backdrop: LayerBackdrop, shape: Shape, tint: Color): Modifier = composed {
    val blurPx = with(LocalDensity.current) { 24.dp.toPx() } * 0.25f
    drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = { colorControls(saturation = 1.7f); blur(blurPx) },
        highlight = null,
        shadow = null,
        onDrawSurface = { drawRect(tint, size = size) },
        backdropScale = 0.25f
    )
}
