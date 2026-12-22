package com.raman.coverflix.ui

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raman.coverflix.manga.*
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaDetailScreen(key: String, open: (MangaRoute) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val m = MangaStore.manga[key]
    if (m == null) {
        Column { MangaHeader("Manga", null, onBack); Loading() }
        return
    }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected.clear() }

    fun refresh() {
        if (loading) return
        loading = true; error = null
        scope.launch {
            try {
                MangaStore.refresh(ctx, key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(key) { if (!m.initialized) refresh() }
    // Details from the web (AniList, then MyAnimeList, then Kitsu): fills what the source leaves out.
    var meta by remember(key) { mutableStateOf(com.raman.coverflix.data.MangaMeta.cached(m.title)) }
    LaunchedEffect(key, m.title) {
        if (meta == null) meta = com.raman.coverflix.data.MangaMeta.lookup(m.title)
    }

    val visible = m.chapters.filter { c ->
        fun pass(f: Int, v: Boolean) = f == 0 || (f == 1) == v
        pass(m.filterUnread, !c.read) && pass(m.filterBookmark, c.bookmark) &&
            pass(m.filterDownload, MangaDownloads.isDownloaded(key, c.url)) && c.scanlator !in m.excludedScanlators
    }.let { list ->
        // Sources list newest first; ascending display flips that.
        val base = when (m.chapterSort) {
            1 -> list.sortedByDescending { it.number }
            2 -> list.sortedByDescending { it.dateUpload }
            else -> list
        }
        if (MangaPrefs.chaptersDescending) base else base.reversed()
    }
    val source = MangaHost.get(ctx).ref(m.sourceId)?.source
    val webUrl = remember(source, key) { runCatching { (source as? HttpSource)?.getMangaUrl(m.toSManga()) }.getOrNull() }
    val next = m.nextUnread()

    BlurHeaderScaffold(header = {
        MangaHeader(if (selected.isEmpty()) "" else "${selected.size} selected", null, if (selected.isEmpty()) onBack else ({ selected.clear() })) {
            if (selected.isEmpty()) {
                GlassIconButton(Ti.Refresh, "Refresh", { refresh() }, solid = 1f)
                if (webUrl != null) {
                    GlassIconButton(Ti.ExternalLink, "Open in WebView", {
                    val source = com.raman.coverflix.manga.MangaHost.get(ctx).ref(m.sourceId)?.source
                    val agent = (source as? eu.kanade.tachiyomi.source.online.HttpSource)?.headers?.get("User-Agent")
                    MangaWebViewActivity.open(ctx, webUrl, agent)
                }, solid = 1f)
                    GlassIconButton(Ti.Share, "Share", {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, webUrl)
                        runCatching { ctx.startActivity(Intent.createChooser(send, m.title)) }
                    }, solid = 1f)
                }
                if (m.inLibrary) GlassIconButton(Ti.Stack, "Migrate to another source", { open(MangaRoute.Search(m.title, key)) }, solid = 1f)
            } else {
                GlassIconButton(Ti.ListCheck, "Select all", { selected.clear(); selected.addAll(visible.map { it.url }) }, solid = 1f)
            }
        }
    }) { _ ->
        Column(Modifier.fillMaxSize()) {
        FlixLazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = 48.dp)) {
            item {
                Row {
                    MangaCover(m.thumbnail ?: meta?.cover, m.sourceId, m.title, Modifier.size(118.dp, 174.dp))
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(m.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        val who = listOfNotNull(m.author, m.artist).distinct().joinToString(" · ")
                        if (who.isNotBlank()) Text(who, Modifier.padding(top = 4.dp).clickable { open(MangaRoute.Search(m.author ?: who)) }, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                        Text("${m.statusLabel} · ${source?.name ?: "Source not installed"}", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
                        Text("${m.chapters.size} chapters · ${m.unread} unread", color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (next != null) BouncyButton(if (m.started) "Resume" else "Start reading", Ti.Play, { open(MangaRoute.Reader(key, next.url)) }, Modifier.weight(1f))
                    BouncyButton(if (m.inLibrary) "In library" else "Add to library", if (m.inLibrary) Ti.BookmarkFilled else Ti.Bookmark, {
                        val def = MangaPrefs.defaultCategory
                        when {
                            m.inLibrary -> MangaStore.setInLibrary(key, false)
                            MangaStore.categories.isEmpty() || def == 0 -> MangaStore.setInLibrary(key, true)
                            def > 0 -> MangaStore.setInLibrary(key, true, listOf(def))
                            else -> categories = true
                        }
                    }, Modifier.weight(1f), filled = false)
                }
                val shownGenres = m.genres.ifEmpty { meta?.genres.orEmpty() }
                (m.description?.takeIf { it.isNotBlank() } ?: meta?.description?.takeIf { it.isNotBlank() })?.let { d ->
                    androidx.compose.material3.Text(
                        d, Modifier.padding(top = 14.dp).clickable { expanded = !expanded },
                        maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                    )
                }
                meta?.let { info ->
                    Column(Modifier.padding(top = 12.dp).fillMaxWidth().flixCard().padding(14.dp)) {
                        MangaInfoBody(info.copy(genres = emptyList()), showSynopsis = false)
                    }
                }
                if (shownGenres.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 10.dp).bleedHorizontally(FlixDims.screenPad), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = FlixDims.screenPad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shownGenres.distinct()) { g -> FlixChip(g, false, { open(MangaRoute.Search(g)) }) }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (m.inLibrary) FlixChip("Categories", false, { categories = true })
                    FlixChip(if (m.notes.isBlank()) "Add note" else "Edit note", false, { notes = true })
                }
                if (m.notes.isNotBlank()) androidx.compose.material3.Text(m.notes, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.padding(top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("${visible.size} chapters", Modifier.weight(1f))
                    GlassIconButton(Ti.Download, "Download unread", {
                        MangaDownloads.enqueue(ctx, key, visible.filter { !it.read }.sortedBy { it.number })
                    }, solid = 1f)
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(Ti.Filter2, "Sort and filter chapters", { options = true }, solid = 1f)
                }
                if (loading) Loading()
                error?.let { Note(it) }
            }
            items(visible, key = { it.url }) { c ->
                val picked = c.url in selected
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (picked) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                        .combinedClickable(
                            onClick = {
                                if (selected.isEmpty()) open(MangaRoute.Reader(key, c.url))
                                else if (picked) selected.remove(c.url) else selected.add(c.url)
                            },
                            onLongClick = { if (!picked) selected.add(c.url) }
                        ).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(
                            c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                            color = if (c.read) MaterialTheme.colorScheme.mutedText else MaterialTheme.colorScheme.onSurface
                        )
                        val meta = listOfNotNull(
                            c.dateUpload.takeIf { it > 0 }?.let { android.text.format.DateFormat.getMediumDateFormat(ctx).format(java.util.Date(it)) },
                            c.scanlator,
                            c.lastPage.takeIf { it > 0 && !c.read }?.let { "Page ${it + 1}" }
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) androidx.compose.material3.Text(meta, color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    if (c.bookmark) Icon(Ti.BookmarkFilled, "Bookmarked", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    if (MangaDownloads.isDownloaded(key, c.url)) Icon(Ti.Check, "Downloaded", Modifier.padding(start = 8.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (selected.isNotEmpty()) {
            val urls = selected.toSet()
            val chosen = m.chapters.filter { it.url in urls }
            ChipScroller {
                FlixChip("Mark read", false, { MangaStore.setRead(key, urls, true); selected.clear() })
                FlixChip("Mark unread", false, { MangaStore.setRead(key, urls, false); selected.clear() })
                FlixChip("Previous as read", false, {
                    // Everything older than the oldest selected chapter (source order is newest first).
                    val from = m.chapters.indexOfLast { it.url in urls }
                    MangaStore.setRead(key, m.chapters.drop(from + 1).map { it.url }.toSet(), true); selected.clear()
                })
                FlixChip("Bookmark", false, {
                    val on = chosen.any { !it.bookmark }
                    MangaStore.updateChapters(key, urls) { it.copy(bookmark = on) }; selected.clear()
                })
                FlixChip("Download", false, { MangaDownloads.enqueue(ctx, key, chosen.reversed()); selected.clear() })
                FlixChip("Delete download", false, { urls.forEach { MangaDownloads.delete(ctx, key, it) }; selected.clear() })
            }
            Spacer(Modifier.navigationBarsPadding())
        }
        }
    }

    if (categories) CategoryDialog(key) { categories = false }
    if (notes) {
        var text by remember { mutableStateOf(m.notes) }
        FlixDialog({ notes = false }, title = "Note", actions = {
            DialogButton("Cancel", { notes = false })
            DialogButton("Save", { MangaStore.update(key) { it.copy(notes = text) }; notes = false }, primary = true)
        }) { ProfileField(text, { text = it }, "Private note about this title") }
    }
    if (options) FlixDialog({ options = false }, title = "Chapters", actions = { DialogButton("Done", { options = false }, primary = true) }) {
        DialogSection("Sort", first = true)
        listOf("Source order", "Chapter number", "Upload date").forEachIndexed { i, label ->
            DialogOption(label, m.chapterSort == i, { MangaStore.update(key) { it.copy(chapterSort = i) } })
        }
        SwitchRow("Newest first", "", MangaPrefs.chaptersDescending) { MangaPrefs.chaptersDescending = it }
        DialogSection("Filter")
        TriRow("Unread", TriFilter.entries[m.filterUnread]) { v -> MangaStore.update(key) { it.copy(filterUnread = v.ordinal) } }
        TriRow("Bookmarked", TriFilter.entries[m.filterBookmark]) { v -> MangaStore.update(key) { it.copy(filterBookmark = v.ordinal) } }
        TriRow("Downloaded", TriFilter.entries[m.filterDownload]) { v -> MangaStore.update(key) { it.copy(filterDownload = v.ordinal) } }
        val scanlators = m.chapters.mapNotNull { it.scanlator }.distinct().sorted()
        if (scanlators.size > 1) {
            DialogSection("Scanlators")
            scanlators.forEach { s ->
                SwitchRow(s, "", s !in m.excludedScanlators) { on ->
                    MangaStore.update(key) { it.copy(excludedScanlators = if (on) it.excludedScanlators - s else it.excludedScanlators + s) }
                }
            }
        }
    }
}

/** Pick categories; saving also adds the title to the library. */
@Composable
fun CategoryDialog(key: String, onDismiss: () -> Unit) {
    val m = MangaStore.manga[key] ?: return
    val picked = remember { mutableStateListOf<Int>().apply { addAll(m.categories) } }
    var name by remember { mutableStateOf("") }
    FlixDialog(onDismiss, title = "Categories", subtitle = m.title, actions = {
        DialogButton("Cancel", onDismiss)
        DialogButton("Save", {
            if (m.inLibrary) MangaStore.update(key) { it.copy(categories = picked.toList()) }
            else MangaStore.setInLibrary(key, true, picked.toList())
            onDismiss()
        }, primary = true)
    }) {
        MangaStore.categories.forEach { c ->
            SwitchRow(c.name, "", c.id in picked) { on -> if (on) picked.add(c.id) else picked.remove(c.id) }
        }
        ProfileField(name, { name = it }, "New category")
        FlixChip("Create", name.isNotBlank(), { if (name.isNotBlank()) { picked.add(MangaStore.addCategory(name)); name = "" } })
    }
}
