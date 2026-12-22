package com.raman.coverflix.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Addon
import com.raman.coverflix.data.Addons
import com.raman.coverflix.data.Archive
import com.raman.coverflix.data.Jikan
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.MangaMeta
import com.raman.coverflix.data.toTitle
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.Tmdb
import com.raman.coverflix.data.softLoad
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private class Src(val name: String, val load: suspend () -> List<Title>)

/** Which tab a search belongs to: it only searches that tab's content and says so in the hint. */
enum class SearchScope(val hint: String) {
    MOVIES("Search movies"),
    ANIME("Search anime"),
    MANGA("Search manga")
}

private enum class SortBy(val label: String) { DEFAULT("Default"), RATING("Rating"), TITLE("Title"), NEWEST("Newest") }

/** Everything the filter sheet can change. [type] is the content type (movies) or the format (anime). */
private data class SearchFilters(
    val sort: SortBy = SortBy.DEFAULT,
    val type: String = "All",
    val status: String = "All",
    val season: String = "All"
) { val active: Boolean get() = this != SearchFilters() }

private val AnimeFormats = listOf("All", "TV", "Movie", "ONA", "OVA", "TV Short", "Special")
private val AnimeStatuses = listOf("All", "Airing", "Completed", "Not Yet Released", "Cancelled")
private val AnimeSeasons = listOf("All", "Winter", "Spring", "Summer", "Fall")
private val MangaFormats = listOf("All", "Manga", "Manhwa", "Manhua", "Novel", "One-shot")
private val MangaStatuses = listOf("All", "Publishing", "Completed", "Upcoming", "Cancelled")
private val MovieTypes = listOf("All", "Movies", "Series", "Free")

private fun passes(t: Title, f: SearchFilters, scope: SearchScope): Boolean {
    if (scope == SearchScope.MOVIES) return when (f.type) {
        "Movies" -> t.kind == Kind.MOVIE
        "Series" -> t.kind == Kind.SERIES
        "Free" -> t.kind == Kind.FREE
        else -> true
    }
    if (f.type != "All") {
        val fmt = t.extra.substringBefore(" • ").trim()
        if (!fmt.equals(if (f.type == "TV Short") "Short" else f.type, ignoreCase = true)) return false
    }
    if (f.status != "All") {
        val want = when (f.status) { "Airing", "Publishing" -> "Ongoing"; "Completed" -> "Completed"; "Not Yet Released" -> "Upcoming"; else -> "Canceled" }
        if (t.status != want) return false
    }
    if (f.season != "All") {
        val m = t.released.takeIf { it.length >= 7 }?.substring(5, 7)?.toIntOrNull() ?: 0
        val season = when (m) { in 1..3 -> "Winter"; in 4..6 -> "Spring"; in 7..9 -> "Summer"; in 10..12 -> "Fall"; else -> "" }
        if (season != f.season) return false
    }
    return true
}

private fun sorted(list: List<Title>, by: SortBy): List<Title> = when (by) {
    SortBy.DEFAULT -> list
    SortBy.RATING -> list.sortedByDescending { it.rating }
    SortBy.TITLE -> list.sortedBy { it.name.lowercase() }
    SortBy.NEWEST -> list.sortedByDescending { it.released.ifBlank { it.year } }
}

/** Trending titles per tab, kept for the session so reopening search shows them at once. */
private val trendCache = HashMap<SearchScope, List<Title>>()

private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ").trim()

private fun score(t: Title, q: String): Int {
    val n = norm(t.name)
    val text = when {
        n == q -> 300
        n.startsWith(q) -> 200
        n.contains(q) -> 100
        else -> 0
    }
    return text + (t.rating * 3).toInt() + if (t.poster != null) 5 else 0
}

/** Merges per-source results: one entry per title (TMDB first, then Cinemeta…), best text match first. */
private fun merge(buckets: Map<String, List<Title>>, term: String): List<Title> {
    val order = buckets.keys.sortedBy {
        when {
            it == "tmdb" -> 0
            it == "cinemeta" -> 1
            it.startsWith("addon") -> 2
            it == "anime" -> 3
            it == "archive" -> 5
            else -> 4
        }
    }
    val seen = HashSet<String>()
    val out = ArrayList<Title>()
    for (k in order) for (t in buckets.getValue(k)) {
        val g = when (t.kind) { Kind.ANIME -> "a"; Kind.FREE -> "f"; else -> "m" }
        if (seen.add("$g|${norm(t.name)}|${t.year}")) out.add(t)
    }
    val q = norm(term)
    return out.sortedByDescending { score(it, q) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(data: AppData, scopeKind: SearchScope, onBack: () -> Unit, onOpen: (Title) -> Unit, initialQuery: String = "") {
    val cs = MaterialTheme.colorScheme
    var q by remember { mutableStateOf(initialQuery) }
    val term = q.trim()
    var buckets by remember { mutableStateOf<Map<String, List<Title>>>(emptyMap()) }
    var pending by remember { mutableIntStateOf(0) }
    // The term whose search has finished; until then an empty list means "still searching", not "nothing found".
    var doneTerm by remember { mutableStateOf("") }
    var filters by remember { mutableStateOf(SearchFilters()) }
    var sheet by remember { mutableStateOf(false) }
    var trending by remember { mutableStateOf(trendCache[scopeKind].orEmpty()) }
    var retry by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // Trending titles for the empty search page.
    LaunchedEffect(scopeKind, data.tmdbKey) {
        if (trendCache[scopeKind] != null) return@LaunchedEffect
        val key = data.tmdbKey
        val r = withTimeoutOrNull(10_000) {
            softLoad {
                when {
                    scopeKind == SearchScope.ANIME -> AniList.browse(sort = "TRENDING_DESC")
                    scopeKind == SearchScope.MANGA -> MangaMeta.trending().also { MangaFeed.keep(it) }.map { it.toTitle() }
                    key.isNotBlank() -> Tmdb.list(key, "/trending/all/week").filter { it.kind != Kind.ANIME }
                    else -> Addons.catalogRaw(Addons.CINEMETA, "movie", "top", emptyMap())
                }
            }
        }.orEmpty().filter { it.backdrop != null || it.poster != null }.take(6)
        if (r.isNotEmpty()) { trendCache[scopeKind] = r; trending = r }
    }

    // Every source runs in parallel with its own timeout; results appear as each one answers,
    // so one slow or rate-limited API can no longer keep the spinner on forever.
    LaunchedEffect(term, scopeKind, data.tmdbKey, data.addons.size, retry) {
        if (term.length < 2) { buckets = emptyMap(); pending = 0; doneTerm = ""; return@LaunchedEffect }
        doneTerm = ""
        delay(350)
        buckets = emptyMap()
        val key = data.tmdbKey
        val sources = buildList<Src> {
            if (scopeKind == SearchScope.MANGA) {
                add(Src("manga") { MangaMeta.search(term).also { MangaFeed.keep(it) }.map { it.toTitle() } })
            } else if (scopeKind == SearchScope.ANIME) {
                add(Src("anime") { softLoad { AniList.search(term) }.ifEmpty { softLoad { Jikan.search(term) } } })
            } else {
                if (key.isNotBlank()) add(Src("tmdb") { Tmdb.search(key, term).filter { it.kind != Kind.ANIME } })
                add(Src("cinemeta") { Addons.search(Addons.cinemeta, term) })
                add(Src("archive") { Archive.films(term) })
                data.addons.filter { it.searchCatalogs.isNotEmpty() }.forEach { a: Addon ->
                    add(Src("addon:${a.base}") { Addons.search(a, term) })
                }
            }
        }
        pending = sources.size
        coroutineScope {
            sources.forEach { src ->
                launch {
                    val r = withTimeoutOrNull(9_000) { softLoad(src.load) }.orEmpty()
                    buckets = buckets + (src.name to r)
                    pending -= 1
                }
            }
        }
        doneTerm = term
        if (buckets.values.any { it.isNotEmpty() }) data.rememberSearch(term)
    }

    val results = remember(buckets, term) { merge(buckets, term) }
    val shown = remember(results, filters) { sorted(results.filter { passes(it, filters, scopeKind) }, filters.sort) }

    BlurHeaderScaffold(header = {
        InlineSearchField(
            q, { q = it }, scopeKind.hint, onBack, focus,
            onSearch = { focusManager.clearFocus() },
            onFilter = { focusManager.clearFocus(); sheet = true }, filterActive = filters.active
        )
    }) { top ->
        // 0 = suggestions, 1 = loading, 2 = nothing found, 3 = nothing matches the filters, 4 = results
        val pane = when {
            term.length < 2 -> 0
            results.isEmpty() && doneTerm != term -> 1
            results.isEmpty() -> 2
            shown.isEmpty() -> 3
            else -> 4
        }
        Crossfade(pane, animationSpec = tween(FlixMotion.ms(220), easing = FlixMotion.Standard), label = "searchPane") { p ->
            when (p) {
                0 -> SuggestionsPane(data, trending) { q = it }
                1 -> SkeletonGrid()
                2 -> Column(Modifier.fillMaxWidth().padding(top = top).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Note("Nothing found for “$term”. Check the spelling or your connection.")
                    BouncyButton("Try again", Ti.Refresh, { retry++ }, filled = false)
                }
                3 -> Column(Modifier.fillMaxWidth().padding(top = top).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Note("No results match your filters.")
                    BouncyButton("Reset filters", Ti.Refresh, { filters = SearchFilters() }, filled = false)
                }
                else -> {
                    val progressHeader: (@Composable () -> Unit)? =
                        if (pending > 0) { { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp)) } } else null
                    PosterGrid(shown, onOpen, data = if (scopeKind == SearchScope.MANGA) null else data, header = progressHeader)
                }
            }
        }
    }
    if (sheet) SearchFilterSheet(scopeKind, filters, onApply = { filters = it }, onDismiss = { sheet = false })
}

/** The filter button's bottom sheet: sort plus the type / format / status / season chips that used to sit on the page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchFilterSheet(scope: SearchScope, current: SearchFilters, onApply: (SearchFilters) -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var draft by remember { mutableStateOf(current) }
    BottomSheetHost(onDismiss) {
        val close = LocalSheetClose.current
        Text(
            "Search filters", Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
        )
        Column(Modifier.weight(1f, fill = false).flixVerticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            FilterSection("Sort", SortBy.entries.map { it.label }, draft.sort.label, first = true) { l ->
                draft = draft.copy(sort = SortBy.entries.first { it.label == l })
            }
            if (scope == SearchScope.MOVIES) {
                FilterSection("Type", MovieTypes, draft.type) { draft = draft.copy(type = it) }
            } else if (scope == SearchScope.MANGA) {
                FilterSection("Format", MangaFormats, draft.type) { draft = draft.copy(type = it) }
                FilterSection("Status", MangaStatuses, draft.status) { draft = draft.copy(status = it) }
            } else {
                FilterSection("Format", AnimeFormats, draft.type) { draft = draft.copy(type = it) }
                FilterSection("Status", AnimeStatuses, draft.status) { draft = draft.copy(status = it) }
                FilterSection("Season", AnimeSeasons, draft.season) { draft = draft.copy(season = it) }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BouncyButton("Reset all", null, { draft = SearchFilters() }, Modifier.weight(1f), filled = false, vPad = 17.dp)
            BouncyButton("Apply filters", null, { onApply(draft); close() }, Modifier.weight(1.3f), vPad = 17.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSection(title: String, options: List<String>, selected: String, first: Boolean = false, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (!first) Box(Modifier.fillMaxWidth().padding(vertical = 16.dp).height(1.dp).background(cs.outlineVariant.copy(alpha = 0.35f)))
    Text(title, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { o -> FlixChip(o, o == selected, { onPick(o) }) }
    }
}

@Composable
private fun SkeletonGrid() {
    FlixLazyVerticalGrid(
        columns = GridCells.Adaptive(120.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        userScrollEnabled = false,
        modifier = Modifier.fillMaxSize()
    ) {
        items(9) {
            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(24.dp)).shimmer())
        }
    }
}

/** Empty search page: recent searches, then what is trending. Tapping a row searches for it. */
@Composable
private fun SuggestionsPane(data: AppData, trending: List<Title>, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().flixVerticalScroll(rememberScrollState()).padding(top = LocalHeaderInset.current + 6.dp, bottom = 96.dp)) {
        val recent = data.history.toList().take(5)
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", Modifier.weight(1f), color = cs.onSurfaceVariant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Clear", Modifier.clip(RoundedCornerShape(50)).bounceClick { data.clearHistory() }.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = cs.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                )
            }
            recent.forEach { h -> SuggestionRow(Ti.History, h, null) { onPick(h) } }
        }
        if (trending.isNotEmpty()) {
            Text(
                "Trending", Modifier.padding(start = 24.dp, end = 24.dp, top = if (recent.isEmpty()) 8.dp else 22.dp, bottom = 6.dp),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )
            trending.forEach { t -> SuggestionRow(Ti.Flame, t.name, t.backdrop ?: t.poster) { onPick(t.name) } }
        }
    }
}

@Composable
private fun SuggestionRow(icon: ImageVector, text: String, image: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().bounceClick(onClick).padding(horizontal = 24.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = cs.onSurface)
        Spacer(Modifier.width(24.dp))
        Text(
            text, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium
        )
        if (image != null) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh)) {
                coil.compose.AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Spacer(Modifier.width(14.dp))
        Icon(Ti.ArrowUpLeft, "Use suggestion", Modifier.size(24.dp), tint = cs.onSurface)
    }
}

@Composable
fun PosterGrid(
    titles: List<Title>, onOpen: (Title) -> Unit, data: AppData? = null,
    header: (@Composable () -> Unit)? = null, footer: (@Composable () -> Unit)? = null
) {
    FlixLazyVerticalGrid(
        columns = GridCells.Adaptive(120.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(titles.distinctBy { it.key }, key = { it.key }) { t ->
            PosterCard(
                t, onClick = { onOpen(t) }, width = 120.dp,
                saved = data?.isWatched(t) == true,
                onLongClick = data?.let { d -> { d.listTarget = t } }
            )
        }
        if (footer != null) item(span = { GridItemSpan(maxLineSpan) }) { footer() }
    }
}

/**
 * The search page's top row, AniStation style: a round back button, the search pill and a round filter button.
 * The row eases in (fade + slide) and the field takes focus straight away.
 */
@Composable
fun InlineSearchField(
    value: String, onValueChange: (String) -> Unit, hint: String, onClose: () -> Unit,
    focus: FocusRequester, modifier: Modifier = Modifier, onSearch: () -> Unit = {},
    onFilter: (() -> Unit)? = null, filterActive: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        reveal.animateTo(1f, tween(FlixMotion.ms(320), easing = FlixMotion.Enter))
    }
    val slide = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.toPx() }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
            .graphicsLayer { alpha = reveal.value.coerceIn(0f, 1f); translationY = (1f - reveal.value) * -slide },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SearchCircleButton(Ti.ArrowLeft, "Back", onClose)
        Row(
            Modifier.weight(1f).height(46.dp).glassField(RoundedCornerShape(50), cs.surfaceContainerHigh),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = value, onValueChange = onValueChange, singleLine = true,
                modifier = Modifier.weight(1f).padding(start = 18.dp).focusRequester(focus),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(hint, color = cs.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                        inner()
                    }
                }
            )
            if (value.isNotEmpty()) Box(Modifier.size(40.dp).clip(CircleShape).bounceClick { onValueChange("") }, Alignment.Center) {
                Icon(Ti.X, "Clear", Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            } else Spacer(Modifier.width(14.dp))
        }
        if (onFilter != null) SearchCircleButton(Ti.Filter2, "Filters", onFilter, badge = filterActive)
    }
}

@Composable
private fun SearchCircleButton(icon: ImageVector, description: String, onClick: () -> Unit, badge: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.size(46.dp).bounceClick(onClick).glassField(CircleShape, cs.surfaceContainerHigh), Alignment.Center) {
        Icon(icon, description, Modifier.size(22.dp), tint = cs.onSurface)
        if (badge) Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(8.dp).clip(CircleShape).background(cs.primary))
    }
}

/** Fades the search page in over the tab it was opened from (the tab's own top bar and feed stay underneath). */
@Composable
fun SearchOverlay(content: @Composable () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(FlixMotion.ms(240), easing = FlixMotion.Standard)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = p.value; compositingStrategy = CompositingStrategy.ModulateAlpha }) { content() }
}