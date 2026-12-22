@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.MutableFloatState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Text
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.StreamLang
import com.raman.coverflix.data.Title
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where the video is on screen.
 *  - [INLINE]: the watch page. Video on top (16:9), details, sources and episodes underneath.
 *  - [FULL]: landscape, immersive, the full control set.
 *  - [MINI]: a bar docked above the bottom navigation; the app stays fully usable behind it.
 */
internal enum class WatchMode { INLINE, FULL, MINI }

/**
 * One viewing session. The engine (PlayerScreen) publishes what is going on into it, the three presentations (watch page,
 * full screen, mini bar) read it, and the page talks back through the two request fields. It outlives every mode change,
 * so going full screen or minimising never restarts the stream.
 */
@Stable
internal class WatchSession(
    val url: String, val title: String, val ctx: PlayCtx?, val startAt: Long,
    /** Load the stream but don't start it (the paused mini player shown after a fresh launch). */
    startPaused: Boolean = false
) {
    var mode by mutableStateOf(WatchMode.INLINE)
    /** True until the viewer presses Play: every player built for this session (failover included) starts paused. */
    var holdPaused by mutableStateOf(startPaused)
    /** Last known position of the stream on screen, and whether it was playing when the app went away. */
    @Volatile var lastPos: Long = startAt
    @Volatile var resumePlaying: Boolean = !startPaused
    /** Filler episodes passed over to reach the episode now loading; the player announces it once. */
    @Volatile var fillerSkipped: Int = 0

    /** The same session rebuilt for a new activity in the same process: same stream, second, mode and corner. */
    fun rebuilt(): WatchSession = WatchSession(nowUrl, title, now, lastPos, startPaused = !resumePlaying).also {
        it.mode = mode
        it.corner = corner
    }

    /** Docking corner of the mini player: bit 0 = right, bit 1 = bottom (3 = bottom-right). */
    var corner by mutableIntStateOf(3)

    // Published by the engine.
    var player by mutableStateOf<ExoPlayer?>(null)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(true)
    var ready by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var videoHeight by mutableIntStateOf(0)
    var now by mutableStateOf(ctx)
    var nowUrl by mutableStateOf(url)
    var episodes by mutableStateOf<PlayerEpisodes?>(null)
    var about by mutableStateOf(PlayerAbout())

    // Requests from the watch page to the engine: a panel name (SOURCES, AUDIO, SUBTITLES, SPEED, SLEEP, EXTERNAL, MORE, PIP) or an episode.
    var panelRequest by mutableStateOf<String?>(null)
    var episodeRequest by mutableStateOf<PlayerEpisode?>(null)
}

/** Extra bottom room screens should leave while the mini bar is showing, so the last row is never hidden behind it. */
internal val LocalMiniInset = compositionLocalOf { 0.dp }

private val MiniMargin = 12.dp
/** The mini player is a slim bar: the picture on the left, the title in the rest, play and close on the right. */
private val MiniBarHeight = 60.dp
private val MiniBarPad = 6.dp
private val MiniBarShape = RoundedCornerShape(22.dp)

/**
 * Hosts the player for the whole session. The player composable keeps one position in the tree, and only its size and
 * place change between the three modes, so the stream is never rebuilt when the viewer expands, minimises or rotates.
 *
 * Back: full screen → watch page → mini player. Swipe the video down to minimise, up to go full screen. The mini player
 * is a small floating video: drag it to any corner, tap to expand, fling it off the screen edge (or press ✕) to close.
 */
@Composable
internal fun WatchOverlay(
    session: WatchSession, data: AppData, miniBottom: Dp, glass: com.raman.coverflix.ui.glass.backdrops.LayerBackdrop?,
    onClose: () -> Unit, onOpenTitle: (Title) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val mode = session.mode
    val full = mode == WatchMode.FULL
    val inPip = PipHost.inPip
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val listState = rememberLazyListState()

    // 1 = open (page or full screen), 0 = minimised. A new session grows out of its mini corner.
    val open = remember(session) { Animatable(0f) }
    LaunchedEffect(mode) {
        open.animateTo(if (mode == WatchMode.MINI) 0f else 1f, spring(dampingRatio = 1f, stiffness = 380f))
    }
    // Where the mini player has been dragged to, relative to its docked corner.
    val ox = remember(session) { Animatable(0f) }
    val oy = remember(session) { Animatable(0f) }

    // Sideways swipe on the mini player, shared by the bar and the picture drawn over it.
    val slide = remember(session) { mutableFloatStateOf(0f) }

    val collapse: () -> Unit = {
        session.mode = if (session.mode == WatchMode.FULL) WatchMode.INLINE else WatchMode.MINI
    }
    // Registered before the player, so the player's own panels and dialogs get Back first.
    BackHandler(enabled = mode != WatchMode.MINI) { collapse() }

    // Orientation and system bars follow the mode.
    DisposableEffect(mode, phone) {
        val w = activity?.window
        if (activity != null && w != null) {
            runCatching {
                val c = WindowCompat.getInsetsController(w, w.decorView)
                when (mode) {
                    WatchMode.FULL -> {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        c.hide(WindowInsetsCompat.Type.systemBars())
                    }
                    WatchMode.INLINE -> {
                        activity.requestedOrientation =
                            if (phone) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        c.show(WindowInsetsCompat.Type.systemBars())
                    }
                    WatchMode.MINI -> {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        c.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
                if (mode != WatchMode.FULL) {
                    keepBarIconsLight(w)
                    // A brightness swipe in full screen only lasts for full screen.
                    val lp = w.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    w.attributes = lp
                }
            }
        }
        onDispose { }
    }
    // Session over: hand the window back exactly as it was.
    DisposableEffect(Unit) {
        onDispose {
            val w = activity?.window
            if (activity != null && w != null) runCatching {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
                WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars())
                keepBarIconsLight(w)
            }
        }
    }
    // The screen stays on while something is playing, in every mode.
    DisposableEffect(session.playing) {
        val w = activity?.window
        if (session.playing) w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    // Turning the phone sideways on the watch page goes full screen, like every video app. After leaving full screen
    // the phone has to come back upright once before it can trigger again, so Back never bounces straight back in.
    DisposableEffect(mode, phone) {
        if (mode != WatchMode.INLINE || !phone) return@DisposableEffect onDispose { }
        var armed = false
        var since = 0L
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                val upright = o <= 30 || o >= 330
                val sideways = o in 60..120 || o in 240..300
                if (upright) { armed = true; since = 0L }
                else if (sideways && armed) {
                    val autoRotate = runCatching {
                        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                    }.getOrDefault(false)
                    if (!autoRotate) { since = 0L; return }
                    val t = android.os.SystemClock.elapsedRealtime()
                    if (since == 0L) since = t
                    else if (t - since > 600L) { since = 0L; armed = false; session.mode = WatchMode.FULL }
                } else since = 0L
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pxW = with(density) { maxWidth.toPx() }
        val pxH = with(density) { maxHeight.toPx() }
        val sTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val sBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val inlineH = minOf(maxWidth * 9f / 16f, maxHeight * 0.62f)
        val topPx = with(density) { sTop.toPx() }
        val inlineHpx = with(density) { inlineH.toPx() }
        val miniHpx = with(density) { (MiniBarHeight - MiniBarPad * 2).toPx() }
        val miniWpx = miniHpx * 16f / 9f
        val marginPx = with(density) { MiniMargin.toPx() }
        val padPx = with(density) { MiniBarPad.toPx() }
        val barHpx = with(density) { MiniBarHeight.toPx() }
        val bottomPx = with(density) { (sBottom + miniBottom).toPx() }
        // Always docked: full width above the bottom bar, the video inset at its left end.
        @Suppress("UNUSED_PARAMETER") fun baseX(corner: Int) = marginPx + padPx
        @Suppress("UNUSED_PARAMETER") fun baseY(corner: Int) = pxH - bottomPx - marginPx - barHpx + padPx
        val dockY = baseY(session.corner)
        val travelPx = (dockY - topPx).coerceAtLeast(1f)

        val pageShown by remember { derivedStateOf { open.value > 0.001f } }

        // ── Watch page: everything under the video ──
        if (!full && !inPip && pageShown) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val p = open.value.coerceIn(0f, 1f)
                        alpha = p
                        translationY = (1f - p) * 48.dp.toPx()
                    }
                    .background(cs.background)
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                WatchPage(session, data, listState, topInset = sTop + inlineH, onOpenTitle = onOpenTitle)
            }
        }

        // ── The player: same place in the tree in every mode, only its rectangle changes ──
        val place: Modifier = if (full || inPip) Modifier.fillMaxSize() else Modifier
            .offset {
                val p = open.value.coerceIn(0f, 1f)
                val mx = baseX(session.corner) + ox.value
                val my = baseY(session.corner) + oy.value
                IntOffset(((mx + slide.floatValue) * (1f - p)).roundToInt(), (my + (topPx - my) * p).roundToInt())
            }
            .layout { m, _ ->
                val p = open.value.coerceIn(0f, 1f)
                val w = (miniWpx + (pxW - miniWpx) * p).roundToInt().coerceAtLeast(1)
                val h = (miniHpx + (inlineHpx - miniHpx) * p).roundToInt().coerceAtLeast(1)
                val pl = m.measure(Constraints.fixed(w, h))
                layout(w, h) { pl.place(0, 0) }
            }
        val gestures: Modifier = when {
            inPip || full -> Modifier
            mode == WatchMode.MINI -> Modifier
            else -> Modifier.pointerInput(session, travelPx) {
                var cur = 1f
                var up = 0f
                val rise = 72.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { cur = open.value; up = 0f },
                    onDragEnd = {
                        when {
                            cur < 0.8f -> session.mode = WatchMode.MINI
                            up > rise && cur > 0.98f -> session.mode = WatchMode.FULL
                            else -> scope.launch { open.animateTo(1f, spring(dampingRatio = 1f, stiffness = 500f)) }
                        }
                    },
                    onDragCancel = { scope.launch { open.animateTo(1f, spring(dampingRatio = 1f, stiffness = 500f)) } }
                ) { change, dy ->
                    change.consume()
                    if (dy < 0f && cur >= 0.999f) up -= dy
                    cur = (cur - dy / travelPx).coerceIn(0f, 1f)
                    val target = cur
                    scope.launch { open.snapTo(target) }
                }
            }
        }
        // The bar itself sits behind the video, which is placed over its left end. It goes as the page opens.
        val barShown by remember { derivedStateOf { open.value < 0.98f } }
        if (!full && !inPip && barShown) MiniBar(
            session, glass, onClose, slide,
            Modifier.align(Alignment.BottomStart)
                .padding(start = MiniMargin, end = MiniMargin, bottom = sBottom + miniBottom + MiniMargin)
                .graphicsLayer { alpha = (1f - open.value * 2.2f).coerceIn(0f, 1f) }
        )
        Box(
            place
                .graphicsLayer {
                    val p = open.value.coerceIn(0f, 1f)
                    alpha = if (full || inPip) 1f
                    else 1f - (kotlin.math.abs(slide.floatValue) / (96.dp.toPx() * 3f)).coerceIn(0f, 1f) * (1f - p)
                    if (!full && !inPip && p < 0.999f) {
                        shape = RoundedCornerShape((16f * (1f - p)).dp)
                        clip = true
                    }
                }
                .background(Color.Black)
                .then(gestures)
        ) {
            PlayerScreen(session, data, collapse)
            // Over the picture while minimised, so a tap or swipe there acts like one on the bar.
            if (mode == WatchMode.MINI && !inPip) Box(
                Modifier.fillMaxSize()
                    .pointerInput(session) { detectTapGestures(onTap = { session.mode = WatchMode.INLINE }) }
                    .miniSwipe(session, slide, onClose)
            )
        }
    }
}

/** Swipe sideways to dismiss the mini player; a short swipe springs back. */
private fun Modifier.miniSwipe(key: Any, slide: MutableFloatState, onClose: () -> Unit): Modifier = pointerInput(key) {
    detectHorizontalDragGestures(
        onDragEnd = { if (kotlin.math.abs(slide.floatValue) > 96.dp.toPx()) onClose() else slide.floatValue = 0f },
        onDragCancel = { slide.floatValue = 0f }
    ) { change, dx -> change.consume(); slide.floatValue += dx }
}

/**
 * The slim mini player, like a modern video app's: a glass bar with the picture (drawn by the player, placed over the
 * left end) and, in the rest, the title with its episode, then play / pause and close. A hairline of progress runs along
 * the bottom. Tap it to open the player, swipe it sideways to dismiss.
 */
@Composable
private fun MiniBar(
    session: WatchSession, glass: com.raman.coverflix.ui.glass.backdrops.LayerBackdrop?, onClose: () -> Unit,
    slide: MutableFloatState, modifier: Modifier
) {
    val cs = MaterialTheme.colorScheme
    val prog by animateFloatAsState(session.progress, tween(450), label = "miniProg")
    val videoW = (MiniBarHeight - MiniBarPad * 2) * 16f / 9f
    val dismissPx = with(LocalDensity.current) { 96.dp.toPx() }
    val toggle: () -> Unit = {
        val p = session.player
        if (p != null) {
            if (p.isPlaying) p.pause() else {
                if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
                p.play()
            }
        }
    }
    val surface = if (glass != null) Modifier.topGlass(glass, MiniBarShape, tint = Color(0xFF121212).copy(alpha = 0.46f))
        else Modifier.clip(MiniBarShape).background(Color(0xE61C1C1E))
    Box(
        modifier.fillMaxWidth().height(MiniBarHeight)
            .graphicsLayer { translationX = slide.floatValue; alpha = alpha * (1f - (kotlin.math.abs(slide.floatValue) / (dismissPx * 3f)).coerceIn(0f, 1f)) }
            .then(surface)
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), MiniBarShape)
            .clickable { session.mode = WatchMode.INLINE }
            .miniSwipe(session, slide, onClose)
    ) {
        Row(Modifier.fillMaxSize().padding(start = MiniBarPad + videoW + 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    session.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                )
                episodeCode(session.ctx)?.let {
                    Text(it, color = Color.White.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                }
            }
            Box(Modifier.size(44.dp).bounceClick(toggle).clip(CircleShape), Alignment.Center) {
                if (session.buffering && !session.ready) FlixSpinner(Modifier.size(24.dp), Color.White, strokeWidth = 2.dp)
                else Icon(if (session.playing) Ti.Pause else Ti.Play, if (session.playing) "Pause" else "Play", Modifier.size(24.dp), tint = Color.White)
            }
            Box(Modifier.size(44.dp).bounceClick(onClose).clip(CircleShape), Alignment.Center) {
                Icon(Ti.X, "Close player", Modifier.size(24.dp), tint = Color.White)
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp).fillMaxWidth().height(2.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(prog.coerceIn(0f, 1f)).fillMaxHeight().background(cs.primary))
        }
    }
}

/** "S1E3" for a label of "Show · S1E3"; null when the label adds nothing to the title. */
private fun episodeCode(ctx: PlayCtx?): String? {
    if (ctx == null) return null
    val name = ctx.title.name
    return ctx.label.removePrefix("$name · ").removePrefix(name).trim().takeIf { it.isNotBlank() }
}

private fun qualityLabel(h: Int): String = when {
    h >= 2160 -> "4K"
    h >= 1080 -> "1080p"
    h >= 720 -> "720p"
    h >= 480 -> "480p"
    else -> "${h}p"
}

// ─────────────────────────────── Watch page ───────────────────────────────

/**
 * Everything under the inline video, laid out like the details page: title and episode, rating / year / runtime / status
 * pills, what is playing (quality, source, language), quick actions, Up next, the story, every episode, trailers, cast,
 * relations, "More like this" and the info table.
 */
@Composable
private fun WatchPage(
    session: WatchSession, data: AppData, listState: LazyListState, topInset: Dp, onOpenTitle: (Title) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val c = session.now
    val t = c?.title
    val about = session.about
    val detail = about.detail
    val eps = session.episodes
    val live = c == null
    val isShow = c != null && (c.streamType == "series" || c.streamType == "anime")
    val nextEp = if (c != null && eps != null) eps.next(c.videoId) else null
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val canSwitch = c != null && c.streamType.isNotBlank()
    val canDownload = c != null && session.nowUrl.startsWith("http") && !session.nowUrl.startsWith("http://127.0.0.1")
    val ask: (String) -> Unit = { name -> if (session.player != null) session.panelRequest = name }
    val play: (PlayerEpisode) -> Unit = { e ->
        FlixHaptics.perform(view, Haptic.CLICK)
        session.player?.pause()
        session.episodeRequest = e
    }
    val openUrl: (String) -> Unit = { u ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val pad = 20.dp
    val pageScope = rememberCoroutineScope()
    var compact by remember { mutableStateOf(compactEpisodes(context)) }
    val overview = t?.overview.orEmpty()
    val genres = detail?.genres.orEmpty()
    val hasEpisodes = isShow && eps != null && (eps.shown.isNotEmpty() || eps.loading || eps.tabs.isNotEmpty())
    // Index of the "Episodes" header in the list below (title, actions, up next?, autoplay?, about?).
    val episodesIndex = 2 + (if (nextEp != null) 1 else 0) + (if (isShow) 1 else 0) +
        (if (overview.isNotBlank() || genres.isNotEmpty()) 1 else 0)

    // Episode search and filters; a new season starts clean, on the range that holds what is playing.
    val listed = eps?.shown.orEmpty()
    val playingAt = listed.indexOfFirst { c != null && it.request.id == c.videoId }
    val filter = rememberEpisodeFilter(Triple(eps?.selected, c?.title?.key, listed.isEmpty()), playingAt)
    // Position stands in for the number where a list has none (or repeats them, as specials do).
    val numbered = listed.all { it.number > 0 } && listed.map { it.number }.distinct().size == listed.size
    val labels = listed.withIndex().associate { (i, e) -> e.request.id to (if (numbered) e.number else i + 1) }
    val found = filter.arrange(listed, { labels[it.request.id] ?: it.number }, { it.name }, { it.filler })

    FlixLazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(top = topInset).imePadding(),
        contentPadding = PaddingValues(bottom = navBottom + 36.dp)
    ) {
        // Title block.
        item {
            Column(Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 16.dp)) {
                Text(
                    t?.name ?: session.title, color = cs.onSurface, fontSize = 22.sp, lineHeight = 27.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                val ep = listOfNotNull(episodeCode(c), about.episodeTitle).joinToString("  •  ")
                if (ep.isNotBlank()) Text(
                    ep, Modifier.padding(top = 4.dp), color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (t != null) {
                    val meta = listOfNotNull(
                        t.year.takeIf { it.isNotBlank() }, detail?.runtime?.takeIf { it.isNotBlank() },
                        (detail?.status?.takeIf { it.isNotBlank() } ?: t.status).takeIf { it.isNotBlank() }
                    )
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        rememberShownRating(t)?.let { r ->
                            if (r.imdb) ImdbBadge(r.value) else RatingPill(r.value)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(meta.joinToString("  •  "), color = cs.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    Modifier.padding(top = 12.dp).bleedHorizontally(pad).horizontalScroll(rememberScrollState()).padding(horizontal = pad),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    if (live) WpTag("LIVE", null, accent = true)
                    if (session.videoHeight > 0) WpTag(qualityLabel(session.videoHeight), null, accent = true)
                    c?.source?.takeIf { it.isNotBlank() }?.let { WpTag(it, Ti.Server) }
                    c?.language?.let { StreamLang.of(it) }?.takeIf { it != StreamLang.ANY }?.let { WpTag(it.label, Ti.AudioTrack) }
                    if (session.failed) WpTag("Can’t play", Ti.InfoCircle, accent = true)
                }
                detail?.tagline?.takeIf { it.isNotBlank() }?.let {
                    Text(it, Modifier.padding(top = 12.dp), color = cs.onSurfaceVariant, fontSize = 13.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                }
            }
        }

        // Quick actions.
        item {
            Row(
                Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()).padding(horizontal = pad),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WpAction(Ti.Maximize, "Full screen") { session.mode = WatchMode.FULL }
                if (hasEpisodes) WpAction(Ti.LayoutGrid, "Episodes") {
                    FlixHaptics.perform(view, Haptic.TICK)
                    pageScope.launch { runCatching { listState.animateScrollToItem(episodesIndex) } }
                }
                if (canSwitch) WpAction(Ti.Server, "Sources") { ask("SOURCES") }
                WpAction(Ti.AudioTrack, "Audio") { ask("AUDIO") }
                WpAction(Ti.Captions, "Subtitles") { ask("SUBTITLES") }
                WpAction(Ti.Gauge, "Speed") { ask("SPEED") }
                WpAction(Ti.PictureInPicture, "Pop out") { ask("PIP") }
                WpAction(Ti.Moon, "Sleep timer") { ask("SLEEP") }
                if (canDownload) WpAction(Ti.Download, "Download") { c?.let { DownloadStore.start(context, it, session.nowUrl) } }
                WpAction(Ti.ExternalLink, "External player") { ask("EXTERNAL") }
                if (t != null) WpAction(Ti.InfoCircle, "Details") { onOpenTitle(t) }
            }
        }

        // Up next + autoplay.
        if (nextEp != null) item {
            val still = nextEp.still ?: t?.backdrop ?: t?.poster
            Row(
                Modifier.padding(start = pad, end = pad, top = 18.dp).fillMaxWidth().clip(FlixCardShape)
                    .background(cs.surfaceContainer).clickable { play(nextEp) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(112.dp).height(63.dp).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh), Alignment.Center) {
                    if (still != null) AsyncImage(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                        Icon(Ti.Play, null, Modifier.size(16.dp), tint = Color.White)
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("UP NEXT", color = cs.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp)
                    Text(nextEp.code, Modifier.padding(top = 2.dp), color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(nextEp.name, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (isShow) item {
            Row(Modifier.padding(horizontal = pad, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Autoplay next episode", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Plays the next episode when this one ends", color = cs.onSurfaceVariant, fontSize = 12.sp)
                }
                FlixToggle(
                    checked = PlayerPrefs.autoNext,
                    onCheckedChange = { checked ->
                        PlayerPrefs.updateAutoNext(v = checked)
                    }
                )
            }
        }

        if (isShow) item {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = pad, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-skip intros and outros", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Skips by itself 3 seconds after the skip button appears", color = cs.onSurfaceVariant, fontSize = 12.sp)
                    }
                    FlixToggle(checked = PlayerPrefs.autoSkip, onCheckedChange = { PlayerPrefs.updateAutoSkip(it) })
                }
                Row(Modifier.padding(horizontal = pad, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Skip filler episodes", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Passes over anime filler when moving to the next episode", color = cs.onSurfaceVariant, fontSize = 12.sp)
                    }
                    FlixToggle(checked = PlayerPrefs.autoSkipFiller, onCheckedChange = { PlayerPrefs.updateAutoSkipFiller(it) })
                }
            }
        }

        // The story.
        if (overview.isNotBlank() || genres.isNotEmpty()) item {
            var expanded by remember(t?.key) { mutableStateOf(false) }
            Column(
                Modifier.padding(start = pad, end = pad, top = 8.dp).fillMaxWidth().clip(FlixCardShape)
                    .background(cs.surfaceContainer).clickable { expanded = !expanded }.animateContentSize().padding(18.dp)
            ) {
                Text("About", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (overview.isNotBlank()) Text(
                    overview, Modifier.padding(top = 6.dp), color = cs.onSurface, fontSize = 14.sp, lineHeight = 21.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis
                )
                if (genres.isNotEmpty()) Row(
                    Modifier.padding(top = 10.dp).bleedHorizontally(18.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) { genres.forEach { WpTag(it, null) } }
                if (overview.length > 180) Text(
                    if (expanded) "Show less" else "More", Modifier.padding(top = 8.dp), color = cs.onSurface,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        // Every episode of the show.
        if (hasEpisodes && eps != null) {
            item {
                Row(Modifier.padding(start = pad, end = pad, top = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("Episodes", Modifier.padding(top = 22.dp, bottom = 12.dp))
                    if (eps.shown.isNotEmpty()) Text("  ${eps.shown.size}", Modifier.padding(top = 10.dp), color = cs.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (eps.tabs.isNotEmpty()) item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    items(eps.tabs) { tab -> PlChip(tab.name, tab.id == eps.selected, { eps.select(tab.id) }) }
                }
            }
            if (eps.shown.isNotEmpty()) item {
                EpisodeBar(
                    filter, found, compact,
                    { compact = it; saveCompactEpisodes(context, it); FlixHaptics.perform(view, Haptic.TICK) },
                    Modifier.padding(start = pad, end = pad, bottom = 10.dp), hasFiller = listed.any { it.filler }
                )
            }
            if (eps.shown.isNotEmpty() && found.shown.isEmpty()) item {
                Text("No episodes match.", Modifier.padding(horizontal = pad, vertical = 16.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
            }
            if (eps.shown.isEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), Alignment.Center) {
                    if (eps.loading) FlixSpinner(Modifier.size(30.dp), strokeWidth = 2.5.dp)
                    else Text("No episodes found", color = cs.onSurfaceVariant, fontSize = 14.sp)
                }
            } else if (compact) item {
                // Numbered boxes; the one playing is filled with the accent colour.
                EpisodeGrid(
                    found.shown.map { labels.getValue(it.request.id) }, current = labels[c?.videoId], box = 50.dp,
                    modifier = Modifier.padding(horizontal = pad, vertical = 4.dp)
                ) { n -> found.shown.firstOrNull { labels[it.request.id] == n }?.let { e -> if (c == null || e.request.id != c.videoId) play(e) } }
            } else items(found.shown) { e ->
                val now = c != null && e.request.id == c.videoId
                WpEpisodeRow(e, now, t?.backdrop ?: t?.poster) { if (!now) play(e) }
            }
        }

        // Trailers.
        detail?.videos?.takeIf { it.isNotEmpty() }?.let { vids ->
            item {
                SectionHeader("Trailers", Modifier.padding(start = pad, top = 26.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(vids) { v ->
                        Column(Modifier.width(236.dp).bounceClick(Haptic.CLICK) { openUrl(v.url) }) {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh),
                                Alignment.Center
                            ) {
                                AsyncImage(v.thumbnail, v.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                                    Icon(Ti.Play, "Play trailer", Modifier.size(24.dp), tint = Color.White)
                                }
                            }
                            Text(
                                v.name, Modifier.padding(top = 8.dp, start = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                            )
                            Text(v.type, Modifier.padding(start = 2.dp), color = cs.onSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Cast.
        detail?.cast?.takeIf { it.isNotEmpty() }?.let { cast ->
            item {
                SectionHeader("Cast", Modifier.padding(start = pad, top = 26.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(cast) { m ->
                        Column(Modifier.width(90.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(78.dp).clip(CircleShape).background(cs.surfaceContainerHighest), Alignment.Center) {
                                Text(
                                    m.name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() },
                                    color = cs.onSurface, fontSize = 22.sp, fontWeight = FontWeight.Black
                                )
                                if (m.photo != null) AsyncImage(m.photo, m.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                            CardCaption(
                                m.name, m.role.ifBlank { " " },
                                MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                Modifier.padding(top = 8.dp).fillMaxWidth(), TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // Related entries (anime).
        detail?.relations?.takeIf { it.isNotEmpty() }?.let { rel ->
            item {
                SectionHeader("Relations", Modifier.padding(start = pad, top = 26.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(rel) { (label, title) ->
                        Column(Modifier.width(112.dp).bounceClick { onOpenTitle(title) }) {
                            AsyncImage(
                                title.poster, title.name,
                                Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh),
                                contentScale = ContentScale.Crop
                            )
                            CardCaption(title.name, label, MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }

        // More like this.
        detail?.similar?.takeIf { it.isNotEmpty() }?.let { sim ->
            item {
                SectionRow(
                    "More like this", sim, onOpenTitle,
                    isSaved = { data.isWatched(it) }, onToggle = { data.toggleWatch(it) }
                )
            }
        }

        // Info table, as on the details page.
        item {
            val shownRating = if (t != null) rememberShownRating(t) else null
            val rows = buildList {
                detail?.info?.let { addAll(it) }
                if (t != null && detail?.info.isNullOrEmpty()) {
                    if (t.year.isNotBlank()) add("Year" to t.year)
                    (detail?.status?.takeIf { it.isNotBlank() } ?: t.status).takeIf { it.isNotBlank() }?.let { add("Status" to it) }
                    detail?.runtime?.takeIf { it.isNotBlank() }?.let { add("Runtime" to it) }
                }
                shownRating?.let { add((if (it.imdb) "IMDb rating" else "Rating") to "★ ${"%.1f".format(it.value)}") }
                detail?.genres?.takeIf { it.isNotEmpty() }?.let { add("Genres" to it.joinToString(", ")) }
            }.distinctBy { it.first }
            if (rows.isNotEmpty()) Column(Modifier.padding(horizontal = pad)) {
                SectionHeader("Details", Modifier.padding(top = 26.dp, bottom = 12.dp))
                Column(
                    Modifier.fillMaxWidth().clip(FlixCardShape).background(cs.surfaceContainer)
                ) {
                    rows.forEachIndexed { i, (label, value) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.Top) {
                            Text(label, Modifier.width(112.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
                            Text(value, Modifier.weight(1f), color = cs.onSurface, textAlign = TextAlign.End, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (i < rows.lastIndex) Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(cs.outlineVariant.copy(alpha = 0.35f)))
                    }
                }
            }
        }
    }
}

/** Small chip: quality, source, language, genre. [accent] = filled with the accent colour, otherwise flat grey. */
@Composable
private fun WpTag(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, accent: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(if (accent) cs.primary else cs.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(13.dp), tint = if (accent) cs.onPrimary else cs.onSurfaceVariant)
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = if (accent) cs.onPrimary else cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Icon + label pill in the quick-action row. */
@Composable
private fun WpAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.height(42.dp).bounceClick(onClick).clip(shape).background(cs.surfaceContainerHigh)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = cs.onSurface)
        Text(label, Modifier.padding(start = 8.dp), color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun WpEpisodeRow(e: PlayerEpisode, now: Boolean, fallbackArt: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val art = e.still ?: fallbackArt
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 2.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (now) cs.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(116.dp).height(65.dp).clip(RoundedCornerShape(10.dp)).background(cs.surfaceContainerHigh), Alignment.Center) {
            if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (now) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
                NowPlayingBars(cs.primary)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                if (now) "${e.code}  •  NOW PLAYING" else e.code, color = if (now) cs.primary else cs.onSurfaceVariant,
                fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
            Text(
                e.name, Modifier.padding(top = 2.dp), color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
