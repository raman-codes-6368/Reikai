package com.raman.coverflix.ui

import androidx.compose.animation.core.Animatable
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
import androidx.compose.material3.Text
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
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.Tmdb
import com.raman.coverflix.data.softLoad
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private class Src(val name: String, val load: suspend () -> List<Title>)

/** Which tab a search belongs to: it only searches that tab's content and says so in the hint. */
enum class SearchScope(val hint: String, val filters: List<String>) {
    MOVIES("Search movies", listOf("All", "Movies", "Series", "Free")),
    ANIME("Search anime", listOf("All"))
}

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

private fun matches(t: Title, f: String) = when (f) {
    "Movies" -> t.kind == Kind.MOVIE
    "Series" -> t.kind == Kind.SERIES
    "Anime" -> t.kind == Kind.ANIME
    "Free" -> t.kind == Kind.FREE
    else -> true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(data: AppData, scopeKind: SearchScope, onBack: () -> Unit, onOpen: (Title) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var q by remember { mutableStateOf("") }
    val term = q.trim()
    var buckets by remember { mutableStateOf<Map<String, List<Title>>>(emptyMap()) }
    var pending by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("All") }
    var retry by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(scopeKind) { data.discType = if (scopeKind == SearchScope.ANIME) "anime" else "movie"; data.discGenre = null }

    // Every source runs in parallel with its own timeout; results appear as each one answers,
    // so one slow or rate-limited API can no longer keep the spinner on forever.
    LaunchedEffect(term, scopeKind, data.tmdbKey, data.addons.size, retry) {
        if (term.length < 2) { buckets = emptyMap(); pending = 0; return@LaunchedEffect }
        delay(350)
        buckets = emptyMap()
        val key = data.tmdbKey
        val sources = buildList<Src> {
            if (scopeKind == SearchScope.ANIME) {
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
        if (buckets.values.any { it.isNotEmpty() }) data.rememberSearch(term)
    }

    val results = remember(buckets, term) { merge(buckets, term) }
    val shown = remember(results, filter) { results.filter { matches(it, filter) } }

    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
        InlineSearchField(
            q, { q = it }, scopeKind.hint, onBack, focus,
            onSearch = { focusManager.clearFocus() }
        )
        when {
            term.length < 2 -> DiscoverPane(data, scopeKind, onOpen) { q = it }
            results.isEmpty() && pending > 0 -> SkeletonGrid()
            results.isEmpty() -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Note("Nothing found for “$term”. Check the spelling or your connection.")
                BouncyButton("Try again", Ti.Refresh, { retry++ }, filled = false)
            }
            else -> PosterGrid(
                shown, onOpen, data = data,
                header = {
                    Column {
                        if (pending > 0) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                            itemsIndexed(scopeKind.filters.filter { f -> f == "All" || results.any { matches(it, f) } }) { _, f ->
                                FlixChip(f, filter == f, { filter = f })
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun SkeletonGrid() {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(120.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 150.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoverPane(data: AppData, scopeKind: SearchScope, onOpen: (Title) -> Unit, onPick: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(data.discType, data.discGenre) { if (data.needsDiscover()) data.discover(reset = true) }
    val genres = if (data.discType == "anime") data.animeGenres else data.movieGenres
    PosterGrid(
        data.discItems, onOpen, data = data,
        header = {
            Column(Modifier.padding(top = 4.dp)) {
                if (data.history.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent searches", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlixChip("Clear", false, { data.clearHistory() })
                    }
                    FlowRow(
                        Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) { data.history.toList().forEach { h -> FlixChip(h, false, { onPick(h) }) } }
                }
                Text(
                    if (scopeKind == SearchScope.ANIME) "Discover anime" else "Discover", Modifier.padding(top = 18.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
                )
                if (scopeKind == SearchScope.MOVIES) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("movie" to "Movies", "series" to "Series").forEach { (k, label) ->
                        FlixChip(label, data.discType == k, { if (data.discType != k) { data.discGenre = null; data.discType = k } })
                    }
                }
                LazyRow(
                    Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 10.dp)
                ) {
                    item { FlixChip("All genres", data.discGenre == null, { data.discGenre = null }) }
                    rowItems(genres) { g -> FlixChip(g, data.discGenre == g, { data.discGenre = g }) }
                }
            }
        },
        footer = {
            when {
                data.discLoading -> Loading(Modifier.fillMaxWidth().padding(24.dp))
                !data.discEnd && data.discItems.isNotEmpty() -> Box(Modifier.fillMaxWidth().padding(8.dp), Alignment.Center) {
                    BouncyButton("Load more", null, { scope.launch { data.discover(reset = false) } }, filled = false)
                }
                data.discItems.isEmpty() -> Note("Couldn’t load titles right now. Pull another filter or try again later.")
            }
        }
    )
}

@Composable
fun PosterGrid(
    titles: List<Title>, onOpen: (Title) -> Unit, data: AppData? = null,
    header: (@Composable () -> Unit)? = null, footer: (@Composable () -> Unit)? = null
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(120.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize().blurSource(LocalHaze.current)
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(titles.distinctBy { it.key }, key = { it.key }) { t ->
            PosterCard(
                t, onClick = { onOpen(t) }, width = 120.dp,
                saved = data?.isWatched(t) == true,
                onLongClick = data?.let { d -> { d.toggleWatch(t) } }
            )
        }
        if (footer != null) item(span = { GridItemSpan(maxLineSpan) }) { footer() }
    }
}

/**
 * The search field a tab shows in place of its top bar. It grows out of the search button on the right (width + fade),
 * takes focus straight away and carries its own back / clear actions, so searching feels like part of the page.
 */
@Composable
fun InlineSearchField(
    value: String, onValueChange: (String) -> Unit, hint: String, onClose: () -> Unit,
    focus: FocusRequester, modifier: Modifier = Modifier, onSearch: () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        reveal.animateTo(1f, tween(FlixMotion.ms(300), easing = FlixMotion.Standard))
    }
    Box(
        modifier.fillMaxWidth().padding(horizontal = FlixDims.cardGap, vertical = FlixDims.small),
        contentAlignment = Alignment.CenterEnd
    ) {
        Row(
            Modifier.fillMaxWidth(0.18f + 0.82f * reveal.value).height(48.dp)
                .graphicsLayer { alpha = reveal.value.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(50)).background(cs.surfaceContainerHigh)
                .border(0.75.dp, CardBorderColor, RoundedCornerShape(50)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).bounceClick(onClose), Alignment.Center) {
                Icon(Ti.ArrowLeft, "Close search", Modifier.size(22.dp), tint = cs.onSurface)
            }
            BasicTextField(
                value = value, onValueChange = onValueChange, singleLine = true,
                modifier = Modifier.weight(1f).focusRequester(focus),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(hint, color = cs.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                        inner()
                    }
                }
            )
            if (value.isNotEmpty()) Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).bounceClick { onValueChange("") }, Alignment.Center) {
                Icon(Ti.X, "Clear", Modifier.size(20.dp), tint = cs.onSurfaceVariant)
            } else Icon(Ti.Search, null, Modifier.padding(end = 16.dp).size(20.dp), tint = cs.onSurfaceVariant)
        }
    }
}

/** Fades the search page in over the tab it was opened from (the tab's own top bar and feed stay underneath). */
@Composable
fun SearchOverlay(content: @Composable () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(FlixMotion.ms(240), easing = FlixMotion.Standard)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = p.value; compositingStrategy = CompositingStrategy.ModulateAlpha }) { content() }
}
