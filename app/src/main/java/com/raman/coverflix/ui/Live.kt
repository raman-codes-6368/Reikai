package com.raman.coverflix.ui

import android.content.Intent
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Channel
import com.raman.coverflix.data.Iptv
import com.raman.coverflix.data.LiveSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Live TV tab: same layout as Movies. Hero carousel on top, then category chips and one shelf of channels per category. */
@Composable
fun LiveScreen(
    data: AppData, listState: LazyListState, onPlay: (Channel) -> Unit,
    onSeeAll: (LiveSource) -> Unit, onAddPlaylist: () -> Unit, onDownloads: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val country = data.liveCountry
    val sources = remember(data.playlists.size, country) { data.liveSources() }
    val hero = data.liveHero
    val pager = rememberPagerState(pageCount = { hero.size })
    var searching by remember { mutableStateOf(false) }
    var pickingCountry by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = searching) { searching = false }

    // The country's channels (or the busiest world categories) load first so the hero fills in quickly; the shelves below load as they scroll into view.
    suspend fun preload() = kotlinx.coroutines.coroutineScope {
        if (country.isNotEmpty()) launch { data.loadChannels(Iptv.countryAllUrl(country)) }
        else listOf("sports", "entertainment", "news").forEach { slug -> launch { data.loadChannels(Iptv.categoryUrl(slug)) } }
    }
    LaunchedEffect(country) { preload() }

    Box(Modifier.fillMaxSize()) {
    HeroFeed(
        listState, "Live TV", if (country.isEmpty()) "Free channels worldwide" else "${Iptv.flag(country)} Channels in ${Iptv.countryName(country)}", Ti.DeviceTv,
        refreshing = false,
        onRefresh = {
            data.channelCache.clear(); data.channelFailed.clear(); Iptv.clearCache()
            scope.launch { preload() }
        },
        topActions = { solid ->
            GlassIconButton(Ti.World, "Choose country", { pickingCountry = true }, solid = solid)
            GlassIconButton(Ti.Download, "Downloads", onDownloads, solid = solid)
            GlassIconButton(Ti.Search, "Search channels", { searching = true }, solid = solid)
            GlassIconButton(Ti.Plus, "Add playlist", onAddPlaylist, solid = solid)
        },
        hero = { h, stretch, off -> ChannelHero(hero, h, stretch, off, pager, data, onPlay) }
    ) {
        item(key = "cats") {
            BrowseChips("Browse by category", sources.map { it.name }) { onSeeAll(sources[it]) }
        }
        if (data.favorites.isNotEmpty()) item(key = "favs") {
            ChannelShelf("Your favourites", data.favorites.toList(), data, onPlay) { onSeeAll(LiveSource("Favourites", LiveSource.FAV)) }
        }
        items(sources, key = { it.url }) { src -> LiveShelf(src, data, onPlay) { onSeeAll(src) } }
    }
    if (searching) SearchOverlay { ChannelsScreen(data, LiveSource("Search", LiveSource.ALL), { searching = false }, onPlay, autoFocus = true) }
    if (pickingCountry) CountryPickerDialog(data) { pickingCountry = false }
    }
}

/** Picks which country's channels the Live tab shows: follow the phone (default), the whole world, or any country. */
@Composable
private fun CountryPickerDialog(data: AppData, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val countries = remember {
        java.util.Locale.getISOCountries().map { it to Iptv.countryName(it) }.sortedBy { it.second }
    }
    val shown = remember(query) { countries.filter { query.isBlank() || it.second.contains(query.trim(), ignoreCase = true) } }
    fun choose(choice: String) { data.setLiveCountry(choice); onDismiss() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Live TV country", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true, placeholder = { Text("Search country") },
                    modifier = Modifier.fillMaxWidth()
                )
                androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(top = 8.dp).height(340.dp)) {
                    if (query.isBlank()) {
                        item {
                            CountryRow("📍", "Auto-detect (${Iptv.countryName(data.detectedCountry)})", data.liveCountryChoice == "auto") { choose("auto") }
                        }
                        item { CountryRow("🌍", "Worldwide", data.liveCountryChoice == "WORLD") { choose("WORLD") } }
                    }
                    items(shown.size) { i ->
                        val (code, name) = shown[i]
                        CountryRow(Iptv.flag(code), name, data.liveCountryChoice.equals(code, true)) { choose(code) }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") } },
        containerColor = cs.surfaceContainerHigh
    )
}

@Composable
private fun CountryRow(flag: String, name: String, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (selected) cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .bounceClick(onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(flag, style = MaterialTheme.typography.titleLarge)
        Text(name, Modifier.weight(1f).padding(start = 14.dp), fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        if (selected) Icon(Ti.Check, null, Modifier.size(20.dp), tint = cs.primary)
    }
}

@Composable
private fun LiveShelf(src: LiveSource, data: AppData, onPlay: (Channel) -> Unit, onSeeAll: () -> Unit) {
    val scope = rememberCoroutineScope()
    val list = data.channelsOf(src)
    LaunchedEffect(src.url, list == null) { if (list == null) data.loadChannels(src.url) }
    val shown = remember(list) { list?.sortedByDescending { it.logo != null }?.take(24).orEmpty() }
    when {
        list == null && data.channelFailed[src.url] == true -> {
            Row(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .bounceClick { data.channelFailed.remove(src.url); scope.launch { data.loadChannels(src.url) } }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ti.Refresh, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Couldn’t load ${src.name}. Tap to retry.", Modifier.padding(start = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        list == null -> SkeletonRow(landscape = true)
        shown.isEmpty() -> Unit
        else -> ChannelShelf(src.name, shown, data, onPlay, onSeeAll)
    }
}

@Composable
private fun ChannelShelf(title: String, channels: List<Channel>, data: AppData, onPlay: (Channel) -> Unit, onSeeAll: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 26.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(title, Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(50)).bounceClick(onSeeAll).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("See all", color = cs.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Icon(Ti.ChevronRight, null, Modifier.size(18.dp), tint = cs.primary)
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(channels, key = { it.url + it.name }) { ch ->
                ChannelCard(ch, data.isFavorite(ch), { onPlay(ch) }, { data.toggleFavorite(ch) })
            }
        }
    }
}

@Composable
private fun ChannelCard(ch: Channel, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(176.dp).slideInOnAppear().bounceClick(onClick, onLongClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(FlixDims.posterRadius)).background(cs.surfaceContainerHigh),
            Alignment.Center
        ) {
            if (ch.logo != null) AsyncImage(ch.logo, ch.name, Modifier.fillMaxSize().padding(18.dp), contentScale = ContentScale.Fit)
            else Text(ch.name.take(1).uppercase(), color = cs.primary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            LiveBadge(Modifier.align(Alignment.TopStart).padding(8.dp))
            if (favorite) Icon(Ti.Heart, "Favourite", Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp), tint = cs.primary)
        }
        Text(
            ch.name, Modifier.padding(top = 8.dp, start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
        )
        if (ch.group.isNotBlank()) Text(
            ch.group, Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF4D5A)))
        Text(
            "LIVE", Modifier.padding(start = 5.dp), color = Color.White,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black
        )
    }
}

@Composable
private fun ChannelHero(
    items: List<Channel>, height: Dp, stretch: HeroStretchState, scrollOffset: () -> Int, pager: PagerState,
    data: AppData, onPlay: (Channel) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val active = LocalRouteActive.current
    Box(Modifier.fillMaxWidth().heroStretchHeight(height) { stretch.stretchPx }.graphicsLayer { clip = true }) {
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().shimmer())
            return@Box
        }
        LaunchedEffect(items.size, FlixUiPrefs.heroAutoPlay, active) {
            while (active && items.size > 1 && FlixUiPrefs.heroAutoPlay) {
                delay(6_500)
                if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % items.size)
            }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val ch = items[page.coerceAtMost(items.lastIndex)]
            val fav = data.isFavorite(ch)
            Box(Modifier.fillMaxSize().clipToBounds()) {
                Box(
                    Modifier.fillMaxSize().heroStretchZoom { stretch.stretchPx }.background(
                        Brush.verticalGradient(listOf(cs.primaryContainer.copy(alpha = 0.6f), cs.surfaceContainerHigh, cs.background))
                    )
                )
                // A huge, blurred copy of the logo gives each channel its own colour wash.
                val canBlur = Build.VERSION.SDK_INT >= 31
                AsyncImage(
                    ch.logo, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(height * 0.8f)
                        .then(if (canBlur) Modifier.blur(48.dp) else Modifier)
                        .graphicsLayer {
                            alpha = if (canBlur) 0.5f else 0.12f
                            scaleX = 1.5f; scaleY = 1.5f
                            translationY = scrollOffset() * 0.5f
                        }
                )
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(150.dp)
                        .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent))
                )
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.7f).background(
                        Brush.verticalGradient(
                            0f to Color.Transparent, 0.35f to cs.background.copy(alpha = 0.4f),
                            0.7f to cs.background.copy(alpha = 0.88f), 1f to cs.background
                        )
                    )
                )
                Box(
                    Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 84.dp).size(128.dp)
                        .graphicsLayer { translationY = scrollOffset() * 0.3f }
                        .clip(RoundedCornerShape(36.dp)).background(cs.surfaceContainerHighest),
                    Alignment.Center
                ) {
                    AsyncImage(ch.logo, ch.name, Modifier.fillMaxSize().padding(20.dp), contentScale = ContentScale.Fit)
                }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 54.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        LiveBadge()
                        if (ch.group.isNotBlank()) Text(
                            ch.group.uppercase(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(cs.surfaceContainerHighest.copy(alpha = 0.72f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            color = cs.onSurface, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        ch.name, Modifier.padding(top = 10.dp), color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "Free live channel", Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge
                    )
                    DetailActionRow(
                        "Watch live", Ti.Play, { onPlay(ch) },
                        listOf(
                            DetailAction(if (fav) "Remove from favourites" else "Add to favourites", Ti.Heart, fav) { data.toggleFavorite(ch) },
                            DetailAction("Share", Ti.Share) {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, "${ch.name} — ${ch.url}")
                                runCatching { ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                        ),
                        Modifier.padding(top = 18.dp)
                    )
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(items.size) { i ->
                val w by animateDpAsState(if (pager.currentPage == i) 24.dp else 7.dp, flixSpring(0.55f, 500f), label = "dot")
                Box(
                    Modifier.width(w).height(7.dp).clip(RoundedCornerShape(50))
                        .background(if (pager.currentPage == i) cs.primary else cs.onSurface.copy(alpha = 0.3f))
                )
            }
        }
    }
}

/** Full list of one category / playlist / favourites (or every loaded channel), with a filter box. */
@Composable
fun ChannelsScreen(data: AppData, src: LiveSource, onBack: () -> Unit, onPlay: (Channel) -> Unit, autoFocus: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    var filter by remember { mutableStateOf("") }
    val list = data.channelsOf(src)
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) runCatching { focus.requestFocus() } }
    LaunchedEffect(src.url) {
        if (src.isAll) data.liveSources().forEach { s -> launch { data.loadChannels(s.url) } }
        else if (list == null) data.loadChannels(src.url)
    }
    val shown = remember(list, filter) {
        (list ?: emptyList()).filter { filter.isBlank() || it.name.contains(filter, true) }.take(500)
    }
    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
        if (autoFocus) InlineSearchField(filter, { filter = it }, "Search channels", onBack, focus)
        else {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = 1f)
            Column(Modifier.padding(start = 14.dp)) {
                Text(src.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Text(
                    if (list == null) "Loading…" else "${list.size} channels", color = cs.primary,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
                )
            }
        }
        TextField(
            value = filter, onValueChange = { filter = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(focus),
            placeholder = { Text("Search channels") },
            leadingIcon = { Icon(Ti.Search, null) },
            singleLine = true, shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
            )
        )
        }
        when {
            list == null && data.channelFailed[src.url] == true -> Note("Couldn’t load this playlist. Check your connection and try again.")
            list == null -> Loading()
            shown.isEmpty() -> Note(if (src.isFavorites) "No favourites yet. Long-press a channel or use the heart on the hero." else "No channels found.")
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown) { ch -> ChannelRow(ch, data.isFavorite(ch), { data.toggleFavorite(ch) }) { onPlay(ch) } }
            }
        }
    }
}

@Composable
private fun ChannelRow(ch: Channel, favorite: Boolean, onFavorite: () -> Unit, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer)
            .bounceClick(Haptic.CLICK, onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (ch.logo != null) {
                AsyncImage(ch.logo, ch.name, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit)
            } else {
                Text(ch.name.take(1), color = cs.primary, fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(ch.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            if (ch.group.isNotBlank()) {
                Text(
                    ch.group, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(50))
                .background(if (favorite) cs.primaryContainer else Color.Transparent)
                .bounceClick(onFavorite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Ti.Heart, if (favorite) "Remove from favourites" else "Add to favourites", Modifier.size(22.dp),
                tint = if (favorite) cs.onPrimaryContainer else cs.onSurfaceVariant
            )
        }
        Box(Modifier.padding(start = 8.dp).size(40.dp).clip(RoundedCornerShape(50)).background(cs.primary), contentAlignment = Alignment.Center) {
            Icon(Ti.Play, "Play", tint = cs.onPrimary)
        }
    }
}
