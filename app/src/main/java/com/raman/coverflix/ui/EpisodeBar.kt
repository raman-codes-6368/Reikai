package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

private const val EPISODE_BLOCK = 100

/** What the viewer asked of one episode list: search text, order, range and filler. */
@Stable
class EpisodeFilter(startBlock: Int = 0) {
    var query by mutableStateOf("")
    var newestFirst by mutableStateOf(false)
    var block by mutableIntStateOf(startBlock)
    var hideFiller by mutableStateOf(false)
}

/** A filter that starts fresh per list ([key]), opened on the range holding [startIndex]. */
@Composable
fun rememberEpisodeFilter(key: Any?, startIndex: Int = 0): EpisodeFilter =
    remember(key) { EpisodeFilter((startIndex / EPISODE_BLOCK).coerceAtLeast(0)) }

/** The episodes to show, plus the labels of the ranges (empty while searching or when there is only one). */
class EpisodeView<T>(val shown: List<T>, val ranges: List<String>, val block: Int)

/**
 * Searching looks through every range: episodes whose number starts with the text come first, then name matches.
 * Without a search the list is cut into ranges of [EPISODE_BLOCK].
 */
fun <T> EpisodeFilter.arrange(all: List<T>, number: (T) -> Int, name: (T) -> String?, filler: (T) -> Boolean = { false }): EpisodeView<T> {
    val kept = if (hideFiller) all.filterNot(filler) else all
    val ordered = if (newestFirst) kept.asReversed() else kept
    val q = query.trim()
    if (q.isNotEmpty()) {
        val (byNumber, rest) = ordered.partition { number(it).toString().startsWith(q) }
        return EpisodeView((byNumber + rest.filter { name(it)?.contains(q, true) == true }).take(EPISODE_BLOCK), emptyList(), 0)
    }
    val blocks = ordered.chunked(EPISODE_BLOCK)
    val at = block.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
    val ranges = if (blocks.size > 1) blocks.map { "${number(it.first())} – ${number(it.last())}" } else emptyList()
    return EpisodeView(blocks.getOrNull(at).orEmpty(), ranges, at)
}

/** Search field and layout switch, with the range, order and filler pills underneath. */
@Composable
fun EpisodeBar(
    filter: EpisodeFilter, view: EpisodeView<*>, compact: Boolean, onCompact: (Boolean) -> Unit,
    modifier: Modifier = Modifier, hasFiller: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val menu = LocalDropMenu.current
    val field = cs.surfaceContainerHigh
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50)).background(field)
                    .border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), RoundedCornerShape(50)).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ti.Search, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                Box(Modifier.weight(1f).padding(start = 10.dp), Alignment.CenterStart) {
                    if (filter.query.isEmpty()) Text("Search number or title", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    BasicTextField(
                        filter.query, { filter.query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
                        cursorBrush = SolidColor(cs.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })
                    )
                }
                if (filter.query.isNotEmpty()) Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable { filter.query = ""; focus.clearFocus() }, Alignment.Center
                ) { Icon(Ti.X, "Clear search", Modifier.size(18.dp), tint = cs.onSurfaceVariant) }
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(field)
                    .border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), CircleShape).bounceClick { onCompact(!compact) },
                Alignment.Center
            ) { Icon(if (compact) Ti.LayoutList else Ti.LayoutGrid, if (compact) "List view" else "Grid view", Modifier.size(20.dp), tint = cs.onSurface) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (view.ranges.isNotEmpty()) BarPill(view.ranges[view.block], Ti.ChevronDown) {
                // A remote has no finger to drop a menu from: TV steps through the ranges instead.
                if (FlixLayout.isTv) filter.block = (view.block + 1) % view.ranges.size
                else menu(DropMenu("Episodes", view.ranges.mapIndexed { i, label ->
                    DropItem(label, null, i == view.block) { filter.block = i }
                }))
            }
            BarPill(if (filter.newestFirst) "Newest first" else "Oldest first") {
                filter.newestFirst = !filter.newestFirst; filter.block = 0
            }
            if (hasFiller) BarPill("Hide filler", on = filter.hideFiller) {
                filter.hideFiller = !filter.hideFiller; filter.block = 0
            }
        }
    }
}

@Composable
private fun BarPill(text: String, trailing: ImageVector? = null, on: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.height(38.dp).clip(shape).background(if (on) cs.primary else cs.surfaceContainerHigh)
            .border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), shape).bounceClick(onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val fg = if (on) cs.onPrimary else cs.onSurface
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (trailing != null) Icon(trailing, null, Modifier.padding(start = 6.dp).size(16.dp), tint = fg)
    }
}
