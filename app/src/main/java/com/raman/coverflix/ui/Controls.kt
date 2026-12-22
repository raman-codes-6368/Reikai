package com.raman.coverflix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The app's switch: a solid pill with a dark, slightly wide thumb that stretches while pressed. */
@Composable
fun FlixToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val track by animateColorAsState(if (checked) MaterialTheme.colorScheme.primary else Color(0xFF343436), tween(180), label = "track")
    val width by animateDpAsState(if (pressed) 31.dp else 26.dp, spring(stiffness = 600f), label = "width")
    val x by animateDpAsState(if (checked) 52.dp - width - 4.dp else 4.dp, spring(dampingRatio = 0.75f, stiffness = 500f), label = "x")
    Box(
        modifier.toggleable(checked, source, FocusRing, role = Role.Switch, onValueChange = onCheckedChange)
            .size(52.dp, 30.dp).clip(CircleShape).background(track),
        contentAlignment = Alignment.CenterStart
    ) { Box(Modifier.offset(x = x).size(width, 22.dp).clip(CircleShape).background(Color(0xFF141416))) }
}

/** The app's slider: a rounded track with a white pill handle. Tap, drag and D-pad left / right. */
@Composable
fun FlixSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null
) {
    val accent = MaterialTheme.colorScheme.primary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val start = valueRange.start
    val span = valueRange.endInclusive - start
    val fraction = if (span <= 0f) 0f else ((value - start) / span).coerceIn(0f, 1f)
    val current by rememberUpdatedState(fraction)

    fun emit(f: Float) {
        var v = f.coerceIn(0f, 1f)
        if (steps > 0) v = (v * (steps + 1)).roundToInt() / (steps + 1f)
        change(start + v * span)
    }

    val input = if (!enabled) Modifier else Modifier
        .onKeyEvent { e ->
            val dir = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
            if (dir == 0) return@onKeyEvent false
            if (e.type == KeyEventType.KeyDown) emit(current + (if (rtl) -dir else dir) * (if (steps > 0) 1f / (steps + 1) else 0.05f))
            else if (e.type == KeyEventType.KeyUp) finished?.invoke()
            true
        }
        .focusable()
        .pointerInput(start, span, steps, rtl) {
            detectTapGestures { p ->
                val f = p.x / size.width.coerceAtLeast(1)
                emit(if (rtl) 1f - f else f)
                finished?.invoke()
            }
        }
        .pointerInput(start, span, steps, rtl) {
            fun at(x: Float) {
                val f = x / size.width.coerceAtLeast(1)
                emit(if (rtl) 1f - f else f)
            }
            detectHorizontalDragGestures(
                onDragStart = { at(it.x) },
                onDragEnd = { finished?.invoke() },
                onDragCancel = { finished?.invoke() }
            ) { event, _ -> event.consume(); at(event.position.x) }
        }

    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(start, valueRange.endInclusive), valueRange, steps)
        }.then(input),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color(0xFF343436))) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(accent))
        }
        Box(Modifier.offset(x = (maxWidth - 14.dp) * fraction).size(14.dp, 26.dp).clip(CircleShape).background(Color.White))
    }
}

/**
 * Remembers every item size it has seen, so the scrollbar's position comes from real measurements (items it has not
 * seen yet count as the average). A plain "items above / items below" ratio jumps whenever a tall item like the hero
 * or a shelf scrolls in, and when the viewport grows as the bottom bar slides away.
 */
internal class ScrollEstimator {
    private val sizes = HashMap<Int, Float>()
    private var sum = 0f

    fun record(index: Int, size: Float) { val old = sizes.put(index, size); sum += size - (old ?: 0f) }

    /** Forget items past the end after the list shrinks. */
    fun trim(count: Int) {
        if (sizes.keys.none { it >= count }) return
        sizes.keys.removeAll { it >= count }
        sum = sizes.values.sum()
    }

    private val avg: Float get() = if (sizes.isEmpty()) 1f else sum / sizes.size
    fun before(index: Int): Float { val a = avg; var t = 0f; for (i in 0 until index) t += sizes[i] ?: a; return t }
    fun total(count: Int): Float = sum + (count - sizes.size).coerceAtLeast(0) * avg

    /** The item at [offset] px from the start, and how far into it. */
    fun indexAt(offset: Float, count: Int): Pair<Int, Int> {
        val a = avg; var acc = 0f
        for (i in 0 until count) {
            val sz = sizes[i] ?: a
            if (acc + sz > offset) return i to (offset - acc).toInt().coerceAtLeast(0)
            acc += sz
        }
        return (count - 1).coerceAtLeast(0) to 0
    }
}

/** 0 at the top, 1 at the end, from [est]; null when everything fits. [scrolled] / [content] / [viewport] are in px. */
private fun fraction(scrolled: Float, content: Float, viewport: Float): Float? {
    val max = content - viewport
    return if (max <= 1f) null else (scrolled / max).coerceIn(0f, 1f)
}

private fun LazyListState.fraction(est: ScrollEstimator): Float? {
    val info = layoutInfo
    val vis = info.visibleItemsInfo
    val first = vis.firstOrNull() ?: return null
    est.trim(info.totalItemsCount)
    vis.forEach { est.record(it.index, (it.size + info.mainAxisItemSpacing).toFloat()) }
    val viewport = (info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding).toFloat()
    return fraction(est.before(first.index) + firstVisibleItemScrollOffset, est.total(info.totalItemsCount), viewport)
}

private fun LazyGridState.fraction(est: ScrollEstimator): Float? {
    val info = layoutInfo
    val vis = info.visibleItemsInfo
    val first = vis.firstOrNull() ?: return null
    est.trim(info.totalItemsCount)
    val lanes = vis.maxOf { it.column + it.span }.coerceAtLeast(1)
    // One grid row holds `lanes` items, so each item's share of the scroll distance is its row height / lanes (full-width items count whole).
    vis.forEach { est.record(it.index, (it.size.height + info.mainAxisItemSpacing) * it.span / lanes.toFloat()) }
    val viewport = (info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding).toFloat()
    val firstShare = (first.size.height + info.mainAxisItemSpacing) * first.span / lanes.toFloat()
    val into = firstVisibleItemScrollOffset * firstShare / (first.size.height + info.mainAxisItemSpacing).coerceAtLeast(1)
    return fraction(est.before(first.index) + into, est.total(info.totalItemsCount), viewport)
}

/**
 * Slim thumb that shows while scrolling, and can be grabbed: hold it and drag to run through a long list quickly.
 * [position] is 0 at the top and 1 at the end; [seek] jumps to such a fraction.
 */
private fun Modifier.flixScrollbar(
    active: () -> Boolean, insets: () -> Pair<Int, Int>, position: () -> Float?, seek: suspend (Float) -> Unit
) = composed {
    var dragging by remember { mutableStateOf(false) }
    val shown = active() || dragging
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 90 else 400, if (shown) 0 else 900), label = "bar")
    val grow by animateFloatAsState(if (dragging) 1f else 0f, tween(120), label = "barGrow")
    val accent = MaterialTheme.colorScheme.primary
    val scope = rememberCoroutineScope()
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val h = 32.dp
    val pad = 4.dp
    this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (alpha < 0.15f) return@awaitEachGesture
                val pos = position() ?: return@awaitEachGesture
                val (top0, bottom0) = insets()
                val top = maxOf(top0, bottom0) // same free margin above as below
                val bottom = top
                val hPx = h.toPx(); val padPx = pad.toPx()
                val travel = size.height - top - bottom - 2 * padPx - hPx
                if (travel <= 0f) return@awaitEachGesture
                val thumbTop = top + padPx + travel * pos.coerceIn(0f, 1f)
                val slop = 14.dp.toPx()
                if (down.position.x < size.width - 36.dp.toPx() || down.position.y < thumbTop - slop || down.position.y > thumbTop + hPx + slop) return@awaitEachGesture
                down.consume()
                dragging = true
                val hold = (down.position.y - thumbTop).coerceIn(0f, hPx)
                try {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        ch.consume()
                        if (!ch.pressed) break
                        val f = ((ch.position.y - hold - top - padPx) / travel).coerceIn(0f, 1f)
                        job[0]?.cancel()
                        job[0] = scope.launch { seek(f) }
                    }
                } finally { dragging = false }
            }
        }
        .drawWithContent {
            drawContent()
            if (alpha <= 0f) return@drawWithContent
            val pos = position() ?: return@drawWithContent
            val (top0, bottom0) = insets()
            val top = maxOf(top0, bottom0) // same free margin above as below
            val bottom = top
            val hPx = h.toPx()
            val w = (3 + 4 * grow).dp.toPx()
            val travel = size.height - top - bottom - 2 * pad.toPx() - hPx
            if (travel <= 0f) return@drawWithContent
            drawRoundRect(
                accent.copy(alpha = alpha), Offset(size.width - w - 3.dp.toPx(), top + pad.toPx() + travel * pos.coerceIn(0f, 1f)),
                Size(w, hPx), CornerRadius(w)
            )
        }
}

@Composable
fun FlixLazyColumn(
    modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp), reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(), userScrollEnabled: Boolean = true,
    content: LazyListScope.() -> Unit
) {
    val est = remember { ScrollEstimator() }
    val bar = if (reverseLayout) Modifier else Modifier.flixScrollbar(
        { state.isScrollInProgress }, { state.layoutInfo.beforeContentPadding to state.layoutInfo.afterContentPadding },
        { state.fraction(est) }
    ) { f ->
        val info = state.layoutInfo
        val viewport = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding
        val (i, off) = est.indexAt(f * (est.total(info.totalItemsCount) - viewport).coerceAtLeast(0f), info.totalItemsCount)
        state.scrollToItem(i, off)
    }
    val top = LocalHeaderInset.current
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    val padded = PaddingValues.Absolute(
        left = contentPadding.calculateLeftPadding(dir), right = contentPadding.calculateRightPadding(dir),
        top = contentPadding.calculateTopPadding() + top, bottom = contentPadding.calculateBottomPadding()
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalHeaderInset provides 0.dp) {
        LazyColumn(modifier.then(bar), state, padded, reverseLayout, verticalArrangement, horizontalAlignment, flingBehavior, userScrollEnabled, content = content)
    }
}

@Composable
fun FlixLazyVerticalGrid(
    columns: GridCells, modifier: Modifier = Modifier, state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp), reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(), userScrollEnabled: Boolean = true,
    content: LazyGridScope.() -> Unit
) {
    val est = remember { ScrollEstimator() }
    val bar = Modifier.flixScrollbar(
        { state.isScrollInProgress }, { state.layoutInfo.beforeContentPadding to state.layoutInfo.afterContentPadding },
        { state.fraction(est) }
    ) { f ->
        val info = state.layoutInfo
        val viewport = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding
        val (i, off) = est.indexAt(f * (est.total(info.totalItemsCount) - viewport).coerceAtLeast(0f), info.totalItemsCount)
        state.scrollToItem(i, off)
    }
    val top = LocalHeaderInset.current
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    val padded = PaddingValues.Absolute(
        left = contentPadding.calculateLeftPadding(dir), right = contentPadding.calculateRightPadding(dir),
        top = contentPadding.calculateTopPadding() + top, bottom = contentPadding.calculateBottomPadding()
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalHeaderInset provides 0.dp) {
        LazyVerticalGrid(columns, modifier.then(bar), state, padded, reverseLayout, verticalArrangement, horizontalArrangement, flingBehavior, userScrollEnabled, content = content)
    }
}

fun Modifier.flixVerticalScroll(state: ScrollState, enabled: Boolean = true): Modifier =
    flixScrollbar({ state.isScrollInProgress }, { 0 to 0 }, {
        val max = state.maxValue
        if (max <= 0 || max == Int.MAX_VALUE) null else state.value / max.toFloat()
    }) { f -> state.scrollTo((f * state.maxValue).toInt()) }.verticalScroll(state, enabled)


/** Title (up to two lines) with the subtitle right under it, in a fixed-height block so rows never jump. */
@Composable
fun CardCaption(title: String, sub: String, titleStyle: TextStyle, subStyle: TextStyle, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {}) {
            Text(" ", minLines = 2, maxLines = 2, style = titleStyle)
            Text(" ", maxLines = 1, style = subStyle)
        }
        Column(Modifier.matchParentSize()) {
            Text(title, Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = titleStyle, color = cs.onSurface, textAlign = align)
            Text(sub, Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = subStyle, color = cs.onSurfaceVariant, textAlign = align)
        }
    }
}