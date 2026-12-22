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
import com.raman.coverflix.data.MangaMeta
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import kotlinx.coroutines.launch

private val librarySections = listOf("Library", "Updates", "History", "Downloads")

/**
 * The Manga tab, laid out like Movies and Anime: a hero on top, then shelves (your reading, then trending / popular /
 * top rated from AniList and MyAnimeList), glass top bar with Sources, Library and Search.
 */
@Composable
fun MangaScreen(data: AppData, listState: androidx.compose.foundation.lazy.LazyListState, open: (MangaRoute) -> Unit) {
    val ctx = LocalContext.current
    MangaPrefs.init(ctx)
    MangaRepos.init(ctx)
    val profile = data.activeProfileId
    LaunchedEffect(profile) {
        MangaStore.load(ctx, profile)
        MangaDownloads.load(ctx)
        MangaHost.get(ctx).ensureLoaded()
    }
    LaunchedEffect(Unit) { MangaFeed.load() }
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = searching) { searching = false }
    var info by remember { mutableStateOf<com.raman.coverflix.data.MangaInfo?>(null) }
    val openInfo: (com.raman.coverflix.data.Title) -> Unit = { t -> MangaFeed.find(t.key)?.let { info = it } }

    val shelves = MangaFeed.shelves
    val heroTitles = remember(shelves) { shelves.firstOrNull()?.titles.orEmpty().filter { it.poster != null }.take(8) }
    val pager = androidx.compose.foundation.pager.rememberPagerState(pageCount = { heroTitles.size })
    val library = if (MangaStore.loadedProfile == profile) MangaStore.library else emptyList()
    val resuming = library.filter { it.lastRead > 0 && it.nextUnread() != null }.sortedByDescending { it.lastRead }.take(20)
    val fresh = library.filter { it.unread > 0 }.sortedByDescending { it.updatedAt }.take(20)

    Box(Modifier.fillMaxSize()) {
        HeroFeed(
            listState, "Manga", "Trending, popular & your library", Ti.Book,
            refreshing = MangaFeed.loading && shelves.isNotEmpty(), onRefresh = { scope.launch { MangaFeed.load(force = true) } },
            topActions = { solid ->
                GlassIconButton(Ti.Puzzle, "Install sources", { open(MangaRoute.Extensions) }, solid = solid)
                GlassIconButton(Ti.Stack, "Library", { open(MangaRoute.Library) }, solid = solid)
                GlassIconButton(Ti.Search, "Search manga", { searching = true }, solid = solid)
            },
            hero = { h, stretch, off ->
                HeroPager(heroTitles, h, stretch, off, pager, data, openInfo, preferPoster = true, manga = true)
            }
        ) {
            if (resuming.isNotEmpty()) item(key = "continue-reading") {
                LibraryShelf("Continue reading", resuming, open, badge = { it.unread.takeIf { n -> n > 0 }?.let { n -> "$n new" } }) { open(MangaRoute.Library) }
            }
            if (fresh.isNotEmpty()) item(key = "new-chapters") {
                LibraryShelf("New chapters", fresh, open, badge = { it.unread.toString() }) { open(MangaRoute.Library) }
            }
            if (library.isNotEmpty()) item(key = "library") {
                LibraryShelf("Your library", library.sortedByDescending { it.addedAt }.take(24), open, badge = { null }) { open(MangaRoute.Library) }
            } else if (MangaStore.loadedProfile == profile) item(key = "empty-library") {
                MangaGetStarted(open)
            }
            item(key = "genres") {
                BrowseChips("Browse by genre", MangaMeta.genreNames) { i ->
                    MangaFeed.pendingSearch = MangaMeta.genreNames[i]; searching = true
                }
            }
            if (shelves.isEmpty() && MangaFeed.loading) {
                item(key = "sk1") { SkeletonRow() }
                item(key = "sk2") { SkeletonRow() }
                item(key = "sk3") { SkeletonRow() }
            }
            shelves.forEach { shelf ->
                item(key = "shelf-${shelf.name}") { SectionRow(shelf.name, shelf.titles, openInfo) }
            }
            if (MangaFeed.failed && !MangaFeed.loading) item(key = "retry") {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Note("Couldn’t load manga. Check your connection and try again.")
                    BouncyButton("Retry", Ti.Refresh, { scope.launch { MangaFeed.load(force = true) } })
                }
            }
        }
        if (searching) SearchOverlay {
            val start = remember { MangaFeed.pendingSearch.also { MangaFeed.pendingSearch = "" } }
            SearchScreen(data, SearchScope.MANGA, onBack = { searching = false }, onOpen = openInfo, initialQuery = start)
        }
    }
    info?.let { m -> MangaInfoDialog(m, { info = null }, { info = null; open(MangaRoute.Search(m.title)) }) }
}

/** A shelf of titles from the library: fixed-height cards so the page never jumps while you scroll. */
@Composable
private fun LibraryShelf(title: String, list: List<Manga>, open: (MangaRoute) -> Unit, badge: (Manga) -> String?, onSeeAll: () -> Unit) {
    Column(Modifier.padding(top = FlixDims.sectionGap)) {
        SectionHeaderRow(title, onSeeAll = onSeeAll)
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = FlixDims.screenPad), horizontalArrangement = Arrangement.spacedBy(FlixDims.cardGap)
        ) {
            items(list, key = { it.key }) { m ->
                val next = m.nextUnread()
                Column(Modifier.width(if (FlixUiPrefs.compactPosters) FlixDims.posterWidthCompact else FlixDims.posterWidth).bounceClick {
                    open(if (title == "Continue reading" && next != null) MangaRoute.Reader(m.key, next.url) else MangaRoute.Details(m.key))
                }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                        MangaCover(m.thumbnail, m.sourceId, m.title, Modifier.fillMaxSize())
                        badge(m)?.let { b ->
                            androidx.compose.material3.Text(
                                b, Modifier.align(Alignment.TopEnd).padding(6.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.primary).padding(horizontal = 8.dp, vertical = 2.dp),
                                color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    CardCaption(
                        m.title, next?.name ?: m.statusLabel, MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Light), Modifier.padding(top = FlixDims.small, start = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MangaGetStarted(open: (MangaRoute) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
            .background(cs.surfaceContainer).bounceClick { open(MangaRoute.Extensions) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(cs.primaryContainer), Alignment.Center) {
            androidx.compose.material3.Icon(Ti.Puzzle, null, Modifier.size(24.dp), tint = cs.onPrimaryContainer)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text("Install manga sources", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            Text("Add an extension repository, install a source, then save titles to read them here", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        androidx.compose.material3.Icon(Ti.ChevronRight, null, tint = cs.onSurfaceVariant)
    }
}

/** Your library, new chapters, reading history and downloads. Opened from the Manga tab's Library button. */
@Composable
fun MangaLibraryScreen(data: AppData, open: (MangaRoute) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val profile = data.activeProfileId
    LaunchedEffect(profile) {
        MangaStore.load(ctx, profile)
        MangaDownloads.load(ctx)
    }
    var section by rememberSaveable { mutableIntStateOf(0) }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    BlurHeaderScaffold(header = {
        MangaHeader("Library", null, onBack)
        ChipScroller { librarySections.forEachIndexed { i, s -> FlixChip(s, section == i, { section = i }) } }
    }) { _ ->
        Column(Modifier.fillMaxSize()) {
        if (MangaStore.loadedProfile != profile) Loading(Modifier.padding(top = LocalHeaderInset.current))
        else when (section) {
            0 -> LibraryGrid(gridState, open) { open(MangaRoute.Extensions) }
            1 -> UpdatesList(open)
            2 -> HistoryList(open)
            else -> DownloadsList()
        }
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

    FlixLazyVerticalGrid(
        if (list) androidx.compose.foundation.lazy.grid.GridCells.Fixed(1) else mangaGrid(),
        Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogSearchField(query, { query = it }, "Search your library", Modifier.weight(1f))
                    GlassIconButton(Ti.Filter2, "Sort and filter", { options = true }, solid = 1f)
                    GlassIconButton(Ti.Refresh, "Update library", {
                        scope.launch { MangaStore.updateLibrary(ctx, category.takeIf { it > 0 }) }
                    }, solid = 1f)
                }
                MangaStore.updating?.let { Text("Updating $it", color = MaterialTheme.colorScheme.onSurface, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                if (MangaStore.updating == null && MangaStore.updateErrors > 0)
                    Text("${MangaStore.updateErrors} titles couldn’t be updated", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                if (MangaStore.categories.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().bleedHorizontally(FlixDims.screenPad).horizontalScroll(rememberScrollState()).padding(horizontal = FlixDims.screenPad), horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            Text("Continue reading", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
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
private fun PaddedList(content: LazyListScope.() -> Unit) = FlixLazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, top = 6.dp, bottom = 96.dp),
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