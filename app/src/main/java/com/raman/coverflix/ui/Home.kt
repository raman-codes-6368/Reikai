@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.raman.coverflix.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.rememberUpdatedState
import com.raman.coverflix.data.Kind
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.MediaCollection
import com.raman.coverflix.data.RowStyle
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.kindLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared "hero + rows" page used by Movies, Anime and Live TV: stretchy hero on top, rows below, glass top bar. */
@Composable
fun HeroFeed(
    listState: LazyListState,
    title: String, subtitle: String, icon: ImageVector,
    refreshing: Boolean, onRefresh: () -> Unit,
    topActions: @Composable (solid: Float) -> Unit,
    hero: @Composable (height: Dp, stretch: HeroStretchState, scrollOffset: () -> Int) -> Unit,
    content: LazyListScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val heroHeight = (LocalConfiguration.current.screenHeightDp * FlixDims.HERO_SCREEN_FRACTION).dp.coerceIn(FlixDims.heroMin, FlixDims.heroMax)
    val heroPx = with(density) { heroHeight.toPx() }
    val refreshPx = with(density) { 64.dp.toPx() }

    // Overscroll at the top stretches the hero. Letting go past the threshold refreshes the feed.
    val stretch = rememberHeroStretchState(
        maxStretch = 200.dp,
        onRelease = { px -> if (px >= refreshPx && !refreshing) onRefresh() }
    ) { !listState.canScrollBackward }

    val scrollOffset: () -> Int = { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else 0 }
    // 0 over the hero, 1 once the hero has scrolled away: drives the top bar's solid background.
    val barProgress by remember(heroPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else ((listState.firstVisibleItemScrollOffset - heroPx * 0.5f) / (heroPx * 0.3f)).coerceIn(0f, 1f)
        }
    }
    val pullVisible by remember { derivedStateOf { stretch.stretchPx > 8f } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(stretch.nestedScrollConnection),
            state = listState, contentPadding = PaddingValues(bottom = 150.dp + LocalMiniInset.current)
        ) {
            item(key = "hero") { hero(heroHeight, stretch, scrollOffset) }
            content()
        }

        ProgressiveBlurEdge(top = true, height = 100.dp, modifier = Modifier.align(Alignment.TopCenter), alpha = { barProgress })
        FlixTopBar(
            title, barProgress, Modifier.align(Alignment.TopCenter),
            scrollPx = { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else Int.MAX_VALUE / 2 }
        ) { topActions(barProgress) }

        // Appears as you overpull (grows with the stretch) and spins while the feed refreshes.
        if (refreshing || pullVisible) {
            androidx.compose.foundation.layout.Box(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp).size(40.dp)
                    .graphicsLayer {
                        val s = if (refreshing) 1f else (0.5f + 0.5f * (stretch.stretchPx / refreshPx)).coerceIn(0f, 1f)
                        scaleX = s; scaleY = s
                        alpha = if (refreshing) 1f else (stretch.stretchPx / refreshPx).coerceIn(0f, 1f)
                    }
                    .clip(androidx.compose.foundation.shape.CircleShape).background(cs.surfaceContainerHigh)
                    .border(0.75.dp, CardBorderColor, androidx.compose.foundation.shape.CircleShape),
                Alignment.Center
            ) {
                FlixSpinner(
                    Modifier.size(22.dp), color = cs.primary, strokeWidth = 2.5.dp,
                    progress = if (refreshing) null else (stretch.stretchPx / refreshPx).coerceIn(0f, 1f)
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    data: AppData, listState: LazyListState, onOpen: (Title) -> Unit,
    onCollection: (MediaCollection) -> Unit = {}, onDownloads: () -> Unit = {}, onResume: (Title) -> Unit = onOpen
) {
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    BackHandler(enabled = searching) { searching = false }
    LaunchedEffect(data.tmdbKey, data.addons.size) { data.loadHome() }
    val hero = data.heroItems
    val pager = rememberPagerState(pageCount = { hero.size })
    val visible = data.rowOrder.filter { data.rowStyles[it] != RowStyle.HERO && data.rows[it]?.isNotEmpty() == true }

    Box(Modifier.fillMaxSize()) {
    HeroFeed(
        listState, "Movies", "Movies, series & more", Ti.Play,
        refreshing = data.refreshing, onRefresh = { data.refreshHome() },
        topActions = { solid ->
            GlassIconButton(Ti.Download, "Downloads", onDownloads, solid = solid)
            GlassIconButton(Ti.Search, "Search movies", { searching = true }, solid = solid)
        },
        hero = { h, stretch, off -> HeroPager(hero, h, stretch, off, pager, data, onOpen) }
    ) {
        if (data.progress.isNotEmpty()) item { ContinueRow(data, onResume) }
        if (data.languageCollections.isNotEmpty()) item(key = "langChips") {
            val langs = data.languageCollections
            BrowseChips("Browse by language", langs.map { it.title }) { onCollection(langs[it]) }
        }
        visible.forEachIndexed { index, name ->
            item(key = name) {
                SectionRow(
                    name, data.rows.getValue(name), onOpen,
                    style = data.rowStyles[name] ?: RowStyle.POSTER,
                    isSaved = { data.isWatched(it) },
                    onToggle = { data.toggleWatch(it) },
                    onSeeAll = data.rowMore[name]?.let { c -> { onCollection(c) } }
                )
            }
            if (index == 5 && data.genreCollections.isNotEmpty()) item(key = "genreChips") {
                val gs = data.genreCollections
                BrowseChips("Browse by genre", gs.map { it.title }) { onCollection(gs[it]) }
            }
        }
        if (data.rowsLoading && visible.isEmpty()) {
            item { SkeletonRow() }
            item { SkeletonRow(landscape = true) }
            item { SkeletonRow() }
        }
        if (data.loadFailed && !data.rowsLoading) item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Note("Couldn’t load the feed. Check your connection and try again.")
                BouncyButton("Retry", Ti.Refresh, { data.refreshHome() })
            }
        }
    }
    if (searching) SearchOverlay { SearchScreen(data, SearchScope.MOVIES, onBack = { searching = false }, onOpen = onOpen) }
    }
}

/**
 * The one tab title style (Movies, Anime, Live TV, Profile), drawn like the Reikai icon: heavy white lettering
 * over a red ink brush stroke, with a few splatter dots flicking off the end of it.
 */
@Composable
fun FlixScreenTitle(text: String, modifier: Modifier = Modifier) {
    var textW by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Box(
        modifier.drawBehind {
            if (textW <= 0) return@drawBehind
            val w = textW.toFloat().coerceAtMost(size.width)
            val thick = 7.5.dp.toPx()
            val y = size.height - 5.dp.toPx()
            val seed = text.hashCode()
            fun j(i: Int) = (((seed * 31 + i * 17) and 0xFF) / 255f) - 0.5f // stable jitter in -0.5..0.5
            // Tapered, slightly ragged brush stroke: thick at the start, drying out towards the end.
            val top = androidx.compose.ui.graphics.Path()
            val steps = 14
            top.moveTo(0f, y)
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val x = t * w * 0.94f
                val h = thick * (1f - 0.75f * t * t) * (0.85f + 0.3f * (j(i) + 0.5f))
                top.lineTo(x, y - h / 2f + j(i + 40) * 1.6f.dp.toPx())
            }
            for (i in steps downTo 0) {
                val t = i / steps.toFloat()
                val x = t * w * 0.94f
                val h = thick * (1f - 0.75f * t * t) * (0.85f + 0.3f * (j(i + 20) + 0.5f))
                top.lineTo(x, y + h / 2f + j(i + 60) * 1.6f.dp.toPx())
            }
            top.close()
            drawPath(top, ReikaiRed.copy(alpha = 0.95f))
            // Splatter off the end, as in the icon.
            val sx = w * 0.94f
            drawCircle(ReikaiRed, 2.3f.dp.toPx(), Offset(sx + 5.dp.toPx(), y - 4.dp.toPx() + j(1) * 2.dp.toPx()))
            drawCircle(ReikaiRed, 1.5f.dp.toPx(), Offset(sx + 11.dp.toPx(), y + 1.dp.toPx() + j(2) * 2.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.9f), 1.1f.dp.toPx(), Offset(sx + 8.dp.toPx(), y - 8.dp.toPx() + j(3) * 1.5f.dp.toPx()))
        }
    ) {
        Text(
            text, Modifier.padding(bottom = 3.dp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            onTextLayout = { textW = it.size.width },
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.Black,
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 6f)
            )
        )
    }
}

/**
 * Top bar shared by the feed tabs (34dp logo, 25sp title, 42dp buttons), the tab name on the left and the actions on
 * the right. It eases in when a tab opens (slide + fade, buttons popping in one after
 * another) and the title cross-fades with a small vertical slide when it changes. The fade behind it comes from
 * [ProgressiveBlurEdge].
 */
@Composable
fun FlixTopBar(
    title: String, progress: Float,
    modifier: Modifier = Modifier, scrollPx: () -> Int = { 0 }, leading: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    // 0 → 1 once, when the bar first appears; drives the entrance of the bar, the logo and the buttons.
    val enter = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { enter.animateTo(1f, tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val actionsPop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(140)
        actionsPop.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassButtonSize provides 42.dp) {
        Row(
            modifier.fillMaxWidth()
                // Scrolls away with the list (and fades as it leaves); comes straight back when you return to the top.
                .graphicsLayer {
                    val s = scrollPx().coerceAtLeast(0).toFloat()
                    translationY = -s - (1f - enter.value) * 14.dp.toPx()
                    alpha = (1f - s / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f) * enter.value
                }
                .statusBarsPadding()
                .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
            else {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(com.raman.coverflix.R.drawable.reikai_logo), null,
                    Modifier.size(34.dp).graphicsLayer {
                        val s = 0.7f + 0.3f * enter.value
                        scaleX = s; scaleY = s; rotationZ = (1f - enter.value) * -12f
                    }
                )
                Spacer(Modifier.width(10.dp))
            }
            // Title: cross-fade with a short vertical slide.
            androidx.compose.animation.AnimatedContent(
                targetState = title, modifier = Modifier.weight(1f), label = "topBarTitle",
                transitionSpec = {
                    (fadeIn(tween(260, delayMillis = 60)) + slideInVertically(tween(300)) { it / 3 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(200)) { -it / 3 })
                }
            ) { current -> FlixScreenTitle(current, Modifier.fillMaxWidth()) }
            Row(
                Modifier.graphicsLayer {
                    val s = 0.6f + 0.4f * actionsPop.value
                    scaleX = s; scaleY = s; alpha = actionsPop.value.coerceIn(0f, 1f)
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) { actions() }
        }
    }
}

@Composable
private fun ContinueRow(data: AppData, onOpen: (Title) -> Unit) {
    Column(Modifier.padding(top = FlixDims.sectionGap)) {
        SectionHeaderRow("Continue watching")
        LazyRow(
            contentPadding = PaddingValues(horizontal = FlixDims.screenPad),
            horizontalArrangement = Arrangement.spacedBy(FlixDims.cardGap)
        ) {
            items(data.progress.toList(), key = { it.id }) { p ->
                val left = ((p.dur - p.pos) / 60_000).toInt().coerceAtLeast(1)
                LandscapeCard(
                    p.title, { onOpen(p.title) }, progress = p.fraction,
                    caption = "${p.label.ifBlank { kindLabel(p.title.kind) }} • ${left}m left",
                    onLongClick = { data.removeProgress(p) }
                )
            }
        }
    }
}

/** The 3-dot action row of a hero card: same widget as the details page (primary button + "···" that slides out the rest). */
@Composable
private fun heroActions(t: Title, data: AppData): List<DetailAction> {
    val saved = data.isWatched(t)
    return buildList {
        val myStatus = data.statusOf(t)
        add(
            DetailAction(
                myStatus?.let { "My list: ${it.label}" } ?: "Add to my list",
                myStatus?.let { listStatusIcon(it) } ?: Ti.Plus, saved
            ) { data.listTarget = t }
        )
        if (t.kind == Kind.ANIME) {
            val tr = data.trackFor(t)
            add(DetailAction(if (tr != null) "On your list: ${tr.status.label}" else "Add to AniList / MyAnimeList", Ti.ListCheck, tr != null) {
                data.trackTarget = t
            })
        }
    }
}

@Composable
fun HeroPager(
    items: List<Title>, height: Dp, stretch: HeroStretchState, scrollOffset: () -> Int, pager: PagerState,
    data: AppData, onOpen: (Title) -> Unit, preferPoster: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val active = LocalRouteActive.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box(
        Modifier.fillMaxWidth()
            .heroStretchHeight(height) { stretch.stretchPx }
            .graphicsLayer { clip = true }
    ) {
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
        val heroBuzz = rememberHaptic()
        val heroDragged = pager.interactionSource.collectIsDraggedAsState()
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage }.drop(1).collect { if (heroDragged.value) heroBuzz(Haptic.TICK) }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val t = items[page.coerceAtMost(items.lastIndex)]
            val picture = if (preferPoster) t.poster ?: t.backdrop else t.backdrop ?: t.poster
            // clipToBounds: the parallax / zoomed picture must never paint over the neighbouring hero card
            Box(Modifier.fillMaxSize().clipToBounds()) {
                AsyncImage(
                    model = picture, contentDescription = t.name,
                    contentScale = ContentScale.Crop,
                    alignment = if (picture == t.backdrop && !preferPoster) Alignment.Center else Alignment.TopCenter,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(height)
                        .heroStretchZoom { stretch.stretchPx }
                        .graphicsLayer {
                            // The picture trails the page while swiping and drifts slower than the list.
                            val d = (page - pager.currentPage) - pager.currentPageOffsetFraction
                            translationX = -d * size.width * 0.3f
                            translationY = scrollOffset() * 0.5f
                            scaleX = 1.05f; scaleY = 1.05f
                        }
                )
                // status-bar scrim
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(150.dp)
                        .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent))
                )
                // long, soft fade into the page background
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.56f)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.3f to cs.background.copy(alpha = 0.14f),
                                0.55f to cs.background.copy(alpha = 0.5f),
                                0.78f to cs.background.copy(alpha = 0.88f),
                                1f to cs.background
                            )
                        )
                )
                Column(Modifier.align(Alignment.BottomStart).padding(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = 42.dp)) {
                    var logo by remember(t.key) { mutableStateOf(com.raman.coverflix.data.Tmdb.cachedLogo(t)) }
                    LaunchedEffect(t.key, data.tmdbKey) {
                        if (logo == null && data.tmdbKey.isNotBlank() && !com.raman.coverflix.data.Tmdb.logoKnown(t)) {
                            logo = com.raman.coverflix.data.Tmdb.logo(data.tmdbKey, t)
                        }
                    }
                    if (logo != null) {
                        AsyncImage(
                            model = logo, contentDescription = t.name,
                            contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                            modifier = Modifier.padding(top = 12.dp).height(84.dp).widthIn(max = 260.dp)
                        )
                    } else Text(
                        t.name, Modifier.padding(top = 10.dp), color = Color.White,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp,
                            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 3f), 16f)
                        ),
                        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    // meta line under the title: NEW / list status badges, rating chip, then type · year
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val tag = when {
                            t.isUpcoming -> "COMING SOON"
                            t.isNew -> "NEW"
                            else -> null
                        }
                        if (tag != null) {
                            Text(
                                tag, Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50)).background(cs.primary)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                color = cs.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black
                            )
                        }
                        val tr = if (t.kind == Kind.ANIME) data.trackFor(t) else null
                        if (tr != null) {
                            Text(
                                tr.status.label.uppercase(),
                                Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold
                            )
                        }
                        rememberShownRating(t)?.let { r ->
                            Row(
                                Modifier.padding(end = 10.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (r.imdb) ImdbBadge(r.value) else {
                                    Icon(Ti.Star, null, Modifier.size(13.dp), tint = cs.tertiary)
                                    Text(
                                        "%.1f".format(r.value), Modifier.padding(start = 4.dp), color = Color.White,
                                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        val meta = listOf(kindLabel(t.kind), t.year).filter { it.isNotBlank() }.joinToString("  ·  ")
                        Text(
                            meta, Modifier.weight(1f, fill = false), color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (t.overview.isNotBlank()) {
                        Text(
                            t.overview, Modifier.padding(top = 12.dp).widthIn(max = 460.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = Color.White.copy(alpha = 0.66f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Light
                        )
                    }
                    DetailActionRow(
                        "View details", null, { onOpen(t) }, heroActions(t, data),
                        Modifier.padding(top = 18.dp)
                    )
                }
            }
        }
        if (items.size > 1) HeroDots(
            count = items.size, current = pager.currentPage, running = active && FlixUiPrefs.heroAutoPlay && !pager.isScrollInProgress,
            onSelect = { i -> scope.launch { pager.animateScrollToPage(i) } },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
        )
    }
}

/**
 * Hero page indicator: a dark glass capsule. Inactive pages are small dots; the current page stretches into a pill
 * whose white fill sweeps across in step with the auto-advance timer. Tap a dot to jump to that page.
 */
@Composable
private fun HeroDots(count: Int, current: Int, running: Boolean, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val fill = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(current, running) {
        fill.snapTo(0f)
        if (running) fill.animateTo(1f, androidx.compose.animation.core.tween(6_500, easing = androidx.compose.animation.core.LinearEasing))
        else fill.snapTo(1f)
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.32f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { i ->
            val on = current == i
            val w by animateDpAsState(if (on) 26.dp else 6.dp, androidx.compose.animation.core.spring(0.78f, 420f), label = "dotW")
            val a by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0.38f, androidx.compose.animation.core.tween(240), label = "dotA")
            Box(
                Modifier.width(w).height(6.dp).clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = if (on) 0.28f else a))
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { onSelect(i) }
            ) {
                if (on) Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).clip(RoundedCornerShape(50)).background(Color.White))
            }
        }
    }
}
