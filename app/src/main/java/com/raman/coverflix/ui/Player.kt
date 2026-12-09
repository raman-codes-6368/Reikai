@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AColor
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.raman.coverflix.cs.TorrentState
import com.raman.coverflix.cs.TorrentStreamer
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.SourceHealth
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.StreamLang
import com.raman.coverflix.data.SubtitleTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class Playing(val url: String, val ctx: PlayCtx?)

private enum class Panel { NONE, SPEED, TRACKS, QUALITY, SOURCES, EXTERNAL, SLEEP }

private enum class Fit(val label: String, val mode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

private data class Hud(val icon: ImageVector, val text: String, val fraction: Float? = null)

private val SpeedChoices = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
private val SubSizes = listOf("Small" to 0.04f, "Normal" to 0.0533f, "Large" to 0.07f, "Huge" to 0.09f)

/** Entry point. Magnet links are first turned into a local stream URL by the torrent streamer, then played normally. */
@Composable
fun PlayerScreen(url: String, title: String, ctx: PlayCtx?, data: AppData, onBack: () -> Unit) {
    val context = LocalContext.current
    var cur by remember(url, ctx) { mutableStateOf(Playing(url, ctx)) }
    // The next-best streams from the search that found this one. Failover walks this list, best first.
    val queue = remember(url, ctx) { ctx?.alternates.orEmpty().toMutableList() }
    val switchTo: (Stream, List<SubtitleTrack>) -> Unit = { st, extra ->
        val c = cur.ctx
        if (st.external) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(st.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else if (c != null) {
            queue.removeAll { it.url == st.url }
            cur = Playing(
                st.url, c.copy(headers = st.headers, subtitles = (st.subtitles + extra).distinctBy { it.url }, fileIdx = st.fileIdx, source = st.addon)
            )
        }
    }
    /**
     * The stream in front of the viewer can't start, died, or keeps stalling: remember that (so the ranker and the next
     * search avoid it) and move to the next-best one. Returns false when there is nothing left to move to.
     */
    val failover: (String) -> Boolean = failover@{ why ->
        val c = cur.ctx
        if (c != null) {
            SourceHealth.recordPlayback(c.source, false)
            SourceHealth.markBadUrl(cur.url)
        }
        val next = if (c != null && data.autoFailover) queue.firstOrNull { it.url != cur.url } else null
        if (next == null || c == null) return@failover false
        queue.remove(next)
        Toast.makeText(context, "That stream $why. Trying ${next.addon}…", Toast.LENGTH_SHORT).show()
        cur = Playing(
            next.url,
            c.copy(headers = next.headers, subtitles = (c.subtitles + next.subtitles).distinctBy { it.url }, fileIdx = next.fileIdx, source = next.addon)
        )
        true
    }
    val episodes = rememberPlayerEpisodes(cur.ctx, data)
    var pending by remember(url, ctx) { mutableStateOf<StreamReq?>(null) }
    val playEpisode: (PlayerEpisode) -> Unit = { pending = it.request }
    key(cur) {
        if (cur.url.startsWith("magnet:", true)) TorrentGate(cur.url, title, cur.ctx, data, onBack, switchTo, failover, episodes, playEpisode)
        else ExoPlayback(cur.url, title, cur.ctx, data, onBack, switchTo, failover, episodes, playEpisode)
    }
    pending?.let { req ->
        val showTitle = req.title ?: cur.ctx?.title ?: return@let
        StreamPickerSheet(data, req, showTitle, onClose = { pending = null }, auto = data.autoResolve,
            preset = cur.ctx?.let { StreamLang.of(it.language) }) { st, extraSubs, lang ->
            pending = null
            if (st.external) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(st.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            } else {
                val alternates = data.alternatesFor(req.type, req.id, req.episode, st, lang, showTitle.name)
                queue.clear()
                queue.addAll(alternates)
                cur = Playing(
                    st.url,
                    PlayCtx(
                        showTitle, req.id, req.label, st.headers, req.episode, (st.subtitles + extraSubs).distinctBy { it.url }, st.fileIdx,
                        streamType = req.type, source = st.addon, alternates = alternates, language = lang.code
                    )
                )
            }
        }
    }
}

@Composable
private fun TorrentGate(
    magnet: String, title: String, ctx: PlayCtx?, data: AppData, onBack: () -> Unit,
    onSwitch: (Stream, List<SubtitleTrack>) -> Unit, onFailover: (String) -> Boolean,
    episodes: PlayerEpisodes, onEpisode: (PlayerEpisode) -> Unit
) {
    val context = LocalContext.current
    var local by remember(magnet) { mutableStateOf<String?>(null) }
    var failure by remember(magnet) { mutableStateOf<String?>(null) }
    var state by remember(magnet) { mutableStateOf(TorrentState("finding")) }
    var attempt by remember(magnet) { mutableIntStateOf(0) }
    var sources by remember { mutableStateOf(false) }
    LaunchedEffect(magnet, attempt) {
        failure = null
        runCatching { TorrentStreamer.start(context, magnet, ctx?.fileIdx) { state = it } }
            .onSuccess { local = it }
            .onFailure {
                if (it !is kotlinx.coroutines.CancellationException) {
                    failure = it.message ?: "Couldn’t start this torrent"
                    // No peers / not enough seeders: don't make the viewer press a button, move on to the next stream.
                    onFailover("couldn’t find enough peers")
                }
            }
    }
    // The downloaded pieces are removed again as soon as the player is left.
    DisposableEffect(magnet) { onDispose { TorrentStreamer.stop() } }
    BackHandler(enabled = sources) { sources = false }
    val url = local
    if (url != null) {
        ExoPlayback(url, title, ctx, data, onBack, onSwitch, onFailover, episodes, onEpisode)
        return
    }
    val canSwitch = ctx != null && ctx.streamType.isNotBlank()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlayerLoading(
            ctx, title,
            status = when {
                failure != null -> "Can’t play this torrent"
                state.stage == "finding" -> "Finding peers…"
                else -> "Buffering ${(state.progress * 100).toInt()}%"
            },
            detail = when {
                failure != null -> failure
                state.stage != "finding" -> "${state.peers} peers · ${"%.1f".format(state.speedBps / 1_000_000.0)} MB/s"
                else -> null
            },
            spinning = failure == null, onBack = onBack
        ) {
            if (failure != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BouncyButton("Retry", null, { attempt++ })
                    if (canSwitch) BouncyButton("Other source", Ti.Server, { sources = true }, filled = false)
                }
            }
        }
        if (ctx != null && canSwitch) {
            PlayerSheet(sources, { sources = false }, tall = true) {
                StreamPickerContent(
                    data, StreamReq(ctx.streamType, ctx.videoId, ctx.label, ctx.episode), ctx.title,
                    { st, subs -> sources = false; onSwitch(st, subs) }, Modifier.fillMaxWidth().weight(1f), onClose = { sources = false }, currentUrl = magnet,
                    lang = StreamLang.of(ctx.language)
                )
            }
        }
    }
}

/** Backdrop + spinner shown until the first frame is ready. Same look for torrents and normal streams. */
@Composable
private fun PlayerLoading(
    ctx: PlayCtx?, title: String, status: String, detail: String?, spinning: Boolean, onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val art = ctx?.title?.backdrop ?: ctx?.title?.poster
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (art != null) AsyncImage(
            art, null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.34f }, contentScale = ContentScale.Crop
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (spinning) FlixSpinner(Modifier.size(52.dp), color = Color.White, strokeWidth = 3.5.dp)
            Text(status, Modifier.padding(top = 16.dp), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, Modifier.padding(top = 4.dp), color = Color(0xB3FFFFFF), style = MaterialTheme.typography.labelMedium)
            Box(Modifier.padding(top = 18.dp)) { actions() }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 26.dp, end = 28.dp)) {
            Text(
                ctx?.title?.name ?: title, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            subLabel(ctx)?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium) }
        }
        Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack)
        }
    }
}

/** "S1E2" under the title when the label is "Title · S1E2"; null when there is nothing extra to say. */
private fun subLabel(ctx: PlayCtx?): String? {
    if (ctx == null) return null
    val name = ctx.title.name
    return ctx.label.removePrefix("$name · ").removePrefix(name).trim().takeIf { it.isNotBlank() }
}

@Composable
private fun ExoPlayback(
    url: String, title: String, ctx: PlayCtx?, data: AppData, onBack: () -> Unit,
    onSwitch: (Stream, List<SubtitleTrack>) -> Unit, onFailover: (String) -> Boolean,
    episodes: PlayerEpisodes, onEpisode: (PlayerEpisode) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = context as? Activity
    val window = activity?.window

    var buffering by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var tick by remember { mutableIntStateOf(0) }

    // Engine: OkHttp + disk cache + tuned buffering (see PlayerEngine). Headers an addon asked for (referer, user-agent,
    // cookies…) are applied there too.
    val exo = remember(url) {
        PlayerEngine.build(context, url, ctx)
            .apply {
                val saved = if (ctx != null) DownloadStore.requestFor(context, url) else null
                val item = mediaItemFor(url, ctx)
                setMediaItem(
                    if (saved == null) item
                    else item.buildUpon().setMimeType(saved.mimeType).setStreamKeys(saved.streamKeys).build()
                )
                ctx?.let { c -> data.savedPosition(c).takeIf { it > 0 }?.let { seekTo(it) } }
                ctx?.language?.let { StreamLang.of(it).audio }?.takeIf { it.isNotBlank() }?.let {
                    trackSelectionParameters = trackSelectionParameters.buildUpon().setPreferredAudioLanguage(it).build()
                }
                setPlaybackSpeed(PlayerPrefs.speed)
                prepare()
                playWhenReady = true
            }
    }

    val retried = remember(exo) { intArrayOf(0) }
    val counted = remember(exo) { booleanArrayOf(false) }

    // Content time actually played this session (speed-adjusted): list sync only counts an episode that was really watched.
    val watchedMs = remember(exo) { longArrayOf(0L) }

    val previousEp = ctx?.let { episodes.previous(it.videoId) }
    val nextEp = ctx?.let { episodes.next(it.videoId) }
    var ended by remember(exo) { mutableStateOf(false) }
    LaunchedEffect(ended, nextEp?.request?.id) {
        if (ended && PlayerPrefs.autoNext) nextEp?.let(onEpisode)
    }

    // The next player reads the saved position before this one is disposed, so save before switching.
    fun failoverKeepingPosition(why: String): Boolean {
        if (ctx != null) data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
        return onFailover(why)
    }

    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) ready = true
                ended = state == Player.STATE_ENDED
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onTracksChanged(t: Tracks) { tracks = t; tick++ }

            override fun onPlayerError(e: PlaybackException) {
                when {
                    // A live window moved on while we were behind: just rejoin it.
                    e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> { exo.seekToDefaultPosition(); exo.prepare() }
                    // A dropped connection / timeout deserves one more go on the same stream, resuming where it broke.
                    retried[0] < 1 && isTransient(e) -> { retried[0]++; exo.prepare(); exo.playWhenReady = true }
                    else -> {
                        buffering = false
                        // Dead link, bad codec, repeated network failure: move to the next-best stream if there is one.
                        if (!failoverKeepingPosition("couldn’t play (${e.errorCodeName})")) error = e.errorCodeName
                    }
                }
            }
        }
        exo.addListener(l)
        onDispose {
            if (ctx != null) {
                data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
                data.onEpisodePlayback(ctx, exo.currentPosition, exo.duration, watchedMs[0])
            }
            exo.removeListener(l)
            exo.release()
        }
    }

    // Save the position every 10 s so "Continue watching" survives a crash or swipe-away, and let the anime list
    // follow along (an episode is submitted once, when it is really finished).
    LaunchedEffect(exo) {
        var n = 0
        var last = SystemClock.elapsedRealtime()
        while (ctx != null) {
            delay(5_000)
            val now = SystemClock.elapsedRealtime()
            if (exo.isPlaying) {
                watchedMs[0] += ((now - last) * exo.playbackParameters.speed).toLong()
                n++
                if (n % 2 == 0) data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
                data.onEpisodePlayback(ctx, exo.currentPosition, exo.duration, watchedMs[0])
            }
            last = now
        }
    }

    // Never-started watchdog: a dead host or a stalled torrent never raises an error, it just spins. Give it a fair
    // chance (torrents need longer), then move to the next-best stream.
    LaunchedEffect(exo) {
        delay(if (url.startsWith("http://127.0.0.1")) 30_000 else 16_000)
        if (!ready && error == null) onFailover("took too long to start")
    }

    // Stall watchdog: buffering for 20 s straight mid-playback means this source can't keep up.
    LaunchedEffect(exo, buffering, ready) {
        if (buffering && ready && error == null) {
            delay(20_000)
            if (exo.playbackState == Player.STATE_BUFFERING) failoverKeepingPosition("kept buffering")
        }
    }

    // Ten seconds of real playback = this source works: it moves up the ranking next time.
    LaunchedEffect(exo, playing) {
        if (playing && !counted[0] && ctx != null && ctx.source.isNotBlank()) {
            delay(10_000)
            if (exo.isPlaying) { counted[0] = true; SourceHealth.recordPlayback(ctx.source, true) }
        }
    }

    // Immersive landscape while playing, restored on exit (screen brightness too, if a swipe changed it).
    DisposableEffect(Unit) {
        if (activity != null && window != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val c = WindowCompat.getInsetsController(window, window.decorView)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (activity != null && window != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // ── UI state ──
    var controls by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }       // bumped by every control tap: restarts the auto-hide timer
    var locked by remember { mutableStateOf(false) }
    var showUnlock by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(Panel.NONE) }
    // Hand this stream to another video app: pause here, remember the spot, pass position / headers / subtitles along.
    val openExternal: (String) -> Unit = { pkg ->
        val at = exo.currentPosition
        exo.pause()
        ctx?.let { data.saveProgress(it, url, at, exo.duration) }
        ExternalPlayer.open(context, url, ctx?.label?.takeIf { it.isNotBlank() } ?: title, ctx?.headers.orEmpty(), ctx?.subtitles.orEmpty(), at, pkg)
    }
    var speed by remember { mutableFloatStateOf(PlayerPrefs.speed) }
    var boost by remember { mutableStateOf(false) }
    var fit by remember { mutableStateOf(Fit.entries.getOrElse(PlayerPrefs.aspect) { Fit.FIT }) }
    var browsing by remember { mutableStateOf(false) }
    val step = PlayerPrefs.seekSeconds
    var subSize by remember { mutableFloatStateOf(PlayerPrefs.subtitleSize) }
    var sleepAt by remember { mutableLongStateOf(0L) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var buf by remember { mutableLongStateOf(0L) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var hudStamp by remember { mutableIntStateOf(0) }
    var flashSide by remember { mutableIntStateOf(0) }     // -1 left, +1 right, 0 none
    var flashSecs by remember { mutableIntStateOf(0) }
    var flashStamp by remember { mutableIntStateOf(0) }

    val live = dur <= 0L
    val about = rememberPlayerAbout(ctx, data)
    val canDownload = ctx != null && url.startsWith("http") && !url.startsWith("http://127.0.0.1")
    val canSwitch = ctx != null && ctx.streamType.isNotBlank()

    fun showHud(h: Hud) { hud = h; hudStamp++ }
    fun seekToMs(ms: Long) {
        val end = if (exo.duration > 0) exo.duration else Long.MAX_VALUE
        val target = ms.coerceIn(0L, end)
        // A stream with no seek index jumps back to 0 on any seek: move to another source at that spot instead.
        if (ready && !exo.isCurrentMediaItemSeekable) {
            if (ctx != null) data.saveProgress(ctx, url, target, exo.duration)
            if (!onFailover("can’t seek")) showHud(Hud(Ti.Server, "This stream can’t seek. Try another source."))
            return
        }
        exo.seekTo(target); pos = exo.currentPosition
    }
    fun seekBy(secs: Int) {
        if (live) return
        seekToMs(exo.currentPosition + secs * 1000L)
    }
    fun applySpeed(v: Float) { speed = v; exo.setPlaybackSpeed(v) }
    fun poke() { touches++ }
    fun playEpisode(e: PlayerEpisode) { browsing = false; exo.pause(); onEpisode(e) }

    // Position poll (cheap; the bar only shows while the controls are up).
    LaunchedEffect(exo) {
        while (true) {
            pos = exo.currentPosition.coerceAtLeast(0L)
            dur = if (exo.duration == C.TIME_UNSET || exo.isCurrentMediaItemLive) 0L else exo.duration
            buf = exo.bufferedPosition
            delay(if (controls) 250 else 1000)
        }
    }
    // Controls fade away on their own while playing.
    LaunchedEffect(controls, playing, touches, scrub, panel, ready, buffering, browsing) {
        if (controls && scrub == null && panel == Panel.NONE && !browsing) {
            // Playing: get out of the way quickly. Paused: wait longer, then hand over to the "You're watching" card.
            if (playing) { delay(PlayerPrefs.hideAfterMs.toLong()); controls = false }
            else if (ready && !buffering && ctx != null) { delay(5000); controls = false }
        }
    }
    LaunchedEffect(hudStamp) { if (hud != null) { delay(900); hud = null } }
    LaunchedEffect(flashStamp) { if (flashSide != 0) { delay(750); flashSide = 0; flashSecs = 0 } }
    LaunchedEffect(showUnlock, locked) { if (showUnlock) { delay(2500); showUnlock = false } }
    LaunchedEffect(sleepAt) {
        if (sleepAt > 0L) {
            delay((sleepAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            exo.pause(); sleepAt = 0L
            Toast.makeText(context, "Sleep timer ended", Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(enabled = panel != Panel.NONE) { panel = Panel.NONE }
    BackHandler(enabled = locked && panel == Panel.NONE) { showUnlock = true }

    // Brightness / volume swipes.
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    fun curBrightness(): Float {
        val b = window?.attributes?.screenBrightness ?: -1f
        if (b >= 0f) return b
        return runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f)
    }
    fun setBrightness(v: Float) {
        val w = window ?: return
        val lp = w.attributes
        lp.screenBrightness = v
        w.attributes = lp
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    this.player = exo
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    subtitleView?.setStyle(CaptionStyleCompat(AColor.WHITE, AColor.TRANSPARENT, AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, AColor.BLACK, null))
                }
            },
            update = {
                it.player = exo
                it.resizeMode = fit.mode
                it.subtitleView?.setFractionalTextSize(subSize)
                it.subtitleView?.setBottomPaddingFraction(if (controls && !locked) 0.26f else 0.08f)
            },
            modifier = Modifier.fillMaxSize()
        )

        // ── Gesture layer: tap = controls, double-tap = ±10 s / play, hold = 2×, drag = seek / brightness / volume ──
        Box(
            Modifier.fillMaxSize()
                .pointerInput(locked, live) {
                    detectTapGestures(
                        onPress = {
                            if (!locked && PlayerPrefs.holdSpeed) {
                                val j = scope.launch { delay(450); boost = true; exo.setPlaybackSpeed(2f) }
                                tryAwaitRelease()
                                j.cancel()
                                if (boost) { boost = false; exo.setPlaybackSpeed(speed) }
                            }
                        },
                        onTap = { o ->
                            if (locked) {
                                showUnlock = true
                            } else {
                                val w = size.width
                                val dir = if (o.x < w * 0.5f) -1 else 1
                                if (flashSide != 0 && !live && (o.x < w * 0.35f || o.x > w * 0.65f) && dir == flashSide) {
                                    flashSecs += step; flashStamp++; seekBy(dir * step)
                                } else {
                                    controls = !controls
                                }
                            }
                        },
                        onDoubleTap = { o ->
                            if (!locked) {
                                val w = size.width
                                when {
                                    !live && PlayerPrefs.doubleTapSeek && o.x < w * 0.35f -> {
                                        flashSecs = if (flashSide == -1) flashSecs + step else step; flashSide = -1; flashStamp++; seekBy(-step)
                                    }
                                    !live && PlayerPrefs.doubleTapSeek && o.x > w * 0.65f -> {
                                        flashSecs = if (flashSide == 1) flashSecs + step else step; flashSide = 1; flashStamp++; seekBy(step)
                                    }
                                    else -> if (exo.isPlaying) exo.pause() else exo.play()
                                }
                            }
                        }
                    )
                }
                .pointerInput(locked, live) {
                    if (locked) return@pointerInput
                    var axis = 0            // 1 = horizontal seek, 2 = vertical brightness/volume, 3 = ignored
                    var left = true
                    var startPos = 0L
                    var travelled = 0f
                    var bright = 0.5f
                    var vol = 0f
                    var target = 0L
                    fun finish() {
                        if (axis == 1 && !live) seekToMs(target)
                        axis = 0; scrub = null
                    }
                    detectDragGestures(
                        onDragStart = { o ->
                            axis = 0; travelled = 0f; left = o.x < size.width / 2f
                            startPos = exo.currentPosition; target = startPos
                        },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() }
                    ) { change, drag ->
                        change.consume()
                        if (axis == 0) {
                            axis = if (abs(drag.x) > abs(drag.y)) 1 else 2
                            if (axis == 2) {
                                bright = curBrightness()
                                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                vol = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                            }
                            if (axis == 1 && (live || !PlayerPrefs.swipeSeek)) axis = 3
                            if (axis == 2 && !PlayerPrefs.swipeLevels) axis = 3
                        }
                        if (axis == 1) {
                            travelled += drag.x
                            val d = exo.duration.takeIf { it > 0 } ?: 0L
                            target = (startPos + (travelled / size.width * 120_000f).toLong()).coerceIn(0L, d)
                            scrub = if (d > 0) target.toFloat() / d else null
                            showHud(Hud(if (travelled >= 0) Ti.ChevronsRight else Ti.ChevronsLeft, "${fmtTime(target)}  (${signed((target - startPos) / 1000)}s)"))
                        } else if (axis == 2) {
                            val dv = -drag.y / size.height * 1.25f
                            if (left) {
                                bright = (bright + dv).coerceIn(0.02f, 1f)
                                setBrightness(bright)
                                showHud(Hud(Ti.Sun, "${(bright * 100).roundToInt()}%", bright))
                            } else {
                                vol = (vol + dv).coerceIn(0f, 1f)
                                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (vol * max).roundToInt(), 0)
                                showHud(Hud(if (vol <= 0.001f) Ti.VolumeOff else Ti.VolumeOn, "${(vol * 100).roundToInt()}%", vol))
                            }
                        }
                    }
                }
        )

        // Paused and left alone: what you are watching. A tap falls through and brings the controls back.
        AnimatedVisibility(
            visible = PlayerPrefs.pauseInfo && !browsing && ctx != null && ready && !playing && !buffering && !controls && !locked && panel == Panel.NONE && error == null,
            enter = fadeIn(FlixMotion.tweenFor(260)), exit = fadeOut(FlixMotion.tweenFor(180)), modifier = Modifier.fillMaxSize()
        ) {
            if (ctx != null) PauseInfoOverlay(ctx, subLabel(ctx), about)
        }

        // Double-tap feedback: soft half-moon on the side that was tapped.
        AnimatedVisibility(
            visible = flashSide != 0, modifier = Modifier.align(if (flashSide < 0) Alignment.CenterStart else Alignment.CenterEnd),
            enter = fadeIn(FlixMotion.tweenFor(120)), exit = fadeOut(FlixMotion.tweenFor(260))
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(0.34f)
                    .clip(if (flashSide < 0) RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50) else RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50))
                    .background(Color.White.copy(alpha = 0.12f)),
                Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (flashSide < 0) Ti.ChevronsLeft else Ti.ChevronsRight, null, Modifier.size(34.dp), tint = Color.White)
                    Text("$flashSecs seconds", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Brightness / volume / seek HUD and the 2× hold pill.
        AnimatedVisibility(
            visible = hud != null, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 18.dp),
            enter = fadeIn(FlixMotion.tweenFor(100)), exit = fadeOut(FlixMotion.tweenFor(220))
        ) {
            val h = hud
            if (h != null) HudPill(h)
        }
        AnimatedVisibility(
            visible = boost, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 18.dp),
            enter = fadeIn(FlixMotion.tweenFor(100)), exit = fadeOut(FlixMotion.tweenFor(160))
        ) { HudPill(Hud(Ti.PlayerForward, "2× speed")) }

        // Buffering spinner while the controls are hidden (with controls up it replaces the play icon).
        if (buffering && ready && error == null && (!controls || locked)) {
            Box(Modifier.align(Alignment.Center)) {
                FlixSpinner(Modifier.size(46.dp), color = Color.White, strokeWidth = 3.5.dp)
            }
        }

        // ── Controls ──
        AnimatedVisibility(
            visible = controls && !locked && error == null && ready,
            enter = fadeIn(FlixMotion.tweenFor(220)), exit = fadeOut(FlixMotion.tweenFor(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            val shownPos = scrub?.let { (it * dur).toLong() } ?: pos
            val progress = if (dur > 0) (shownPos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val bufFrac = if (dur > 0) (buf.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val side = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(130.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(190.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))))

                // Top bar: back, title + details, external player / lock.
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().then(side).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BarAction(Ti.ArrowLeft, "Back", onClick = onBack)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            ctx?.title?.name ?: title, color = Color.White, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.3).sp),
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        val line = listOfNotNull(
                            subLabel(ctx), about.episodeTitle, ctx?.title?.year?.takeIf { it.isNotBlank() && subLabel(ctx) == null },
                            exo.videoSize.height.takeIf { it > 0 }?.let { "${it}p" }, ctx?.source?.takeIf { it.isNotBlank() }
                        ).joinToString("  •  ")
                        if (line.isNotBlank()) Text(line, color = Color.White.copy(alpha = 0.68f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (live) { PlayerLiveBadge(); Spacer(Modifier.width(8.dp)) }
                    BarAction(Ti.ExternalLink, "Play in external player") {
                        poke()
                        val preferred = PlayerPrefs.externalPlayer
                        if (preferred.isNotBlank() && ExternalPlayer.installed(context).any { it.packageName == preferred }) openExternal(preferred)
                        else panel = Panel.EXTERNAL
                    }
                    BarAction(Ti.Lock, "Lock controls") { locked = true; controls = false; showUnlock = true }
                }

                // Transport: previous · back · play/pause · forward · next.
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    val series = episodes.order.size > 1
                    if (series) EpisodeStep(Ti.SkipPrevious, "Previous episode", previousEp != null) { previousEp?.let { playEpisode(it) } }
                    if (!live) SeekDisc(false, step) { poke(); seekBy(-step) }
                    PlayDisc(playing, buffering) { poke(); if (exo.isPlaying) exo.pause() else exo.play() }
                    if (!live) SeekDisc(true, step) { poke(); seekBy(step) }
                    if (series) EpisodeStep(Ti.SkipNext, "Next episode", nextEp != null) { nextEp?.let { playEpisode(it) } }
                }

                // Bottom: seek bar between elapsed and remaining time, then labelled actions.
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(side).padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
                ) {
                    if (!live) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TimeText(fmtTime(shownPos))
                        SeekBar(
                            progress, bufFrac, cs.primary,
                            onChange = { f -> scrub = f; poke() },
                            onEnd = { f -> scrub = null; if (f >= 0f && dur > 0) seekToMs((f * dur).toLong()) },
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                        )
                        TimeText("-" + fmtTime(dur - shownPos))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            if (ctx != null && (ctx.streamType == "series" || ctx.streamType == "anime")) TextAction(Ti.ListCheck, "Episodes") { poke(); browsing = true }
                            if (canSwitch) TextAction(Ti.Server, "Sources") { poke(); panel = Panel.SOURCES }
                            TextAction(Ti.Captions, "Audio & subtitles") { poke(); panel = Panel.TRACKS }
                            TextAction(Ti.Adjustments, "Quality") {
                                poke()
                                if (videoOptions(tracks).size < 2) Toast.makeText(context, "Only one quality available", Toast.LENGTH_SHORT).show()
                                else panel = Panel.QUALITY
                            }
                            TextAction(Ti.PlayerForward, if (speed == 1f) "Speed" else speedLabel(speed)) { poke(); panel = Panel.SPEED }
                            TextAction(Ti.AspectRatio, fit.label) {
                                poke(); fit = Fit.entries[(fit.ordinal + 1) % Fit.entries.size]
                                showHud(Hud(Ti.AspectRatio, fit.label))
                            }
                            TextAction(Ti.Moon, if (sleepAt > 0L) "Sleep · ${(sleepAt - SystemClock.elapsedRealtime()) / 60_000L + 1}m" else "Sleep timer") { poke(); panel = Panel.SLEEP }
                            if (canDownload && ctx != null) TextAction(Ti.Download, "Download") {
                                poke(); DownloadStore.start(context, ctx, url)
                            }
                        }
                        val skip = PlayerPrefs.skipSeconds
                        if (!live && skip > 0) Text(
                            "Skip ${skip}s",
                            Modifier.padding(start = 10.dp).bounceClick({ poke(); seekBy(skip) }).clip(RoundedCornerShape(10.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Locked: only an unlock pill, shown on tap.
        AnimatedVisibility(
            visible = locked && showUnlock, modifier = Modifier.align(Alignment.CenterStart).padding(start = 32.dp),
            enter = fadeIn(FlixMotion.tweenFor(160)), exit = fadeOut(FlixMotion.tweenFor(220))
        ) {
            val pill = RoundedCornerShape(50)
            Row(
                Modifier.bounceClick({ locked = false; showUnlock = false; controls = true }).clip(pill).background(PlCapsule)
                    .border(0.75.dp, PlHairline, pill).padding(start = 6.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(cs.primary), Alignment.Center) {
                    Icon(Ti.LockOpen, "Unlock", Modifier.size(22.dp), tint = cs.onPrimary)
                }
                Text("Tap to unlock", Modifier.padding(start = 12.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }

        // First-frame cover.
        AnimatedVisibility(
            visible = !ready && error == null, modifier = Modifier.fillMaxSize(),
            enter = fadeIn(FlixMotion.tweenFor(1)), exit = fadeOut(FlixMotion.tweenFor(320))
        ) {
            PlayerLoading(ctx, title, "Starting stream…", ctx?.source?.takeIf { it.isNotBlank() }, true, onBack)
        }

        // Error dialog: same surface as the sheets, accent-tinted icon, one primary action.
        error?.let { code ->
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.54f)), Alignment.Center) {
                val dialog = RoundedCornerShape(28.dp)
                Column(
                    Modifier.padding(16.dp).widthIn(max = 400.dp).clip(dialog).background(PlSurface).border(0.75.dp, PlHairline, dialog).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.16f)), Alignment.Center) {
                        Icon(Ti.InfoCircle, null, Modifier.size(28.dp), tint = cs.primary)
                    }
                    Text("Can’t play this stream", Modifier.padding(top = 14.dp), fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text(code, Modifier.padding(top = 4.dp), color = PlSecondary, style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BouncyButton("Retry", null, { error = null; buffering = true; exo.prepare(); exo.playWhenReady = true })
                        if (canSwitch) BouncyButton("Other source", Ti.Server, { panel = Panel.SOURCES }, filled = false)
                        else BouncyButton("Back", null, onBack, filled = false)
                    }
                }
            }
            if (panel == Panel.NONE) Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { GlassIconButton(Ti.ArrowLeft, "Back", onBack) }
        }

        if (browsing && ctx != null) {
            BackHandler { browsing = false }
            EpisodeBrowser(episodes, ctx.videoId, PlayerPrefs.episodesSidePanel, { browsing = false }) { playEpisode(it) }
        }

        // ── Sheets (speed, tracks, quality, sources, more) ──
        val lastPanel = remember { mutableStateOf(Panel.SPEED) }
        SideEffect { if (panel != Panel.NONE) lastPanel.value = panel }
        val shown = if (panel != Panel.NONE) panel else lastPanel.value
        val cfg = LocalConfiguration.current
        val portrait = cfg.screenHeightDp > cfg.screenWidthDp
        val splitTracks = !portrait && cfg.screenWidthDp >= 600
        val tileCols = if (cfg.screenWidthDp >= 480) 4 else 2
        PlayerSheet(panel != Panel.NONE, { panel = Panel.NONE }, tall = shown == Panel.SOURCES || (shown == Panel.TRACKS && splitTracks)) {
            when (shown) {
                Panel.SOURCES -> if (ctx != null && canSwitch) StreamPickerContent(
                    data, StreamReq(ctx.streamType, ctx.videoId, ctx.label, ctx.episode), ctx.title,
                    { st, subs ->
                        panel = Panel.NONE
                        // Remember where we are so the new source resumes from here.
                        data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
                        onSwitch(st, subs)
                    },
                    Modifier.fillMaxWidth().weight(1f), onClose = { panel = Panel.NONE }, currentUrl = url, lang = StreamLang.of(ctx.language)
                )
                Panel.SPEED -> PanelScaffold("Playback speed", { panel = Panel.NONE }) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        StepButton(Ti.Minus, "Slower") { applySpeed((((speed * 20).roundToInt() - 1) / 20f).coerceAtLeast(0.25f)) }
                        Text(
                            speedLabel(speed), Modifier.weight(1f), color = cs.primary, textAlign = TextAlign.Center,
                            fontSize = 34.sp, fontWeight = FontWeight.Black
                        )
                        StepButton(Ti.Plus, "Faster") { applySpeed((((speed * 20).roundToInt() + 1) / 20f).coerceAtMost(3f)) }
                    }
                    Spacer(Modifier.height(10.dp))
                    SheetGrid(SpeedChoices, 5) { v, m -> PlChip(speedLabel(v), speed == v, { applySpeed(v) }, m) }
                }
                Panel.TRACKS -> PanelScaffold("Audio & subtitles", { panel = Panel.NONE }, scroll = !splitTracks) {
                    key(tick) {
                        val audioOpts = trackOptions(tracks, C.TRACK_TYPE_AUDIO)
                        val textOpts = trackOptions(tracks, C.TRACK_TYPE_TEXT)
                        val audioRows: @Composable () -> Unit = {
                            if (audioOpts.isEmpty()) PanelHint("No other audio tracks in this stream")
                            audioOpts.forEach { o ->
                                SheetRow(o.label, o.sub, o.selected, Ti.Headphones) {
                                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, listOf(o.index))).build()
                                    tick++
                                }
                            }
                        }
                        val subRows: @Composable () -> Unit = {
                            SheetRow("Off", null, textOpts.none { it.selected }, Ti.Captions) {
                                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                                tick++
                            }
                            textOpts.forEach { o ->
                                SheetRow(o.label, o.sub, o.selected, Ti.Captions) {
                                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, listOf(o.index))).build()
                                    tick++
                                }
                            }
                        }
                        if (splitTracks) {
                            // Landscape: audio and subtitles side by side, each scrolling on its own.
                            Row(Modifier.fillMaxWidth().weight(1f)) {
                                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { SheetLabel("Audio"); audioRows() }
                                Box(Modifier.padding(horizontal = 6.dp, vertical = 8.dp).width(1.dp).fillMaxHeight().background(PlHairline))
                                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { SheetLabel("Subtitles"); subRows() }
                            }
                        } else {
                            SheetLabel("Audio"); audioRows()
                            SheetLabel("Subtitles"); subRows()
                        }
                        SheetLabel("Subtitle size")
                        SheetGrid(SubSizes, 4) { (n, f), m -> PlChip(n, subSize == f, { subSize = f }, m) }
                    }
                }
                Panel.QUALITY -> PanelScaffold("Video quality", { panel = Panel.NONE }) {
                    key(tick) {
                        val opts = videoOptions(tracks)
                        val auto = exo.trackSelectionParameters.overrides.values.none { it.type == C.TRACK_TYPE_VIDEO }
                        SheetRow("Auto", "Best for your connection", auto, Ti.Bolt) {
                            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
                            tick++
                        }
                        opts.forEach { o ->
                            SheetRow(o.label, o.sub, !auto && o.selected, Ti.DeviceTv) {
                                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, listOf(o.index))).build()
                                tick++
                            }
                        }
                    }
                }
                Panel.EXTERNAL -> PanelScaffold("Play in external player", { panel = Panel.NONE }) {
                    val apps = remember(panel) { ExternalPlayer.installed(context) }
                    PanelHint("Opens this stream where you left off. Set a default app in Settings → Player.")
                    apps.forEach { app ->
                        SheetRow(app.label, null, PlayerPrefs.externalPlayer == app.packageName, Ti.PlayerForward) {
                            panel = Panel.NONE; openExternal(app.packageName)
                        }
                    }
                    SheetRow("Other apps…", "Choose from every app on your device", false, Ti.ExternalLink) {
                        panel = Panel.NONE; openExternal("")
                    }
                }
                Panel.SLEEP -> PanelScaffold("Sleep timer", { panel = Panel.NONE }) {
                    SheetRow("Off", null, sleepAt == 0L, Ti.Clock) { sleepAt = 0L; panel = Panel.NONE }
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        SheetRow("$m minutes", null, false, Ti.Clock) {
                            sleepAt = SystemClock.elapsedRealtime() + m * 60_000L; panel = Panel.NONE
                        }
                    }
                }
                Panel.NONE -> {}
            }
        }
    }
}

/** Player chrome tokens, shared with the stream list inside the Sources sheet. */
internal val PlSurface = Color(0xFF16161C)
internal val PlTile = Color(0xFF20212A)
internal val PlHairline = Color(0x1FFFFFFF)
internal val PlSecondary = Color(0xFFA7A7B2)
internal val PlCapsule = Color(0x66000000)
internal val PlDisc = Color(0x73000000)

private class TileSpec(val icon: ImageVector, val label: String, val sub: String?, val onClick: () -> Unit)

@Composable
private fun HudPill(h: Hud) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.66f)).border(0.75.dp, PlHairline, RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(h.icon, null, Modifier.size(20.dp), tint = Color.White)
        h.fraction?.let { f ->
            val primary = MaterialTheme.colorScheme.primary
            Box(
                Modifier.padding(start = 12.dp).width(110.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f))
                    .drawBehind { drawRoundRect(primary, size = Size(size.width * f.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2)) }
            )
        }
        Text(h.text, Modifier.padding(start = 10.dp), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PlayerLiveBadge() {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(cs.primary).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(cs.onPrimary))
        Text("LIVE", Modifier.padding(start = 6.dp), color = cs.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Black)
    }
}

/** Bare 10-second arrow with a generous touch target. */
@Composable
private fun SeekDisc(forward: Boolean, secs: Int, onClick: () -> Unit) {
    Box(Modifier.size(60.dp).bounceClick(onClick).clip(CircleShape), Alignment.Center) {
        Icon(Ti.RotateCw, if (forward) "Forward $secs seconds" else "Back $secs seconds", Modifier.size(44.dp).graphicsLayer { scaleX = if (forward) 1f else -1f }, tint = Color.White)
        Text("$secs", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black)
    }
}

/** Previous / next episode; dimmed at the ends of the list. */
@Composable
private fun EpisodeStep(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(52.dp).bounceClick(onClick).clip(CircleShape), Alignment.Center) {
        Icon(icon, description, Modifier.size(32.dp), tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f))
    }
}

/** Primary play/pause: a white circle with a dark glyph. */
@Composable
private fun PlayDisc(playing: Boolean, buffering: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).bounceClick(onClick).clip(CircleShape).background(Color.White.copy(alpha = 0.92f)),
        Alignment.Center
    ) {
        if (buffering) FlixSpinner(Modifier.size(26.dp), color = Color.Black, strokeWidth = 2.5.dp)
        else Icon(if (playing) Ti.Pause else Ti.Play, if (playing) "Pause" else "Play", Modifier.size(26.dp), tint = Color.Black)
    }
}

@Composable
private fun TimeText(text: String) {
    Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
}

/** Icon + label button in the bottom row. */
@Composable
private fun TextAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).bounceClick(onClick).clip(RoundedCornerShape(50)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
        Text(label, Modifier.padding(start = 8.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun BarAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).bounceClick(onClick).clip(CircleShape), Alignment.Center) {
        Icon(icon, description, Modifier.size(24.dp), tint = Color.White)
    }
}

/** Rounded seek bar: dim track, brighter buffered stretch, accent progress, white thumb that grows while dragged. */
@Composable
private fun SeekBar(
    progress: Float, buffered: Float, accent: Color,
    onChange: (Float) -> Unit, onEnd: (Float) -> Unit, modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    val end by rememberUpdatedState(onEnd)
    val trackH by animateDpAsState(if (dragging) 7.dp else 4.dp, flixSpring(0.6f, 500f), label = "seekH")
    val thumb by animateDpAsState(if (dragging) 22.dp else 14.dp, flixSpring(0.6f, 500f), label = "seekThumb")
    Box(
        modifier.height(40.dp)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val f = (o.x / size.width).coerceIn(0f, 1f); change(f); end(f)
                }
            }
            .pointerInput(Unit) {
                var last = 0f
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; last = (o.x / size.width).coerceIn(0f, 1f); change(last) },
                    onDragEnd = { dragging = false; end(last) },
                    onDragCancel = { dragging = false; end(-1f) }
                ) { pointer, _ ->
                    pointer.consume(); last = (pointer.position.x / size.width).coerceIn(0f, 1f); change(last)
                }
            }
            .drawBehind {
                val h = trackH.toPx(); val r = CornerRadius(h / 2); val y = (size.height - h) / 2
                drawRoundRect(Color.White.copy(alpha = 0.24f), Offset(0f, y), Size(size.width, h), r)
                drawRoundRect(Color.White.copy(alpha = 0.36f), Offset(0f, y), Size(size.width * buffered.coerceIn(0f, 1f), h), r)
                val px = size.width * progress.coerceIn(0f, 1f)
                drawRoundRect(accent, Offset(0f, y), Size(px.coerceAtLeast(h), h), r)
                val tr = thumb.toPx() / 2
                val c = Offset(px.coerceIn(tr, size.width - tr), size.height / 2)
                drawCircle(Color.Black.copy(alpha = 0.28f), tr + 1.5.dp.toPx(), c)
                drawCircle(accent, tr, c)
            }
    )
}

/**
 * Bottom-docked sheet over the video: floating 24dp card, drag handle, dimmed backdrop. Short
 * sheets wrap their content; [tall] sheets (stream list, split audio/subtitles) take most of the height.
 * Swipe the handle down or tap outside to dismiss.
 */
@Composable
private fun BoxScope.PlayerSheet(visible: Boolean, onClose: () -> Unit, tall: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val cfg = LocalConfiguration.current
    val portrait = cfg.screenHeightDp > cfg.screenWidthDp
    AnimatedVisibility(visible, Modifier.fillMaxSize(), enter = fadeIn(FlixMotion.tweenFor(200)), exit = fadeOut(FlixMotion.tweenFor(200))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.54f)).clickable(remember { MutableInteractionSource() }, null) { onClose() })
    }
    val maxH = (cfg.screenHeightDp * (if (portrait) 0.78f else 0.9f)).dp
    var drag by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val settle by animateFloatAsState(
        if (dragging) drag else 0f, if (dragging) snap() else flixSpring(0.8f, 500f), label = "sheetDrag"
    )
    val shape = RoundedCornerShape(24.dp)
    AnimatedVisibility(
        visible, Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically(tween(FlixMotion.ms(300), easing = FlixMotion.Standard)) { it } + fadeIn(FlixMotion.tweenFor(200)),
        exit = slideOutVertically(tween(FlixMotion.ms(220), easing = FlixMotion.Standard)) { it } + fadeOut(FlixMotion.tweenFor(180))
    ) {
        Column(
            Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                .widthIn(max = 580.dp).fillMaxWidth()
                .then(if (tall) Modifier.height(maxH) else Modifier.heightIn(max = maxH))
                .graphicsLayer { translationY = settle.coerceAtLeast(0f) }
                .clip(shape).background(PlSurface).border(0.75.dp, PlHairline, shape)
                .clickable(remember { MutableInteractionSource() }, null) { }
        ) {
            Box(
                Modifier.fillMaxWidth().height(28.dp).pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { val d = drag; dragging = false; drag = 0f; if (d > 90.dp.toPx()) onClose() },
                        onDragCancel = { dragging = false; drag = 0f }
                    ) { _, dy -> drag = (drag + dy).coerceAtLeast(0f) }
                },
                Alignment.Center
            ) { Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(PlTile)) }
            content()
        }
    }
}

@Composable
private fun ColumnScope.PanelScaffold(
    title: String, onClose: () -> Unit, onBack: (() -> Unit)? = null, scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack != null) 12.dp else 22.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) { PlIconButton(Ti.ArrowLeft, "Back", onBack); Spacer(Modifier.width(10.dp)) }
        Text(title, Modifier.weight(1f), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        PlIconButton(Ti.X, "Close", onClose)
    }
    Column(
        (if (scroll) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier.weight(1f))
            .fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) { content() }
}

/** Small round tonal button used in sheet headers. */
@Composable
internal fun PlIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.size(38.dp).bounceClick(onClick).clip(CircleShape).background(PlTile), Alignment.Center) {
        Icon(icon, description, Modifier.size(20.dp), tint = Color.White)
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text, Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp), color = PlSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun PanelHint(text: String) {
    Text(text, Modifier.padding(horizontal = 8.dp, vertical = 6.dp), color = PlSecondary, fontSize = 13.sp)
}

/** Equal-width grid: [cols] items per row, last row padded so every cell keeps the same width. */
@Composable
private fun <T> SheetGrid(items: List<T>, cols: Int, item: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(cols).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { item(it, Modifier.weight(1f)) }
                repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Pill chip: accent when chosen, outlined otherwise. */
@Composable
internal fun PlChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.primary else Color.Transparent, FlixMotion.tweenFor(160), label = "plChipBg")
    val shape = RoundedCornerShape(50)
    Box(
        modifier.bounceClick(onClick).heightIn(min = 44.dp).clip(shape).background(bg)
            .border(1.dp, if (selected) Color.Transparent else Color(0x29FFFFFF), shape).padding(horizontal = 14.dp),
        Alignment.Center
    ) {
        Text(
            text, color = if (selected) cs.onPrimary else PlSecondary, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1
        )
    }
}

/** Icon-over-label tile for the More sheet. */
@Composable
private fun ActionTile(icon: ImageVector, label: String, sub: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.bounceClick(onClick).heightIn(min = 88.dp).clip(shape).background(PlTile).padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = Color.White)
        Text(label, Modifier.padding(top = 6.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
        if (sub != null) Text(sub, color = PlSecondary, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).bounceClick(onClick).clip(CircleShape).background(PlTile), Alignment.Center) {
        Icon(icon, description, Modifier.size(22.dp), tint = Color.White)
    }
}

/** One grouped card of label / value lines separated by hairlines. */
@Composable
private fun PlayerInfoCard(rows: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(PlTile)) {
        rows.forEachIndexed { i, (k, v) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(PlHairline))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(k, Modifier.weight(1f), color = PlSecondary, fontSize = 14.sp)
                Text(v, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Selectable row: transparent until chosen, then an accent-tinted card with accent text and a check. */
@Composable
private fun SheetRow(label: String, sub: String?, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(if (selected) accent.copy(alpha = 0.15f) else Color.Transparent, FlixMotion.tweenFor(160), label = "rowBg")
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(bg).clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (selected) accent else PlSecondary)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = if (selected) accent else Color.White, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = PlSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Ti.Check, null, Modifier.size(20.dp), tint = accent)
    }
}

private class TrackOpt(val group: Tracks.Group, val index: Int, val label: String, val sub: String?, val selected: Boolean)

private fun langName(code: String?): String? {
    if (code.isNullOrBlank() || code == "und") return null
    return java.util.Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
}

/** Audio or subtitle tracks of the current stream, one option each. */
private fun trackOptions(tracks: Tracks, type: Int): List<TrackOpt> {
    val out = ArrayList<TrackOpt>()
    tracks.groups.filter { it.type == type }.forEach { g ->
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            val label = f.label?.takeIf { it.isNotBlank() } ?: langName(f.language) ?: "Track ${out.size + 1}"
            val bits = ArrayList<String>()
            if (!f.label.isNullOrBlank()) langName(f.language)?.let { bits.add(it) }
            if (type == C.TRACK_TYPE_AUDIO) {
                when (f.channelCount) { 1 -> bits.add("Mono"); 2 -> bits.add("Stereo"); 6 -> bits.add("5.1"); 8 -> bits.add("7.1") }
                f.sampleMimeType?.substringAfter('/')?.uppercase()?.let { bits.add(it) }
            }
            out.add(TrackOpt(g, i, label, bits.joinToString(" · ").ifBlank { null }, g.isTrackSelected(i)))
        }
    }
    return out
}

/** One entry per distinct video height (best first). */
private fun videoOptions(tracks: Tracks): List<TrackOpt> {
    val out = ArrayList<TrackOpt>()
    tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.forEach { g ->
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            if (f.height <= 0) continue
            val sub = f.bitrate.takeIf { it > 0 }?.let { "%.1f Mbps".format(it / 1_000_000.0) }
            out.add(TrackOpt(g, i, "${f.height}p", sub, g.isTrackSelected(i)))
        }
    }
    return out.distinctBy { it.label }.sortedByDescending { it.label.removeSuffix("p").toIntOrNull() ?: 0 }
}

private fun speedLabel(v: Float): String = (if (v % 1f == 0f) v.toInt().toString() else v.toString().trimEnd('0')) + "×"

private fun signed(secs: Long): String = if (secs >= 0) "+$secs" else "$secs"

private fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** The video plus every subtitle track that came with the stream or from subtitle addons (shown under the CC button). */
/** Network hiccups worth one more try on the same stream before giving up on it. */
private fun isTransient(e: PlaybackException): Boolean = e.errorCode in setOf(
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    PlaybackException.ERROR_CODE_TIMEOUT
)

private fun mediaItemFor(url: String, ctx: PlayCtx?): MediaItem {
    val subs = ctx?.subtitles.orEmpty().map { t ->
        val path = t.url.substringBefore('?').lowercase()
        val mime = when {
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            path.endsWith(".ttml") || path.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(t.url))
            .setMimeType(mime).setLanguage(t.lang).setLabel(t.label).build()
    }
    val b = MediaItem.Builder().setUri(url).setSubtitleConfigurations(subs)
    // Proxy links often hide the playlist type; naming it saves ExoPlayer a sniffing request before it can start.
    if (url.substringBefore('?').contains(".m3u8", true)) b.setMimeType(MimeTypes.APPLICATION_M3U8)
    return b.build()
}