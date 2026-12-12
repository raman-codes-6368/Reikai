package com.raman.coverflix.ui

import android.content.Context
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.raman.coverflix.R
import kotlin.math.roundToInt

private val SubColors = listOf(
    0xFFFFFFFF.toInt(), 0xFFFFE066.toInt(), 0xFF7FE9FF.toInt(), 0xFF9BF59B.toInt(), 0xFFFF9AD5.toInt(), 0xFFFFB454.toInt()
)
private val SubBackColors = listOf(
    0xFF000000.toInt(), 0xFF3A3A42.toInt(), 0xFF0B1F4D.toInt(), 0xFF3B0D2E.toInt(), 0xFF06351F.toInt(), 0xFFFFFFFF.toInt()
)
private val SubFonts = listOf("Default", "Serif", "Mono", "Casual", "Condensed", "Jakarta", "Rounded", "JetBrains")

internal fun subTypeface(context: Context): Typeface {
    fun res(id: Int) = runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: Typeface.DEFAULT
    val base = when (PlayerPrefs.subFont) {
        1 -> Typeface.SERIF
        2 -> Typeface.MONOSPACE
        3 -> Typeface.create("casual", Typeface.NORMAL)
        4 -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        5 -> res(R.font.plus_jakarta_sans_medium)
        6 -> res(R.font.google_sans_flex_rounded_medium)
        7 -> res(R.font.jetbrains_sans_regular)
        else -> Typeface.DEFAULT
    }
    return Typeface.create(base, if (PlayerPrefs.subBold) Typeface.BOLD else Typeface.NORMAL)
}

internal fun withAlpha(color: Int, alpha: Float): Int =
    (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24)

/** The sample line, drawn with the viewer's current subtitle look. */
@Composable
private fun SubtitlePreview() {
    val p = PlayerPrefs
    val context = LocalContext.current
    val family = remember(p.subFont, p.subBold) { FontFamily(subTypeface(context)) }
    Box(
        Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF5A6B8C), Color(0xFF11131A)))),
        Alignment.BottomCenter
    ) {
        val edge = Color(p.subEdgeColor)
        val shadow = when (p.subEdge) {
            1 -> Shadow(edge, Offset(0f, 0f), 6f)
            2 -> Shadow(edge, Offset(3f, 3f), 5f)
            3 -> Shadow(edge, Offset(-2f, -2f), 2f)
            else -> null
        }
        Text(
            "Subtitles will look like this",
            Modifier.padding(bottom = (10f + p.subPos * 180f).dp)
                .background(Color(withAlpha(p.subBgColor, p.subBgAlpha)), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color(withAlpha(p.subColor, p.subTextAlpha)),
            fontSize = (p.subtitleSize / 0.0533f * 15f).sp,
            style = TextStyle(shadow = shadow, fontFamily = family)
        )
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontWeight = FontWeight.Bold)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(choices: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { (v, label) -> FlixChip(label, v == selected, { onPick(v) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(colors: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        colors.forEach { c ->
            val on = c == selected
            Box(
                Modifier.size(40.dp).bounceClick { onPick(c) }.clip(CircleShape).background(Color(c))
                    .border(
                        if (on) 3.dp else 1.dp,
                        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape
                    )
            )
        }
    }
}

@Composable
private fun Level(label: String, percent: Float, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${(percent * 100).roundToInt()}%", fontWeight = FontWeight.Bold)
        }
        Slider(value.coerceIn(range.start, range.endInclusive), onChange, valueRange = range)
    }
}

/** The subtitle settings page is the same editor the player's panel shows. */
internal fun androidx.compose.foundation.lazy.LazyListScope.subtitleSettingsItems() {
    item { SubtitleStyleControls() }
}

/** Everything about the subtitle look, with a live preview. Changes are saved at once. */
@Composable
internal fun SubtitleStyleControls() {
    val p = PlayerPrefs
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubtitlePreview()
        Group("Text") {
            Chips(SubFonts.indices.map { it to SubFonts[it] }, p.subFont) { p.updateSubFont(it) }
            Chips(listOf(false to "Regular", true to "Bold"), p.subBold) { p.updateSubBold(it) }
            Level("Size", p.subtitleSize / 0.0533f, p.subtitleSize, 0.03f..0.11f) { p.updateSubtitleSize(it) }
            Swatches(SubColors, p.subColor) { p.updateSubColor(it) }
            Level("Text opacity", p.subTextAlpha, p.subTextAlpha, 0.2f..1f) { p.updateSubTextAlpha(it) }
        }
        Group("Background") {
            Level("Opacity", p.subBgAlpha, p.subBgAlpha, 0f..1f) { p.updateSubBgAlpha(it) }
            Swatches(SubBackColors, p.subBgColor) { p.updateSubBgColor(it); if (p.subBgAlpha == 0f) p.updateSubBgAlpha(0.6f) }
        }
        Group("Edge") {
            Chips(listOf(0 to "None", 1 to "Outline", 2 to "Shadow", 3 to "Raised"), p.subEdge) { p.updateSubEdge(it) }
            Swatches(SubBackColors, p.subEdgeColor) { p.updateSubEdgeColor(it) }
        }
        Group("Position") { Level("Height from bottom", p.subPos, p.subPos, 0f..0.4f) { p.updateSubPos(it) } }
        FlixChip("Reset to default", false, { p.resetSubtitleStyle() }, Modifier.fillMaxWidth())
    }
}