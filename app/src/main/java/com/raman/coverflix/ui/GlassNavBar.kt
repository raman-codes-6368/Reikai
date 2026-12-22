package com.raman.coverflix.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raman.coverflix.ui.glass.backdrops.LayerBackdrop
import com.raman.coverflix.ui.glass.drawBackdrop
import com.raman.coverflix.ui.glass.effects.blur
import com.raman.coverflix.ui.glass.effects.colorControls
import com.raman.coverflix.ui.glass.effects.lens
import com.raman.coverflix.ui.glass.highlight.Highlight
import com.raman.coverflix.ui.glass.shadow.Shadow
import com.raman.coverflix.ui.glass.backdrops.layerBackdrop
import com.raman.coverflix.ui.glass.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt

/*
 * Liquid-glass floating bottom bar. The glass is Kyant0/backdrop (Apache-2.0, vendored in ui/glass, the same pipeline
 * BitChord uses): the page behind the bar is recorded into a layer, then blurred, saturated and bent by a lens
 * shader inside the bar's pill, with a light rim and a soft shadow. The selected tab sits on BitChord's selection
 * pill (GlassSelectionPill.kt): a flat, outline-free fill at rest that lifts into a glass lens while it travels or
 * is dragged. Needs Android 12+ for the blur; Android 13+ adds the lens
 * refraction. Older phones get a plain translucent pill.
 */

/** Resolution the glass records and processes the page at. The blur hides the upscale; it keeps the bar cheap. */
private const val GLASS_SCALE = 0.33f
private const val GLASS_BLUR_DP = 8f
private const val GLASS_LENS_DP = 24f
private val GlassTint = Color(0xFF121212).copy(alpha = 0.40f)
private val PILL_INSET = 4.dp
/** BitChord's selected-tab fill on dark glass. */
private val PILL_FILL = Color.White.copy(alpha = 0.14f)

/** True where the page can be blurred behind the bar (Android 12+). */
internal fun glassNavSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
private fun Modifier.liquidGlass(backdrop: LayerBackdrop, shape: CornerBasedShape, export: LayerBackdrop): Modifier {
    val d = LocalDensity.current
    val blurPx = with(d) { GLASS_BLUR_DP.dp.toPx() } * GLASS_SCALE
    val lensPx = with(d) { GLASS_LENS_DP.dp.toPx() } * GLASS_SCALE
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = 1.5f)
            blur(blurPx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens(refractionHeight = lensPx, refractionAmount = lensPx, depthEffect = true, chromaticAberration = true)
            }
        },
        highlight = { Highlight.Default },
        shadow = { Shadow.Default },
        onDrawSurface = { drawRect(color = GlassTint, size = size) },
        exportedBackdrop = export,
        backdropScale = GLASS_SCALE
    )
}

/**
 * The floating bar: a capsule centred above the system bar, [ids] in order, [selected] on the sliding pill.
 * [backdrop] is the recorded page (null = plain translucent pill). [hide] 0..1 slides the whole bar off the bottom.
 */
@Composable
internal fun FloatingGlassBar(
    selected: Int, ids: List<Int>, backdrop: LayerBackdrop?, onSelect: (Int) -> Unit,
    hide: () -> Float, modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val shape = remember { RoundedCornerShape(percent = 50) }
    val count = ids.size.coerceAtLeast(1)
    val selIdx = ids.indexOf(selected).coerceAtLeast(0)
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptic()
    val pill = remember { GlassPillMotion(scope, selIdx) }
    val barGlass = rememberLayerBackdrop()
    val tabRow = rememberLayerBackdrop()
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val insetPx = with(density) { PILL_INSET.toPx() }
    val cell = rowSize.width.toFloat() / count
    val rowHeight = rowSize.height.toFloat()
    pill.stepDp = cell / density.density
    // The lifted pill stands taller than the whole bar, keeping its cell's proportions.
    val restSize = Size(cell, rowHeight)
    val liftedHeight = rowHeight + 2 * insetPx + with(density) { PILL_GROW_HEIGHT.toPx() }
    val liftedSize = if (rowHeight > 0f) Size(liftedHeight * cell / rowHeight, liftedHeight) else restSize
    val centerInRow = { position: Float ->
        val x = position * cell + cell / 2f
        Offset(if (rtl) rowSize.width - x else x, rowHeight / 2f)
    }
    val currentSel by rememberUpdatedState(selIdx)
    val currentIds by rememberUpdatedState(ids)
    val currentSelect by rememberUpdatedState(onSelect)
    LaunchedEffect(selIdx) { pill.animateTo(selIdx) }

    Box(
        modifier.fillMaxWidth()
            .graphicsLayer { translationY = hide() * size.height }
            .navigationBarsPadding()
            .padding(start = 19.dp, end = 19.dp, bottom = FlixDims.navFloatGap),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Not clipped: the lifted pill is allowed to stand past the bar's edges.
        Box(Modifier.widthIn(max = 440.dp).fillMaxWidth().height(FlixDims.navFloatHeight)) {
            Box(
                Modifier.matchParentSize().then(
                    if (backdrop != null) Modifier.liquidGlass(backdrop, shape, barGlass)
                    else Modifier.clip(shape).background(Color(0xFF1B1B1F).copy(alpha = 0.92f)).border(0.5.dp, Color.White.copy(alpha = 0.14f), shape)
                )
            )
            Box(Modifier.fillMaxSize().padding(PILL_INSET)) {
                if (rowSize.width > 0 && (backdrop == null || pill.isFlat)) {
                    FlatSelectionPill(
                        PILL_FILL,
                        Modifier.matchParentSize().pillPlacement({ centerInRow(pill.position) }, { pill.liveSize(restSize, liftedSize) })
                    )
                }
                Row(
                    Modifier.fillMaxSize()
                        .onSizeChanged { rowSize = it }
                        .layerBackdrop(tabRow)
                        .pointerInput(rtl) {
                            var start = 0
                            var total = 0f
                            var lastTick = 0
                            fun at() = (start + (if (rtl) -total else total) / (size.width.toFloat() / currentIds.size))
                                .coerceIn(0f, currentIds.lastIndex.toFloat())
                            detectHorizontalDragGestures(
                                onDragStart = { start = currentSel; total = 0f; lastTick = start; pill.startDrag() },
                                onDragCancel = { pill.release(currentSel) },
                                onDragEnd = {
                                    val next = at().roundToInt()
                                    pill.release(next)
                                    if (next != currentSel) currentSelect(currentIds[next])
                                },
                                onHorizontalDrag = { _, delta ->
                                    total += delta
                                    val position = at()
                                    pill.dragTo(position)
                                    if (position.roundToInt() != lastTick) { lastTick = position.roundToInt(); haptic(Haptic.TICK) }
                                }
                            )
                        }
                ) {
                    ids.forEach { id ->
                        val tab = NavTabs[id]
                        val sel = id == selected
                        val tint by animateColorAsState(if (sel) cs.primary else Color.White.copy(alpha = 0.74f), tween(180), label = "glassTint")
                        val iconScale by animateFloatAsState(if (sel) 1.08f else 1f, spring(dampingRatio = 0.72f, stiffness = 380f), label = "glassIcon")
                        Column(
                            Modifier.weight(1f).fillMaxHeight()
                                .semantics { role = Role.Tab; this.selected = sel }
                                .bounceClick(if (sel) Haptic.TICK else Haptic.CLICK) { if (!sel) onSelect(id) },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                if (sel) tab.iconSolid else tab.icon, tab.label,
                                Modifier.size(24.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale }, tint = tint
                            )
                            Text(
                                tab.label, Modifier.padding(top = 3.dp), color = tint, maxLines = 1, softWrap = false,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, lineHeight = 12.sp),
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
            if (backdrop != null && rowSize.width > 0 && !pill.isFlat) {
                GlassSelectionPill(
                    pill, PILL_FILL, barGlass, tabRow, backdrop,
                    Modifier.matchParentSize().pillPlacement(
                        { centerInRow(pill.position) + Offset(insetPx, insetPx) },
                        { pill.liveSize(restSize, liftedSize) }
                    )
                )
            }
        }
    }
}
