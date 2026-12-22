package com.raman.coverflix.ui

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/*
 * Android TV support.
 *
 * FlixLayout decides whether the app draws its phone layout (bottom bar, touch gestures, watch page) or its
 * ten-foot layout (side rail, D-pad focus rings, full-screen playback with remote keys). The decision is the
 * viewer's: Auto follows device detection, Mobile / TV pin it. Every composable reads FlixLayout.isTv, so a
 * change in Settings applies instantly without restarting the activity.
 *
 * Detection is ported from AniLife's TelevisionSignals: ui mode first, then the leanback / television system
 * features, then "launched from a TV home screen" (sticky), then "no touchscreen on a wide screen" — in that
 * order, because cheap set-top boxes often ship a handheld AOSP image that reports UI_MODE_TYPE_NORMAL.
 */

enum class LayoutMode(val label: String) { AUTO("Auto"), MOBILE("Phone"), TV("TV") }

/** Which fact made the device look like a television, for the "Detected" hint. */
enum class TvSignal(val label: String) {
    UI_MODE("TV mode"),
    LEANBACK("Android TV"),
    TELEVISION_FEATURE("TV hardware"),
    LEANBACK_LAUNCHER("TV home screen"),
    NO_TOUCHSCREEN("no touchscreen")
}

object FlixLayout {
    private const val PREFS = "reikai_layout_v1"
    private var sp: SharedPreferences? = null

    var mode by mutableStateOf(LayoutMode.AUTO)
        private set
    /** False until the first-launch layout picker has been answered. */
    var chosen by mutableStateOf(true)
        private set
    var detected by mutableStateOf<TvSignal?>(null)
        private set
    val detectedTv: Boolean get() = detected != null

    /** The one question the whole UI asks. */
    val isTv: Boolean
        get() = when (mode) {
            LayoutMode.AUTO -> detectedTv
            LayoutMode.TV -> true
            LayoutMode.MOBILE -> false
        }

    /** Call from onCreate / onNewIntent (before setContent): loads the choice and re-reads the device signals. */
    fun init(context: Context, launch: Intent?) {
        val app = context.applicationContext
        val p = sp ?: app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { sp = it }
        if (launch?.categories?.contains(Intent.CATEGORY_LEANBACK_LAUNCHER) == true && !p.getBoolean("leanback_seen", false)) {
            p.edit().putBoolean("leanback_seen", true).apply()
        }
        mode = LayoutMode.entries.firstOrNull { it.name == p.getString("mode", null) } ?: LayoutMode.AUTO
        chosen = p.getBoolean("chosen", false)
        detected = detectTv(app, p.getBoolean("leanback_seen", false))
    }

    fun choose(m: LayoutMode) {
        mode = m; chosen = true
        sp?.edit()?.putString("mode", m.name)?.putBoolean("chosen", true)?.apply()
    }

    /** Short status for settings rows, e.g. "Auto · TV". */
    val summary: String
        get() = if (mode == LayoutMode.AUTO) "Auto · ${if (detectedTv) "TV" else "Phone"}" else mode.label
}

fun detectTv(context: Context, leanbackSeen: Boolean): TvSignal? = runCatching {
    val cfg = context.resources.configuration
    val pm = context.packageManager
    val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    when {
        (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION -> TvSignal.UI_MODE
        ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION -> TvSignal.UI_MODE
        pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) || pm.hasSystemFeature("android.software.leanback_only") -> TvSignal.LEANBACK
        pm.hasSystemFeature("android.hardware.type.television") -> TvSignal.TELEVISION_FEATURE
        leanbackSeen -> TvSignal.LEANBACK_LAUNCHER
        cfg.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH && cfg.screenWidthDp >= 600 -> TvSignal.NO_TOUCHSCREEN
        else -> null
    }
}.getOrNull()

// ───────────────────────────── Focus ring ─────────────────────────────

/**
 * Indication that draws a white ring (and a faint lift tint) around whatever holds D-pad / keyboard focus.
 * Touch never focuses a clickable, so on a phone it only ever shows with a keyboard. Circles get a round ring,
 * everything else a rounded rectangle, so one indication fits posters, pills and icon buttons alike.
 */
object FocusRing : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusRingNode(interactionSource)
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = 0x5EA1
}

private class FocusRingNode(private val src: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private var focused = false

    override fun onAttach() {
        coroutineScope.launch {
            var count = 0
            src.interactions.collect { i ->
                when (i) {
                    is FocusInteraction.Focus -> count++
                    is FocusInteraction.Unfocus -> count = (count - 1).coerceAtLeast(0)
                    else -> return@collect
                }
                val f = count > 0
                if (f != focused) { focused = f; invalidateDraw() }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!focused) return
        val stroke = 2.5.dp.toPx()
        val round = abs(size.width - size.height) < 2f
        val r = if (round) size.minDimension / 2f else minOf(16.dp.toPx(), size.minDimension / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.10f), cornerRadius = CornerRadius(r))
        drawRoundRect(
            Color.White,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius((r - stroke / 2f).coerceAtLeast(0f)),
            style = Stroke(stroke)
        )
        // Thin dark inner line: keeps the ring readable on white buttons and bright posters.
        val inner = 1.5.dp.toPx()
        drawRoundRect(
            Color.Black.copy(alpha = 0.45f),
            topLeft = Offset(stroke + inner / 2f, stroke + inner / 2f),
            size = Size(size.width - 2 * stroke - inner, size.height - 2 * stroke - inner),
            cornerRadius = CornerRadius((r - stroke - inner / 2f).coerceAtLeast(0f)),
            style = Stroke(inner)
        )
    }
}

/** Touch-swallowing scrim / card background: never takes D-pad focus (it would be an invisible stop on TV). */
fun Modifier.scrimClickable(onClick: () -> Unit): Modifier = composed {
    this.focusProperties { canFocus = false }
        .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
}

// ───────────────────────────── Layout picker ─────────────────────────────

/**
 * First-launch (and Settings) dialog: Mobile or TV, with the detected one marked and focused,
 * plus "Decide automatically".
 */
@Composable
fun LayoutPickerDialog(onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val detectedTv = FlixLayout.detectedTv
    val tvFocus = remember { FocusRequester() }
    val mobileFocus = remember { FocusRequester() }
    val pick: (LayoutMode) -> Unit = { FlixLayout.choose(it); onDone() }
    // Dismissing (Back / tap outside) keeps whatever is in effect, so the question is never asked again by surprise.
    val sel: (LayoutMode) -> Boolean = { FlixLayout.chosen && FlixLayout.mode == it }
    FlixDialog(
        onDismiss = { FlixLayout.choose(FlixLayout.mode); onDone() },
        title = "Choose a layout",
        subtitle = (FlixLayout.detected?.let { "This looks like a TV (${it.label})." } ?: "This looks like a phone or tablet.") +
            " You can change it later in Settings, Appearance."
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            DialogOption(
                "Mobile", sel(LayoutMode.MOBILE), { pick(LayoutMode.MOBILE) }, Modifier.focusRequester(mobileFocus),
                subtitle = "Touch controls and a bottom bar" + if (!detectedTv) ". Detected" else "", icon = Ti.DeviceMobile
            )
            DialogOption(
                "TV", sel(LayoutMode.TV), { pick(LayoutMode.TV) }, Modifier.focusRequester(tvFocus),
                subtitle = "Remote control and a side menu" + if (detectedTv) ". Detected" else "", icon = Ti.DeviceTv
            )
            DialogOption(
                "Automatic", sel(LayoutMode.AUTO), { pick(LayoutMode.AUTO) },
                subtitle = "Uses ${if (detectedTv) "TV" else "Mobile"} on this device", icon = Ti.Adjustments
            )
        }
    }
    // Remotes have no touch: start on the detected option so OK confirms it.
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { (if (detectedTv) tvFocus else mobileFocus).requestFocus() }
    }
}

/** Settings row: Auto / Phone / TV. A glass drop-down on touch; chips on TV, where a remote has no finger to drop it from. */
@Composable
fun LayoutModeChips(modifier: Modifier = Modifier) {
    val autoLabel = "Auto (${if (FlixLayout.detectedTv) "TV" else "Phone"})"
    fun label(m: LayoutMode) = if (m == LayoutMode.AUTO) autoLabel else m.label
    if (FlixLayout.isTv) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LayoutMode.entries.forEach { m -> FlixChip(label(m), FlixLayout.mode == m, { FlixLayout.choose(m) }, Modifier.weight(1f)) }
        }
        return
    }
    val icons = mapOf(LayoutMode.AUTO to Ti.Adjustments, LayoutMode.MOBILE to Ti.DeviceMobile, LayoutMode.TV to Ti.DeviceTv)
    DropdownField(
        label(FlixLayout.mode),
        DropMenu("Interface", LayoutMode.entries.map { m -> DropItem(label(m), icons[m], FlixLayout.mode == m) { FlixLayout.choose(m) } }),
        modifier, icon = icons[FlixLayout.mode]
    )
}

// ───────────────────────────── D-pad focus between screen layers ─────────────────────────────

/**
 * Which layer currently owns the remote. Every active [tvLayer] / [tvOverlay] registers its requester here (newest
 * last), and [MainActivity] hands a D-pad press to the top one whenever nothing in the window holds focus — e.g.
 * right after the focused item was removed (a hero page changed, a dialog closed, a row reloaded). Without this a
 * press with no focused item lands on whatever Compose finds first, usually a covered layer that refuses it, and
 * the app looks frozen to the remote.
 */
object TvFocus {
    private val layers = ArrayList<FocusRequester>()
    /** True while any composable in the main window holds focus (set from the app's root). */
    @Volatile var hasFocus: Boolean = false

    internal fun push(fr: FocusRequester) { layers.remove(fr); layers.add(fr) }
    internal fun remove(fr: FocusRequester) { layers.remove(fr) }

    /** Moves focus into the top layer; false when no layer is registered. */
    fun rescue(): Boolean {
        for (i in layers.indices.reversed()) {
            if (runCatching { layers[i].requestFocus() }.isSuccess) return true
        }
        return false
    }
}

/** Keeps asking for focus until something inside the layer holds it (content often arrives after the layer). */
@Composable
private fun TvFocusClaim(fr: FocusRequester, active: Boolean, inside: androidx.compose.runtime.State<Boolean>, firstDelay: Long) {
    androidx.compose.runtime.DisposableEffect(fr, active) {
        if (active) TvFocus.push(fr)
        onDispose { TvFocus.remove(fr) }
    }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        delay(firstDelay)
        var tries = 0
        while (!inside.value && tries < 30) {
            runCatching { fr.requestFocus() }
            tries++
            delay(150)
        }
    }
}

/**
 * One screen layer (the tabs, a detail page, the watch page) on TV. Focus search in Compose ignores what is
 * drawn on top, so a covered layer must refuse focus ([block]) or the remote would wander into screens hidden
 * underneath. When the layer becomes the top one again, focus jumps back in, to the item last focused there.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Modifier.tvLayer(active: Boolean, block: Boolean = true): Modifier {
    if (!FlixLayout.isTv) return this
    val fr = remember { FocusRequester() }
    val inside = remember { mutableStateOf(false) }
    TvFocusClaim(fr, active, inside, 260)
    return this
        .onFocusChanged { inside.value = it.hasFocus }
        .focusRequester(fr)
        .focusProperties { onEnter = { if (block && !active) cancelFocusChange() } }
        .focusGroup()
        .focusRestorer()
}

/**
 * A full-screen layer drawn over everything ("Who's watching?", the first-launch tutorial). On TV it takes focus as
 * soon as it appears and never lets the remote slip out to the screens underneath.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Modifier.tvOverlay(): Modifier {
    if (!FlixLayout.isTv) return this
    val fr = remember { FocusRequester() }
    val inside = remember { mutableStateOf(false) }
    TvFocusClaim(fr, true, inside, 120)
    return this
        .onFocusChanged { inside.value = it.hasFocus }
        .focusRequester(fr)
        .focusProperties { onExit = { cancelFocusChange() } }
        .focusGroup()
        .focusRestorer()
}

/**
 * TV: the element focus should land on when its screen first opens (the Play button on a details page), instead of
 * the top-left Back arrow. Tried once per screen, with a few retries while the screen's content is still loading.
 */
@Composable
fun Modifier.tvInitialFocus(): Modifier {
    if (!FlixLayout.isTv) return this
    val fr = remember { FocusRequester() }
    val active = LocalRouteActive.current
    var done by remember { mutableStateOf(false) }
    val focused = remember { mutableStateOf(false) }
    LaunchedEffect(active, done) {
        if (!active || done) return@LaunchedEffect
        delay(420)
        repeat(16) {
            if (focused.value) { done = true; return@LaunchedEffect }
            runCatching { fr.requestFocus() }
            delay(150)
        }
        done = true
    }
    return this.onFocusChanged { focused.value = it.hasFocus }.focusRequester(fr)
}

/** D-pad / OK keys that should always reach a focused item on TV. */
fun isRemoteNavKey(keyCode: Int): Boolean = when (keyCode) {
    android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN,
    android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_A -> true
    else -> false
}
