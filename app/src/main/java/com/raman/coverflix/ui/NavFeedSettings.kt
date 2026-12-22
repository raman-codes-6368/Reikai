package com.raman.coverflix.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.NAV_ALL
import com.raman.coverflix.data.NAV_SETTINGS

// ───────────────────────────── Navigation bar ─────────────────────────────

/** Bottom bar style (stacked or floating glass) plus which tabs show and in what order. */
@Composable
internal fun NavigationSettingsPage(data: AppData, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shown = data.navTabs.toList()
    val hidden = NAV_ALL.filter { it !in shown }
    PageScaffold("Navigation bar", "Style, tabs and order", onBack) {
        item {
            SectionHeader("Style", Modifier.padding(start = 4.dp, bottom = 12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NavStyleCard("Stacked", "Docked to the bottom", false, data.navStyle != "floating", Modifier.weight(1f)) { data.updateNavStyle("stacked") }
                NavStyleCard("Floating", "Glass pill over the page", true, data.navStyle == "floating", Modifier.weight(1f)) { data.updateNavStyle("floating") }
            }
        }
        item {
            SectionHeader("Tabs", Modifier.padding(start = 4.dp, bottom = 4.dp))
            Text(
                "Switch tabs off to remove them from the bar and use the arrows to reorder. Settings always stays, and at least two tabs remain.",
                Modifier.padding(start = 4.dp, bottom = 12.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
            Column(Modifier.fillMaxWidth().flixCard()) {
                shown.forEachIndexed { i, id ->
                    NavTabRow(
                        id, on = true, locked = id == NAV_SETTINGS || shown.size <= 2,
                        canUp = i > 0, canDown = i < shown.lastIndex,
                        onUp = { data.updateNavTabs(shown.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) },
                        onDown = { data.updateNavTabs(shown.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) },
                        onToggle = { data.updateNavTabs(shown - id) }
                    )
                }
                hidden.forEach { id ->
                    NavTabRow(id, on = false, locked = false, canUp = false, canDown = false, onUp = {}, onDown = {}, onToggle = { data.updateNavTabs(shown + id) })
                }
            }
        }
        item {
            BouncyButton("Reset to default", null, { data.updateNavTabs(NAV_ALL); data.updateNavStyle("stacked") }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
private fun NavStyleCard(title: String, subtitle: String, floating: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(cs.surfaceContainer)
            .border(if (selected) 2.dp else 0.75.dp, if (selected) cs.primary else Color.White.copy(alpha = 0.10f), shape)
            .bounceClick(onClick).padding(12.dp)
    ) {
        // Tiny preview of the bar.
        Box(Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(12.dp)).background(cs.background)) {
            if (floating) Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp, start = 12.dp, end = 12.dp).fillMaxWidth().height(26.dp)
                    .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50)),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
            ) { repeat(4) { Box(Modifier.size(7.dp).clip(CircleShape).background(if (it == 1) cs.primary else Color.White.copy(alpha = 0.55f))) } }
            else Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).background(cs.surfaceContainerHigh),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
            ) { repeat(4) { Box(Modifier.size(7.dp).clip(CircleShape).background(if (it == 1) cs.primary else Color.White.copy(alpha = 0.55f))) } }
        }
        Text(title, Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun NavTabRow(
    id: Int, on: Boolean, locked: Boolean, canUp: Boolean, canDown: Boolean,
    onUp: () -> Unit, onDown: () -> Unit, onToggle: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tab = NavTabs[id]
    val fg = if (on) cs.onSurface else cs.onSurface.copy(alpha = 0.5f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (on) tab.iconSolid else tab.icon, null, Modifier.size(22.dp), tint = fg)
        Text(tab.label, Modifier.weight(1f).padding(start = 14.dp), color = fg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        if (on) {
            MoveButton(Ti.ChevronUp, canUp, onUp)
            MoveButton(Ti.ChevronDown, canDown, onDown)
            Box(Modifier.width(10.dp))
        }
        // The Settings tab (and the last two tabs) can't be switched off; the label keeps the rows aligned.
        if (locked && on) Text("Required", Modifier.width(60.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        else FlixToggle(on, { onToggle() })
    }
}

@Composable
private fun MoveButton(icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.padding(horizontal = 2.dp).size(34.dp).clip(CircleShape).background(cs.surfaceContainerHigh)
            .then(if (enabled) Modifier.bounceClick(onClick) else Modifier),
        Alignment.Center
    ) { Icon(icon, null, Modifier.size(18.dp), tint = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.25f)) }
}

// ───────────────────────────── Home feed ─────────────────────────────

/**
 * Catalogues: choose which rows the Movies and Anime pages show and in what order. Hidden catalogues are not even
 * loaded, so a lean feed is also a lighter, smoother one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FeedSettingsPage(data: AppData, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var feed by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("m") }
    val names = remember(feed, data.addons.size) { if (feed == "m") data.movieCatalogNames() else data.animeCatalogNames() }
    val ordered = data.feedOrdered(feed, names)
    val sections = if (feed == "m") listOf(
        "@continue" to "Continue watching", "@languages" to "Browse by language", "@genres" to "Browse by genre"
    ) else listOf(
        "@continue" to "Continue watching", "@planning" to "Plan to watch lists", "@schedule" to "Airing schedule banner", "@genres" to "Browse by genre"
    )
    PageScaffold("Home feed", "Choose and order your catalogues", onBack) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlixChip("Movies & series", feed == "m", { feed = "m" })
                FlixChip("Anime", feed == "a", { feed = "a" })
            }
        }
        item {
            SectionHeader("On this page", Modifier.padding(start = 4.dp, bottom = 12.dp))
            Column(Modifier.fillMaxWidth().flixCard()) {
                sections.forEach { (key, label) ->
                    FeedRow(label, data.feedShows(feed, key), movable = false, onUp = {}, onDown = {}) { data.setFeedShown(feed, key, it) }
                }
            }
        }
        item {
            SectionHeader("Catalogues", Modifier.padding(start = 4.dp, bottom = 4.dp))
            Text(
                "Switch a catalogue off to hide it and skip loading it. Use the arrows to move it.",
                Modifier.padding(start = 4.dp, bottom = 12.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
            Column(Modifier.fillMaxWidth().flixCard()) {
                ordered.forEachIndexed { i, name ->
                    FeedRow(
                        name, data.feedShows(feed, name), movable = true,
                        onUp = { if (i > 0) data.setFeedOrder(feed, ordered.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) },
                        onDown = { if (i < ordered.lastIndex) data.setFeedOrder(feed, ordered.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) },
                        canUp = i > 0, canDown = i < ordered.lastIndex
                    ) { data.setFeedShown(feed, name, it) }
                }
            }
        }
        item {
            BouncyButton("Reset to default", null, { data.resetFeed(feed) }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
private fun FeedRow(
    label: String, on: Boolean, movable: Boolean,
    onUp: () -> Unit, onDown: () -> Unit, canUp: Boolean = false, canDown: Boolean = false, onToggle: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, Modifier.weight(1f).padding(end = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (on) cs.onSurface else cs.onSurface.copy(alpha = 0.5f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium
        )
        if (movable) {
            MoveButton(Ti.ChevronUp, canUp, onUp)
            MoveButton(Ti.ChevronDown, canDown, onDown)
            Box(Modifier.width(10.dp))
        }
        FlixToggle(on, onToggle)
    }
}
