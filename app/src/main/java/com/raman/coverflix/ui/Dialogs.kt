package com.raman.coverflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.raman.coverflix.ui.glass.backdrops.LayerBackdrop
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/*
 * Reikai dialog kit. Every dialog in the app is a bottom sheet built from these pieces:
 *
 *  - slides up from the bottom over a lightly dimmed page, frosting only what is behind it; tap outside, press Back or drag it down to close;
 *  - one glass surface: 28dp top corners, drag handle, faint rim, max 560dp wide (centred on tablets);
 *  - centred title with an optional quiet subtitle (or leading art such as a poster, left aligned);
 *  - scrolling body;
 *  - footer buttons side by side, full width: quiet grey pills, one accent pill for the main action.
 */

/** Gap between body sections. */
val DialogGap = 20.dp

/** Makes a Dialog's own window cover the screen so the sheet can dock to the real bottom edge. */
@Composable
internal fun SheetWindow() {
    val view = androidx.compose.ui.platform.LocalView.current
    SideEffect {
        val w = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@SideEffect
        w.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT)
        w.setDimAmount(0f)
        w.setWindowAnimations(0) // the sheet animates itself
        keepBarIconsLight(w)
    }
}

/** Lets sheet content slide the sheet away (e.g. an "Apply" button) instead of just removing it. */
val LocalSheetClose = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/** One overlay, as handed from its call site to the [SheetLayer]. */
internal class OverlaySpec(val locals: CompositionLocalContext, val draw: @Composable (LayerBackdrop?) -> Unit)

private class SheetSpec(
    val onDismiss: () -> Unit,
    val dismissOnOutside: Boolean,
    val maxHeightFraction: Float,
    val fixedHeight: Boolean,
    val content: @Composable ColumnScope.() -> Unit
)

/** The sheets currently open, drawn inside the app's own window so their glass can blur what is behind them. */
class SheetHostState {
    internal val sheets = mutableStateListOf<State<OverlaySpec>>()
    val isOpen: Boolean get() = sheets.isNotEmpty()
}

/** Null on TV and inside other dialog windows: a sheet then opens in a window of its own. */
val LocalSheetHost = staticCompositionLocalOf<SheetHostState?> { null }

/** Set for a player panel shown through the [SheetLayer]: it frosts the whole page, not just the video. */
internal class OverlayGlass(val backdrop: LayerBackdrop?)
internal val LocalOverlayGlass = staticCompositionLocalOf<OverlayGlass?> { null }

/** Shows [content] above the whole app for as long as this call stays in composition. */
@Composable
internal fun AppOverlay(host: SheetHostState, content: @Composable (LayerBackdrop?) -> Unit) {
    val spec = rememberUpdatedState(OverlaySpec(currentCompositionLocalContext, content))
    DisposableEffect(host) {
        host.sheets.add(spec)
        onDispose { host.sheets.remove(spec) }
    }
}

/** Draws the open sheets. [backdrop] is the recorded app behind them; this layer must sit outside that recording. */
@Composable
fun SheetLayer(host: SheetHostState, backdrop: LayerBackdrop?) {
    host.sheets.forEach { entry ->
        key(entry) {
            val spec = entry.value
            CompositionLocalProvider(spec.locals) {
                // The app's header glass must not be sampled from up here.
                CompositionLocalProvider(LocalTopBackdrop provides null) {
                    val focus = LocalFocusManager.current
                    val keyboard = LocalSoftwareKeyboardController.current
                    var hasFocus by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { focus.clearFocus() }
                    DisposableEffect(Unit) { onDispose { if (hasFocus) keyboard?.hide() } }
                    Box(Modifier.fillMaxSize().onFocusChanged { hasFocus = it.hasFocus }) { spec.draw(backdrop) }
                }
            }
        }
    }
}

/**
 * The sheet itself: a glass surface that slides up from the bottom over a lightly dimmed page. Back, an outside tap
 * and a downward drag on the handle slide it away. [fixedHeight] makes it [maxHeightFraction] of the screen tall
 * (for content that fills its space, like a list); otherwise it wraps its content up to that height.
 */
@Composable
fun BottomSheetHost(
    onDismiss: () -> Unit,
    dismissOnOutside: Boolean = true,
    maxHeightFraction: Float = 0.9f,
    fixedHeight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val spec = rememberUpdatedState(SheetSpec(onDismiss, dismissOnOutside, maxHeightFraction, fixedHeight, content))
    val host = LocalSheetHost.current
    if (host != null) {
        AppOverlay(host) { backdrop -> SheetBody(spec.value, backdrop, closeRequests = 0, handleBack = true) }
        return
    }
    var closeRequests by remember { mutableIntStateOf(0) }
    Dialog(
        onDismissRequest = { if (dismissOnOutside) closeRequests++ },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        SheetWindow()
        SheetBody(spec.value, backdrop = null, closeRequests = closeRequests, handleBack = false)
    }
}

@Composable
private fun SheetBody(spec: SheetSpec, backdrop: LayerBackdrop?, closeRequests: Int, handleBack: Boolean) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    val dismiss by rememberUpdatedState(spec.onDismiss)
    val cancellable by rememberUpdatedState(spec.dismissOnOutside)
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch { progress.animateTo(0f, tween(200, easing = FastOutLinearInEasing)); dismiss() }
        }
    }
    // Back / outside taps on a dialog window arrive as requests so the sheet can slide away first.
    LaunchedEffect(closeRequests) { if (closeRequests > 0) close() }
    if (handleBack) BackHandler { if (cancellable) close() }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * spec.maxHeightFraction).dp
    val shape = RoundedCornerShape(topStart = SheetRadius, topEnd = SheetRadius)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        // The same light dim the drop-down menus use, edge to edge (status bar included).
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) * (1f - (drag / 1200f).coerceIn(0f, 1f)) }
                .background(Color.Black.copy(alpha = 0.25f))
                .scrimClickable { if (cancellable) close() }
        )
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .widthIn(max = 560.dp).fillMaxWidth()
                    .then(if (spec.fixedHeight) Modifier.height(maxHeight) else Modifier.heightIn(max = maxHeight))
                    // Moved by placement, not by a layer, so the glass re-samples as the sheet slides.
                    .layout { measurable, constraints ->
                        val p = measurable.measure(constraints)
                        layout(p.width, p.height) { p.place(0, ((1f - progress.value) * p.height + drag).roundToInt()) }
                    }
                    .menuGlass(backdrop, shape)
                    .scrimClickable { }
                    .navigationBarsPadding()
            ) {
                // Drag handle: pull the sheet down to close it.
                Box(
                    Modifier.fillMaxWidth().height(28.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = { if (drag > 96.dp.toPx() && cancellable) close() else scope.launch { animate(drag, 0f) { v, _ -> drag = v } } },
                                onDragCancel = { drag = 0f }
                            ) { change, dy -> change.consume(); drag = (drag + dy).coerceAtLeast(0f) }
                        },
                    Alignment.Center
                ) {
                    Box(Modifier.width(40.dp).height(4.dp).clip(CircleShape).background(cs.onSurfaceVariant.copy(alpha = 0.35f)))
                }
                CompositionLocalProvider(LocalSheetClose provides close) { spec.content(this) }
            }
        }
    }
}

@Composable
fun FlixDialog(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    scroll: Boolean = true,
    dismissOnOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    BottomSheetHost(onDismiss, dismissOnOutside) {
        Column(
            Modifier.weight(1f, fill = false)
                .then(if (scroll) Modifier.flixVerticalScroll(rememberScrollState()) else Modifier)
                .padding(start = 20.dp, end = 20.dp, bottom = if (actions != null) 8.dp else 20.dp)
        ) {
            if (title != null) DialogHeader(title, subtitle, leading)
            content()
        }
        if (actions != null) Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

@Composable
private fun DialogHeader(title: String, subtitle: String?, leading: (@Composable () -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    if (leading != null) {
        Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            leading(); Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (subtitle != null) Text(subtitle, Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    } else Column(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            title, color = cs.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
        )
        if (subtitle != null) Text(
            subtitle, Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** Heavy title with a thin red ink stroke under its last line. */
@Composable
fun DialogTitle(text: String, modifier: Modifier = Modifier) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        modifier.padding(bottom = 6.dp).drawBehind {
            val l = layout ?: return@drawBehind
            if (l.lineCount == 0) return@drawBehind
            val last = l.lineCount - 1
            val y = l.getLineBaseline(last) + 5.dp.toPx()
            val end = l.getLineRight(last).coerceAtMost(size.width)
            val seed = text.hashCode()
            drawPath(
                brushBlade(
                    Offset(l.getLineLeft(last), y + 0.5f.dp.toPx()), Offset(end, y - 1.dp.toPx()),
                    bow = -1.5f.dp.toPx(), thick = 2.4f.dp.toPx(), peak = 0.3f, upTo = 1f,
                    rough = 0.3f.dp.toPx(), j = { (((seed * 31 + it * 17) and 0xFF) / 255f) - 0.5f }
                ),
                ReikaiRed.copy(alpha = 0.95f)
            )
        },
        maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it },
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black
    )
}

/**
 * Footer button. Buttons share the footer width: the [primary] one (accent pill) is a little wider than the grey ones.
 * [danger] tints it (or its text) for destructive actions; a lone danger button keeps its natural width.
 */
@Composable
fun RowScope.DialogButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, danger: Boolean = false, enabled: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(90), label = "dlgBtn")
    PressHaptic(src, if (primary) Haptic.CLICK else Haptic.TICK)
    val bg = when { !primary -> cs.surfaceContainerHighest; danger -> cs.error; else -> cs.primary }
    val fg = when { primary && danger -> cs.onError; primary -> cs.onPrimary; danger -> cs.error; else -> cs.onSurface }
    val width = if (danger && !primary) Modifier else Modifier.weight(if (primary) 1.4f else 1f)
    Box(
        modifier.then(width)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(interactionSource = src, indication = FocusRing, enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Small label above a group of controls in a dialog body. */
@Composable
fun DialogSection(text: String, modifier: Modifier = Modifier, first: Boolean = false) {
    Text(
        text, modifier.padding(top = if (first) 0.dp else DialogGap, bottom = 10.dp),
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
    )
}

/** Inline text action inside a dialog body (e.g. "Open release page"). */
@Composable
fun DialogLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Text(
        text,
        modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp),
        color = if (danger) cs.error else cs.primary,
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
    )
}

/**
 * One choice in a list: optional leading icon (or [leadingText], e.g. a flag), title, optional subtitle and a
 * round check on the right. The chosen row lifts onto the neutral chip tone (no coloured wash, no outline);
 * the accent only appears in the check itself.
 */
@Composable
fun DialogOption(
    title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    subtitle: String? = null, icon: ImageVector? = null, leadingText: String? = null
) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.surfaceContainerHigh else Color.Transparent, tween(180), label = "optBg")
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = FocusRing, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = if (selected) cs.onSurface else cs.onSurfaceVariant)
        else if (leadingText != null) Text(leadingText, style = MaterialTheme.typography.titleMedium)
        Column(Modifier.weight(1f).padding(start = if (icon != null || leadingText != null) 14.dp else 2.dp, end = 12.dp)) {
            Text(
                title, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
            if (subtitle != null) Text(subtitle, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        SelectCheck(selected)
    }
}

/** The shared "this one is chosen" marker: a filled accent circle with a check, or a quiet empty ring. */
@Composable
fun SelectCheck(selected: Boolean, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) cs.primary else Color.Transparent, tween(180), label = "checkFill")
    val ring by animateColorAsState(if (selected) cs.primary else cs.outline.copy(alpha = 0.7f), tween(180), label = "checkRing")
    Box(
        modifier.size(22.dp).clip(CircleShape).background(fill).border(1.5.dp, ring, CircleShape),
        Alignment.Center
    ) { if (selected) Icon(Ti.Check, null, Modifier.size(14.dp), tint = cs.onPrimary) }
}

/** Search field sized for dialogs. */
@Composable
fun DialogSearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().height(48.dp).glassField(RoundedCornerShape(50), cs.surfaceContainerHighest)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ti.Search, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        Box(Modifier.weight(1f).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.primary)
            )
        }
    }
}

/** Poster thumbnail for a dialog header. */
@Composable
fun DialogPoster(url: String?, description: String?) {
    Box(
        Modifier.width(52.dp).height(74.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        coil.compose.AsyncImage(
            url, description, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
    }
}
