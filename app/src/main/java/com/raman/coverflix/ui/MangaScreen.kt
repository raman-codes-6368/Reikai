package com.raman.coverflix.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.manga.*
import kotlinx.coroutines.launch

private val sections = listOf("Library", "Updates", "History", "Downloads")

/** The Manga tab. */
@Composable
fun MangaScreen(data: AppData, gridState: LazyGridState, open: (MangaRoute) -> Unit, onSources: () -> Unit) {
    val ctx = LocalContext.current
    MangaPrefs.init(ctx)
    MangaRepos.init(ctx)
    val profile = data.activeProfileId
    LaunchedEffect(profile) {
        MangaStore.load(ctx, profile)
        MangaDownloads.load(ctx)
        MangaHost.get(ctx).ensureLoaded()
    }
    var section by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        FlixTopBar("Manga", 1f) {
            GlassIconButton(Ti.Search, "Search manga", { open(MangaRoute.Search()) }, solid = 1f)
        }
        ChipScroller { sections.forEachIndexed { i, s -> FlixChip(s, section == i, { section = i }) } }
        if (MangaStore.loadedProfile != profile) Loading()
        else when (section) {
            0 -> LibraryGrid(gridState, open, onSources)
            1 -> UpdatesList(open)
            2 -> HistoryList(open)
            else -> DownloadsList()
        }
    }
}

private fun filtered(list: List<Manga>): List<Manga> {
    fun pass(f: TriFilter, v: Boolean) = f == TriFilter.OFF || (f == TriFilter.YES) == v
    val out = list.filter { m ->
        pass(MangaPrefs.filterDownloaded, MangaDownloads.count(m.key) > 0) &&
            pass(MangaPrefs.filterUnread, m.unread > 0) &&
            pass(MangaPrefs.filterStarted, m.started) &&
            pass(MangaPrefs.filterBookmarked, m.chapters.any { it.bookmark }) &&
            pass(MangaPrefs.filterCompleted, m.status == eu.kanade.tachiyomi.source.model.SManga.COMPLETED)
    }
    val sorted = when (MangaPrefs.sort) {
        LibrarySort.TITLE -> out.sortedBy { it.title.lowercase() }
        LibrarySort.LAST_READ -> out.sortedBy { it.lastRead }
        LibrarySort.LAST_UPDATE -> out.sortedBy { it.updatedAt }
        LibrarySort.UNREAD -> out.sortedBy { it.unread }
        LibrarySort.TOTAL -> out.sortedBy { it.chapters.size }
        LibrarySort.ADDED -> out.sortedBy { it.addedAt }
    }
    return if (MangaPrefs.sortAscending) sorted else sorted.reversed()
}

@Composable
private fun LibraryGrid(state: LazyGridState, open: (MangaRoute) -> Unit, onBrowse: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var category by rememberSaveable { mutableIntStateOf(-1) }
    var query by rememberSaveable { mutableStateOf("") }
    var options by remember { mutableStateOf(false) }
    val all = MangaStore.library
    val shown = filtered(all)
        .filter { category == -1 || (category == 0 && it.categories.isEmpty()) || category in it.categories }
        .filter { m -> query.isBlank() || m.title.contains(query, true) || m.author.orEmpty().contains(query, true) || m.genres.any { it.equals(query, true) } }
    val resume = all.filter { it.lastRead > 0 && it.nextUnread() != null }.maxByOrNull { it.lastRead }
    val list = MangaPrefs.display == LibraryDisplay.LIST

    LazyVerticalGrid(
        if (list) androidx.compose.foundation.lazy.grid.GridCells.Fixed(1) else mangaGrid(),
        Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogSearchField(query, { query = it }, "Search your library", Modifier.weight(1f))
                    GlassIconButton(Ti.Category, "Sort and filter", { options = true }, solid = 1f)
                    GlassIconButton(Ti.Refresh, "Update library", {
                        scope.launch { MangaStore.updateLibrary(ctx, category.takeIf { it > 0 }) }
                    }, solid = 1f)
                }
                MangaStore.updating?.let { Text("Updating $it", color = MaterialTheme.colorScheme.primary, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                if (MangaStore.updating == null && MangaStore.updateErrors > 0)
                    Text("${MangaStore.updateErrors} titles couldn’t be updated", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                if (MangaStore.categories.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlixChip("All (${all.size})", category == -1, { category = -1 })
                    if (all.any { it.categories.isEmpty() }) FlixChip("Default", category == 0, { category = 0 })
                    MangaStore.categories.forEach { c -> FlixChip("${c.name} (${all.count { c.id in it.categories }})", category == c.id, { category = c.id }) }
                }
                if (MangaPrefs.showContinue && resume != null && query.isBlank()) {
                    val next = resume.nextUnread()!!
                    Row(
                        Modifier.fillMaxWidth().bounceClick { open(MangaRoute.Reader(resume.key, next.url)) }.flixCard().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MangaCover(resume.thumbnail, resume.sourceId, resume.title, Modifier.size(52.dp, 76.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text("Continue reading", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(resume.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                            Text(next.name, maxLines = 1, color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.material3.Icon(Ti.Play, "Resume", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Note("Your library is empty. Add an extension repository, install a source, then save titles here.")
                BouncyButton("Browse sources", Ti.Search, onBrowse)
            }
        }
        items(shown, key = { it.key }) { m ->
            val badges = listOfNotNull(
                m.unread.takeIf { MangaPrefs.unreadBadge && it > 0 }?.toString(),
                MangaDownloads.count(m.key).takeIf { MangaPrefs.downloadBadge && it > 0 }?.let { "↓$it" }
            ).joinToString("  ").ifBlank { null }
            if (list) MangaRow(m, m.title, if (badges == null) m.statusLabel else "${m.statusLabel} · $badges") { open(MangaRoute.Details(m.key)) }
            else MangaTile(m.title, m.thumbnail, m.sourceId, badges, MangaPrefs.display == LibraryDisplay.COMPACT, { open(MangaRoute.Details(m.key)) })
        }
    }
    if (options) LibraryOptionsDialog { options = false }
}

@Composable
fun MangaRow(m: Manga, title: String, subtitle: String, trailing: @Composable () -> Unit = {}, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().bounceClick(onClick).flixCard().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MangaCover(m.thumbnail, m.sourceId, m.title, Modifier.size(44.dp, 64.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
            Text(subtitle, maxLines = 2, color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

@Composable
private fun PaddedList(content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, top = 6.dp, bottom = 150.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp), content = content
)

private fun day(t: Long): String = android.text.format.DateUtils.getRelativeTimeSpanString(
    t, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS
).toString()

@Composable
private fun UpdatesList(open: (MangaRoute) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val updates = MangaStore.library.flatMap { m -> m.chapters.filter { it.fetchedAt > 0 }.map { m to it } }
        .sortedByDescending { it.second.fetchedAt }.take(200)
    PaddedList {
        item { BouncyButton(MangaStore.updating?.let { "Updating $it" } ?: "Check for new chapters", Ti.Refresh, { scope.launch { MangaStore.updateLibrary(ctx) } }, Modifier.fillMaxWidth()) }
        if (updates.isEmpty()) item { Note("No new chapters yet.") }
        items(updates, key = { it.first.key + it.second.url }) { (m, c) ->
            MangaRow(m, m.title, "${c.name} · ${day(c.fetchedAt)}${if (c.read) " · Read" else ""}", trailing = {
                if (!MangaDownloads.isDownloaded(m.key, c.url)) GlassIconButton(Ti.Download, "Download", { MangaDownloads.enqueue(ctx, m.key, listOf(c)) }, solid = 1f)
            }) { open(MangaRoute.Reader(m.key, c.url)) }
        }
    }
}

@Composable
private fun HistoryList(open: (MangaRoute) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val history = MangaStore.manga.values.filter { it.lastRead > 0 }.sortedByDescending { it.lastRead }
    PaddedList {
        if (MangaPrefs.incognito) item { InfoCard("Incognito mode is on: reading is not recorded.") }
        if (history.isEmpty()) item { Note("Nothing read yet.") }
        else item { FlixChip("Clear history", false, { confirm = true }) }
        items(history, key = { it.key }) { m ->
            val c = m.chapters.maxBy { it.readAt }
            MangaRow(m, m.title, "${c.name} · page ${c.lastPage + 1} · ${day(c.readAt)}", trailing = {
                GlassIconButton(Ti.Trash, "Remove from history", { MangaStore.removeHistory(m.key) }, solid = 1f)
            }) { open(MangaRoute.Reader(m.key, c.url)) }
        }
    }
    if (confirm) FlixDialog({ confirm = false }, title = "Clear reading history?", actions = {
        DialogButton("Cancel", { confirm = false })
        DialogButton("Clear", { MangaStore.clearHistory(); confirm = false }, primary = true, danger = true)
    })
}

@Composable
private fun DownloadsList() {
    val ctx = LocalContext.current
    PaddedList {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (MangaDownloads.paused) FlixChip("Resume", true, { MangaDownloads.resume(ctx) })
                else if (MangaDownloads.queue.isNotEmpty()) FlixChip("Pause", false, { MangaDownloads.pause() })
                if (MangaDownloads.queue.isNotEmpty()) FlixChip("Cancel all", false, { MangaDownloads.cancelAll() })
            }
        }
        MangaDownloads.error?.let { e -> item { InfoCard(e) } }
        if (MangaDownloads.queue.isEmpty()) item { Note("The download queue is empty. Downloaded chapters open offline from each title.") }
        items(MangaDownloads.queue.toList(), key = { it.mangaKey + it.chapterUrl }) { item ->
            val m = MangaStore.manga[item.mangaKey] ?: return@items
            val active = MangaDownloads.queue.firstOrNull() == item && !MangaDownloads.paused
            MangaRow(m, item.title, item.chapter + if (active) " · ${(MangaDownloads.progress * 100).toInt()}%" else " · Queued", trailing = {
                GlassIconButton(Ti.Trash, "Cancel", { MangaDownloads.cancel(ctx, item) }, solid = 1f)
            }) {}
        }
    }
}

@Composable
private fun LibraryOptionsDialog(onDismiss: () -> Unit) {
    FlixDialog(onDismiss, title = "Sort & filter", actions = { DialogButton("Done", onDismiss, primary = true) }) {
        DialogSection("Sort by", first = true)
        LibrarySort.entries.forEach { s ->
            val selected = MangaPrefs.sort == s
            DialogOption(s.label, selected, {
                if (selected) MangaPrefs.sortAscending = !MangaPrefs.sortAscending else MangaPrefs.sort = s
            }, subtitle = if (selected) (if (MangaPrefs.sortAscending) "Ascending · tap to reverse" else "Descending · tap to reverse") else null)
        }
        DialogSection("Filters")
        TriRow("Downloaded", MangaPrefs.filterDownloaded) { MangaPrefs.filterDownloaded = it }
        TriRow("Unread", MangaPrefs.filterUnread) { MangaPrefs.filterUnread = it }
        TriRow("Started", MangaPrefs.filterStarted) { MangaPrefs.filterStarted = it }
        TriRow("Bookmarked", MangaPrefs.filterBookmarked) { MangaPrefs.filterBookmarked = it }
        TriRow("Completed", MangaPrefs.filterCompleted) { MangaPrefs.filterCompleted = it }
    }
}

@Composable
fun TriRow(label: String, value: TriFilter, onChange: (TriFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        FlixChip(value.label, value != TriFilter.OFF, { onChange(TriFilter.entries[(value.ordinal + 1) % 3]) })
    }
}
