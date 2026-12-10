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
import androidx.compose.material3.Text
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

enum class LayoutMode(val label: String) { AUTO("Auto"), MOBILE("Mobile"), TV("TV") }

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
        get() = if (mode == LayoutMode.AUTO) "Auto · ${if (detectedTv) "TV" else "Mobile"}" else mode.label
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
    FlixDialog(onDismiss = { FlixLayout.choose(FlixLayout.mode); onDone() }) {
        Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Choose your layout", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Text(
                FlixLayout.detected?.let { "Looks like a TV (${it.label}). " } ?: "Looks like a phone or tablet. ",
                Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
            )
            Text(
                "You can change this anytime in Settings → Appearance.",
                color = cs.mutedText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LayoutOption(
                    Ti.DeviceMobile, "Mobile", "Touch, bottom bar", detected = !detectedTv,
                    selected = FlixLayout.chosen && FlixLayout.mode == LayoutMode.MOBILE,
                    modifier = Modifier.weight(1f).focusRequester(mobileFocus)
                ) { pick(LayoutMode.MOBILE) }
                LayoutOption(
                    Ti.DeviceTv, "TV", "Remote, side menu", detected = detectedTv,
                    selected = FlixLayout.chosen && FlixLayout.mode == LayoutMode.TV,
                    modifier = Modifier.weight(1f).focusRequester(tvFocus)
                ) { pick(LayoutMode.TV) }
            }
            Spacer(Modifier.height(12.dp))
            val autoSel = FlixLayout.chosen && FlixLayout.mode == LayoutMode.AUTO
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (autoSel) cs.primary.copy(alpha = 0.14f) else cs.surfaceContainerHighest.copy(alpha = 0.6f))
                    .bounceClick { pick(LayoutMode.AUTO) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ti.Sparkles, null, Modifier.size(20.dp), tint = cs.primary)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Decide automatically", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Uses ${if (detectedTv) "TV" else "Mobile"} on this device",
                        color = cs.mutedText, style = MaterialTheme.typography.bodySmall
                    )
                }
                if (autoSel) Icon(Ti.Check, null, Modifier.size(20.dp), tint = cs.primary)
            }
        }
    }
    // Remotes have no touch: start on the detected option so OK confirms it.
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { (if (detectedTv) tvFocus else mobileFocus).requestFocus() }
    }
}

@Composable
private fun LayoutOption(
    icon: ImageVector, title: String, subtitle: String, detected: Boolean, selected: Boolean,
    modifier: Modifier = Modifier, onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val rim by animateColorAsState(if (selected) cs.primary else Color.White.copy(alpha = 0.10f), label = "layoutRim")
    Column(
        modifier.clip(shape)
            .background(if (selected) cs.primary.copy(alpha = 0.14f) else cs.surfaceContainerHighest.copy(alpha = 0.6f))
            .border(if (selected) 1.5.dp else 0.75.dp, rim, shape)
            .bounceClick(onClick)
            .padding(vertical = 18.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(cs.primary.copy(alpha = 0.14f)),
            Alignment.Center
        ) { Icon(icon, null, Modifier.size(30.dp), tint = cs.primary) }
        Text(title, Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, color = cs.mutedText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        Box(Modifier.padding(top = 8.dp).height(22.dp), Alignment.Center) {
            if (detected) Text(
                "DETECTED",
                Modifier.clip(RoundedCornerShape(50)).background(cs.primary).padding(horizontal = 8.dp, vertical = 2.dp),
                color = cs.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Settings row: Auto / Mobile / TV chips. */
@Composable
fun LayoutModeChips(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LayoutMode.entries.forEach { m ->
            val label = if (m == LayoutMode.AUTO) "Auto (${if (FlixLayout.detectedTv) "TV" else "Mobile"})" else m.label
            FlixChip(label, FlixLayout.mode == m, { FlixLayout.choose(m) }, Modifier.weight(1f))
        }
    }
}

// ───────────────────────────── D-pad focus between screen layers ─────────────────────────────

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
    LaunchedEffect(active) {
        if (active) { delay(260); runCatching { fr.requestFocus() } }
    }
    return this
        .focusRequester(fr)
        .focusProperties { onEnter = { if (block && !active) cancelFocusChange() } }
        .focusGroup()
        .focusRestorer()
}
