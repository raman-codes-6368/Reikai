package com.raman.coverflix.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clipToBounds
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.raman.coverflix.data.YouTubeTrailer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/** Pulls the 11-char YouTube id out of watch / embed / youtu.be links. */
fun youtubeId(url: String): String? =
    Regex("(?:v=|embed/|youtu\\.be/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)

/**
 * Hero trailer, played it: the YouTube id is resolved to a direct stream and played in ExoPlayer on a
 * TextureView (so it can fade and scroll with the artwork). If that fails, the old IFrame player in a touch-transparent
 * WebView takes over. [onPlaying] fires once the first frame shows, [onEnded] when the trailer finishes.
 */
@Composable
fun TrailerSurface(
    videoId: String, muted: Boolean, play: Boolean, modifier: Modifier = Modifier,
    visible: Boolean = true, onEnded: () -> Unit = {}, onPlaying: () -> Unit
) {
    // null = still resolving, Source = direct stream, false = direct playback failed (use the web player)
    var state by remember(videoId) { mutableStateOf<Any?>(null) }
    LaunchedEffect(videoId) { state = YouTubeTrailer.resolve(videoId) ?: false }
    when (val s = state) {
        is YouTubeTrailer.Source -> DirectTrailerSurface(s, muted, play, visible, modifier, onEnded, onFailed = { state = false }, onPlaying = onPlaying)
        // TV boxes choke on a YouTube WebView behind the page: there the trailer is simply skipped.
        false -> if (!FlixLayout.isTv) WebTrailerSurface(videoId, muted, play, visible, modifier, onPlaying)
        else -> {}
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun DirectTrailerSurface(
    src: YouTubeTrailer.Source, muted: Boolean, play: Boolean, visible: Boolean, modifier: Modifier,
    onEnded: () -> Unit, onFailed: () -> Unit, onPlaying: () -> Unit
) {
    val ctx = LocalContext.current
    val lifecycle = (ctx as? androidx.lifecycle.LifecycleOwner)?.lifecycle ?: return
    val rendered = rememberUpdatedState(onPlaying)
    val ended = rememberUpdatedState(onEnded)
    val failed = rememberUpdatedState(onFailed)
    val wantPlay = rememberUpdatedState(play)
    val exo = remember(src.url) {
        val http = DefaultHttpDataSource.Factory().setUserAgent(src.userAgent).setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build().apply {
            setMediaItem(MediaItem.fromUri(src.url))
            repeatMode = Player.REPEAT_MODE_OFF
            volume = if (muted) 0f else 1f
            playWhenReady = play
            prepare()
        }
    }
    DisposableEffect(exo, lifecycle) {
        val l = object : Player.Listener {
            override fun onRenderedFirstFrame() { rendered.value() }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) ended.value() }
            override fun onPlayerError(error: PlaybackException) { failed.value() }
        }
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) exo.pause()
            else if (e == Lifecycle.Event.ON_START && wantPlay.value && exo.playbackState != Player.STATE_ENDED) exo.play()
        }
        exo.addListener(l)
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs); exo.removeListener(l)
            // stop + drop the surface first: release() then has nothing in flight and returns quickly instead of
            // blocking the main thread at the end of the back animation (a visible hitch on the screen underneath).
            runCatching { exo.stop(); exo.clearVideoSurface() }
            exo.release()
        }
    }
    LaunchedEffect(exo, muted) { exo.volume = if (muted) 0f else 1f }
    LaunchedEffect(exo, play) {
        if (exo.playbackState == Player.STATE_ENDED) return@LaunchedEffect
        if (play) exo.play() else exo.pause()
    }
    // Black bars baked into the trailer: sample the first fifth, then zoom the picture so they fall outside the hero.
    val texture = remember(exo) { mutableStateOf<TextureView?>(null) }
    var firstFrame by remember(exo) { mutableStateOf(false) }
    var zoom by remember(exo) { mutableFloatStateOf(1f) }
    val animatedZoom by animateFloatAsState(zoom, tween(400), label = "trailerLetterbox")
    DisposableEffect(exo) {
        val l = object : Player.Listener { override fun onRenderedFirstFrame() { firstFrame = true } }
        exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }
    LaunchedEffect(exo, firstFrame) {
        zoom = 1f
        // Reading frames back from the TextureView is costly on TV hardware; the letterbox check is skipped there.
        if (!firstFrame || FlixLayout.isTv) return@LaunchedEffect
        val tracker = Letterbox.Tracker()
        val sampler = Letterbox.Sampler()
        try {
            while (true) {
                delay(Letterbox.SAMPLE_INTERVAL_MS)
                if (Letterbox.windowOver(exo.currentPosition, exo.duration)) break
                if (!exo.isPlaying) continue
                val view = texture.value ?: continue
                val bar = sampler.sample(view) ?: continue
                zoom = tracker.onSample(bar) ?: continue
                break
            }
        } finally {
            sampler.release()
        }
    }
    AndroidView(
        modifier = modifier.clipToBounds().graphicsLayer { scaleX = animatedZoom; scaleY = animatedZoom },
        factory = { c ->
            TextureView(c).apply {
                isFocusable = false; isClickable = false
                exo.setVideoTextureView(this)
                texture.value = this
            }
        },
        update = { it.visibility = if (visible) View.VISIBLE else View.INVISIBLE }
    )
}

/**
 * Silent, chrome-less YouTube trailer (IFrame player in a touch-transparent WebView). Fallback when the direct stream
 * can't be resolved or played.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
@Composable
private fun WebTrailerSurface(videoId: String, muted: Boolean, play: Boolean, visible: Boolean, modifier: Modifier = Modifier, onPlaying: () -> Unit) {
    val ctx = LocalContext.current
    val onPlay = rememberUpdatedState(onPlaying)
    val web = remember(videoId) {
        object : WebView(ctx) {
            // The trailer is decoration: never swallow touches, so the page keeps scrolling under the finger.
            override fun onTouchEvent(event: MotionEvent?): Boolean = false
            override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
        }.apply {
            setBackgroundColor(0xFF000000.toInt())
            // Never a D-pad stop on TV: the remote would get stuck inside the YouTube page.
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            addJavascriptInterface(object {
                @JavascriptInterface
                fun playing() { post { onPlay.value() } }
            }, "Android")
            val html = """
                <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{position:absolute;inset:0;width:100%;height:100%;border:0;pointer-events:none}</style></head>
                <body><div id="p"></div>
                <script src="https://www.youtube.com/iframe_api"></script>
                <script>
                var player;
                function onYouTubeIframeAPIReady(){
                  player=new YT.Player('p',{width:'100%',height:'100%',videoId:'$videoId',
                    playerVars:{origin:'https://www.youtube.com',widget_referrer:'https://www.youtube.com',autoplay:1,mute:1,controls:0,modestbranding:1,rel:0,playsinline:1,loop:1,playlist:'$videoId',iv_load_policy:3,fs:0,disablekb:1,showinfo:0},
                    events:{onReady:function(e){e.target.mute();e.target.playVideo();},
                            onStateChange:function(e){if(e.data==1){Android.playing();}}}});
                }
                </script></body></html>
            """.trimIndent()
            loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
        }
    }
    DisposableEffect(web) { onDispose { web.stopLoading(); web.destroy() } }
    LaunchedEffect(muted) { web.evaluateJavascript("if(window.player&&player.mute){${if (muted) "player.mute()" else "player.unMute()"}}", null) }
    LaunchedEffect(play) { web.evaluateJavascript("if(window.player&&player.playVideo){${if (play) "player.playVideo()" else "player.pauseVideo()"}}", null) }
    AndroidView(factory = { web }, modifier = modifier, update = { it.visibility = if (visible) View.VISIBLE else View.INVISIBLE })
}
