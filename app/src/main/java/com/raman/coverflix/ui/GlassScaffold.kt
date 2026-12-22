package com.raman.coverflix.ui

import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.runtime.remember
import androidx.compose.animation.core.EaseInOut
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raman.coverflix.ui.glass.backdrops.LayerBackdrop

/** Height of the pinned header over the current page. Lazy lists add it to their top content padding. */
internal val LocalHeaderInset = compositionLocalOf { 0.dp }

/** BitChord's foot fade: the strip is whole down to 60% of its height, then eases out so no edge shows. */
private val FootFade = Brush.verticalGradient(
    colorStops = Array(9) { i ->
        val t = i / 8f
        (0.6f + 0.4f * t) to Color.Black.copy(alpha = 1f - EaseInOut.transform(t))
    }
)

/**
 * BitChord's scroll edge (its TopFadeBlur): blur only, no tint, strongest along the very top under the status bar and
 * easing out to nothing just below the header. Below Android 12 it is a soft gradient instead.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun TopBlur(haze: HazeState, height: Dp, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }) {
    if (!glassNavSupported()) {
        ProgressiveBlurEdge(top = true, height = height / 0.7f, modifier = modifier, alpha = alpha)
        return
    }
    val bg = MaterialTheme.colorScheme.background
    Box(
        modifier.fillMaxWidth().height(height)
            .graphicsLayer { this.alpha = alpha(); compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(FootFade, blendMode = BlendMode.DstIn)
            }
            .hazeEffect(state = haze) {
                backgroundColor = bg
                tints = emptyList()
                blurRadius = 24.dp
                noiseFactor = 0f
                inputScale = HazeInputScale.Fixed(0.33f)
                progressive = HazeProgressive.verticalGradient(easing = EaseInOut, startIntensity = 1f, endIntensity = 0f)
            }
    )
}

/**
 * A page with a pinned header. The content fills the whole screen and scrolls underneath the header, which sits on a
 * [TopBlur]; buttons and search fields in the header turn into liquid glass. TV keeps the simple stacked layout.
 */
@Composable
fun BlurHeaderScaffold(
    header: @Composable () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.(top: Dp) -> Unit
) {
    val bg = MaterialTheme.colorScheme.background
    if (FlixLayout.isTv) {
        Column(modifier.fillMaxSize().background(bg).statusBarsPadding()) {
            header()
            Box(Modifier.weight(1f).fillMaxWidth()) { content(0.dp) }
        }
        return
    }
    val backdrop = rememberTopBackdrop()
    val haze = remember { HazeState() }
    SubcomposeLayout(modifier.fillMaxSize().background(bg)) { constraints ->
        val loose = constraints.copy(minWidth = constraints.maxWidth, minHeight = 0)
        val head = subcompose("header") {
            CompositionLocalProvider(LocalTopBackdrop provides backdrop) {
                Column(Modifier.fillMaxWidth().statusBarsPadding()) { header() }
            }
        }.map { it.measure(loose) }
        val top = (head.maxOfOrNull { it.height } ?: 0).toDp()
        val body = subcompose("body") {
            // Never glass inside the recorded content: a layer cannot sample itself.
            CompositionLocalProvider(LocalTopBackdrop provides null, LocalHeaderInset provides top) {
                Box(Modifier.fillMaxSize().recordTopBackdrop(backdrop).hazeSource(haze)) { content(top) }
            }
        }.map { it.measure(constraints) }
        val strip = subcompose("blur") { TopBlur(haze, top + 16.dp) }.map { it.measure(loose) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            body.forEach { it.place(0, 0) }
            strip.forEach { it.place(0, 0) }
            head.forEach { it.place(0, 0) }
        }
    }
}

/** Liquid glass for a search field or round button in a header; a flat fill anywhere else. */
@Composable
fun Modifier.glassField(shape: Shape, fill: Color): Modifier {
    val backdrop = LocalTopBackdrop.current
    return if (backdrop != null && glassNavSupported())
        topGlass(backdrop, shape).border(0.75.dp, Color.White.copy(alpha = 0.14f), shape)
    else clip(shape).background(fill)
}
