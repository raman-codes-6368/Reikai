package com.raman.coverflix.ui

import androidx.activity.compose.BackHandler
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.zIndex
import com.raman.coverflix.data.Channel
import com.raman.coverflix.data.LiveSource
import com.raman.coverflix.data.MediaCollection
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.CompositionLocalProvider
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.Crossfade
import androidx.compose.ui.unit.IntOffset
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.Prefs
import com.raman.coverflix.data.Title

sealed interface Route {
    data object Tabs : Route
    data object Appearance : Route
    data object Downloads : Route
    data class Detail(val title: Title) : Route
    data class Collection(val c: MediaCollection) : Route
    data class Channels(val src: LiveSource) : Route
    data class Player(val url: String, val title: String, val ctx: PlayCtx? = null) : Route
}

/** False while a screen is covered by another one (or a tab is hidden): autoplaying carousels and trailers pause. */
val LocalRouteActive = compositionLocalOf { true }

/** Sign-in redirects (coverflix://anilist, coverflix://mal) arrive here from MainActivity. */
object AuthRedirect {
    var pending by mutableStateOf<Uri?>(null)
}

/** Bumped by MainActivity.onStart: launch and every return to the app trigger a (throttled) anime-list sync. */
object TrackerSignals {
    var started by mutableIntStateOf(0)
    /** Set by MainActivity.onStop; used by the profile lock to decide whether to ask for the PIN again. */
    @Volatile var stoppedAt: Long = 0L
}

/** One screen above the tabs. Identity (not data equality) so the same title can be opened twice. */
private class NavEntry(val route: Route, val tab: Int) {
    val p = Animatable(0f)
    var closing by mutableStateOf(false)
}

private data class Tab(val label: String, val icon: ImageVector?, val iconSolid: ImageVector?, val isProfile: Boolean = false)

/** One Lucide icon family for every destination (24dp, same stroke weight). */
private val tabs = listOf(
    Tab("Movies", Ti.LuClapperboard, Ti.LuClapperboardFilled),
    Tab("Anime", Ti.LuSparkles, Ti.LuSparklesFilled),
    Tab("Live TV", Ti.LuTv, Ti.LuTvFilled),
    // The last destination is the active profile's avatar in an accent ring; Settings lives in the Profile tab's top bar.
    Tab("Profile", null, null, isProfile = true)
)

@Composable
fun CoverFlixApp() {
    val ctx = LocalContext.current
    val data = remember { AppData(Prefs(ctx.applicationContext)) }
    val haze = rememberHazeState()
    // "Who's watching?" is the first thing you see on every launch, like other streaming apps (survives rotation).
    var picking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    // First launch ever: full-screen tutorial + profile creation instead of the picker.
    var onboarding by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!data.onboarded) }
    // Boot animation plays once per launch on top of everything; the app is already composed underneath it.
    var booting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    // Screens above the tabs. The tabs themselves stay composed underneath, so going back is instant
    // and every scroll position, carousel and loaded row is exactly where you left it.
    val stack = remember { mutableStateListOf<NavEntry>() }
    var tab by remember { mutableIntStateOf(0) }
    val bg = MaterialTheme.colorScheme.background
    var barHidden by remember { mutableStateOf(false) }
    val scrollConn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -10f) barHidden = true else if (available.y > 10f) barHidden = false
                return Offset.Zero
            }
        }
    }
    val top = stack.lastOrNull { !it.closing }
    LaunchedEffect(tab, top) { barHidden = false }

    fun push(r: Route) { stack.add(NavEntry(r, tab)) }
    fun pop() { stack.lastOrNull { !it.closing }?.closing = true }
    fun goProfile(page: String) { stack.clear(); openProfilePage(page); tab = 3 }
    val open: (Title) -> Unit = { title -> data.addRecent(title); push(Route.Detail(title)) }
    BackHandler(enabled = top != null) { pop() }

    // Back from an AniList / MyAnimeList sign-in.
    val redirect = AuthRedirect.pending
    LaunchedEffect(redirect) {
        if (redirect != null) {
            val msg = data.handleAuthRedirect(redirect)
            if (msg.isNotBlank()) Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            goProfile("accounts")
            // Cleared last: this is the effect's key, so changing it earlier cancels the sign-in half way.
            AuthRedirect.pending = null
        }
    }
    // Quietly sync the anime lists a moment after launch, and again (at most every 10 min) when the app is reopened.
    val started = TrackerSignals.started
    // Profile lock: coming back after being away longer than the chosen time shows the picker (and PIN) again.
    LaunchedEffect(started) {
        val away = TrackerSignals.stoppedAt
        if (away > 0L && data.activeProfile.locked && System.currentTimeMillis() - away >= data.relockSeconds * 1000L) picking = true
    }
    LaunchedEffect(started) {
        delay(2_500)
        data.autoSync(force = started <= 1)
    }
    // Changes made offline (e.g. episodes watched on a plane) are written as soon as connectivity returns.
    DisposableEffect(Unit) {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { data.onNetworkAvailable() }
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(cb) } }
    }

    var pendingUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        delay(3_000)
        UpdateChecker.autoCheck(ctx.applicationContext)?.let { pendingUpdate = it }
    }

    CompositionLocalProvider(LocalHaze provides haze) {
        Box(Modifier.fillMaxSize().background(bg)) {
            Box(Modifier.fillMaxSize().nestedScroll(scrollConn)) {
                TabsHost(
                    data, tab, { tab = it }, active = top == null,
                    onOpen = open,
                    onCollection = { push(Route.Collection(it)) },
                    onPlayChannel = { ch -> push(Route.Player(ch.url, ch.name)) },
                    onSeeAll = { push(Route.Channels(it)) },
                    onAccounts = { goProfile("accounts") },
                    onPlaylists = { goProfile("playlists") },
                    onAppearance = { push(Route.Appearance) },
                    onDownloads = { push(Route.Downloads) },
                    onSwitchProfile = { picking = true },
                    barHidden = barHidden
                )
            }
            stack.toList().forEach { e ->
                key(e) {
                    NavLayer(e, active = e === top, bg = bg, onRemove = { stack.remove(e) }) {
                        when (val r = e.route) {
                            Route.Tabs -> Unit
                            Route.Appearance -> TabTheme(3) { AppearanceScreen(onBack = { pop() }) }
                            Route.Downloads -> TabTheme(e.tab) { DownloadsScreen(onBack = { pop() }, onPlay = { url, name, pc -> push(Route.Player(url, name, pc)) }) }
                            is Route.Detail -> DetailScreen(
                                r.title, data, onBack = { pop() }, onOpen = open,
                                onPlay = { url, name, pc -> push(Route.Player(url, name, pc)) },
                                onSources = { goProfile("sources") }
                            )
                            is Route.Collection -> TabTheme(e.tab) { CollectionScreen(r.c, data, onBack = { pop() }, onOpen = open) }
                            is Route.Channels -> TabTheme(2) {
                                ChannelsScreen(data, r.src, onBack = { pop() }, onPlay = { ch -> push(Route.Player(ch.url, ch.name)) })
                            }
                            is Route.Player -> PlayerScreen(r.url, r.title, r.ctx, data, onBack = { pop() })
                        }
                    }
                }
            }
            data.listTarget?.let { t -> ListStatusDialog(data, t, onClose = { data.listTarget = null }) }
            data.trackTarget?.let { t ->
                TrackDialog(data, t, onClose = { data.trackTarget = null }, onConnect = { goProfile("accounts") })
            }
            if (onboarding) OnboardingScreen(data) { data.completeOnboarding(); onboarding = false; picking = false }
            else if (picking) WhoIsWatching(data) { picking = false }
            if (booting) ReikaiBootSplash { booting = false }
            if (!booting && !picking && !onboarding) pendingUpdate?.let { ReikaiUpdateDialog(it) { pendingUpdate = null } }
        }
    }
}

/** Slide-and-fade entrance / exit for one screen above the tabs: a single cheap transform, no re-composition. */
@Composable
private fun NavLayer(e: NavEntry, active: Boolean, bg: Color, onRemove: () -> Unit, content: @Composable () -> Unit) {
    LaunchedEffect(e.closing) {
        val spec: AnimationSpec<Float> = spring(0.9f, if (e.closing) 600f else 450f)
        if (e.closing) { e.p.animateTo(0f, spec); onRemove() } else e.p.animateTo(1f, spec)
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val v = e.p.value
                translationX = (1f - v) * size.width * 0.14f
                alpha = v
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .background(bg)
    ) {
        CompositionLocalProvider(LocalRouteActive provides active) { content() }
    }
}

/**
 * The four tabs. Each one stays composed once visited (state, scroll and carousels survive tab switches and
 * detail pages); switching only cross-fades, and hidden tabs are measured at zero size so they cost nothing.
 */
@Composable
private fun TabsHost(
    data: AppData, tab: Int, onTab: (Int) -> Unit, active: Boolean,
    onOpen: (Title) -> Unit, onCollection: (MediaCollection) -> Unit, onPlayChannel: (Channel) -> Unit,
    onSeeAll: (LiveSource) -> Unit, onAccounts: () -> Unit, onPlaylists: () -> Unit,
    onAppearance: () -> Unit, onSwitchProfile: () -> Unit, onDownloads: () -> Unit,
    barHidden: Boolean = false
) {
    val homeState = rememberLazyListState()
    val animeState = rememberLazyListState()
    val liveState = rememberLazyListState()
    val visited = remember { mutableListOf(tab) }
    if (tab !in visited) visited.add(tab)
    val displayed = visited.toList()
    val selectedIndex = displayed.indexOf(tab)

    val haze = LocalHaze.current
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().then(if (haze != null) Modifier.hazeSource(haze) else Modifier)) {
        // Every visited tab stays composed (scroll, carousels and loaded rows survive),
        // but only the selected one is measured and placed. Switching is instant: no cross-fade, no re-measure of
        // hidden lists, no half-transparent frames while two heavy screens are drawn on top of each other.
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                displayed.forEach { i ->
                    key(i) {
                        Box(Modifier.fillMaxSize().graphicsLayer()) {
                            CompositionLocalProvider(LocalRouteActive provides (active && i == tab)) {
                                TabTheme(i) {
                                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                        when (i) {
                                            0 -> HomeScreen(data, homeState, onOpen, onCollection, onDownloads)
                                            1 -> AnimeScreen(data, animeState, onOpen, onCollection, onAccounts, onDownloads)
                                            2 -> LiveScreen(data, liveState, onPlayChannel, onSeeAll, onPlaylists, onDownloads)
                                            else -> ProfileScreen(data, onOpen, onAppearance, onSwitchProfile)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val placeable = measurables[selectedIndex].measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
      }
        TabTheme(tab) {
            ProgressiveBlurEdge(top = false, height = 150.dp, modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f))
            FlixBottomBar(tab, onTab, data.activeProfile, barHidden, Modifier.align(Alignment.BottomCenter).zIndex(3f))
        }
    }
}

/**
 * Floating capsule glass bar: graphite tint over a real Haze blur (API 31+, opaque graphite below that), a hairline
 * translucent rim and one restrained shadow. A single dark-accent capsule slides behind the selected destination;
 * its icon takes the accent colour and its label turns bright. Inactive items are plain muted icon + label.
 * The Profile destination shows the active profile's avatar inside a round accent-coloured ring.
 */
@Composable
private fun FlixBottomBar(selected: Int, onSelect: (Int) -> Unit, profile: com.raman.coverflix.data.UserProfile, collapsed: Boolean, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val haze = LocalHaze.current
    val accent by animateColorAsState(cs.primary, tween(250, easing = FlixMotion.Standard), label = "navAccent")
    val shape = RoundedCornerShape(FlixDims.navRadius)
    val blur = android.os.Build.VERSION.SDK_INT >= 31
    val graphite = Color(0xFF111113)
    val idle = Color.White.copy(alpha = 0.50f)
    // Scroll down: the bar shrinks to a slim icon-only capsule; scroll up (or switch tab): it grows back.
    val cRaw by animateFloatAsState(if (collapsed) 1f else 0f, spring(dampingRatio = 1f, stiffness = 420f), label = "navCollapse")
    val c = cRaw.coerceIn(0f, 1f) // spring overshoot would give negative sizes / fractions > 1 and crash
    val barHeight = FlixDims.navHeight - (FlixDims.navHeight - 56.dp) * c
    val widthFraction = 1f - 0.36f * c
    val glass = HazeStyle(
        backgroundColor = graphite,
        tints = listOf(HazeTint(graphite.copy(alpha = 0.66f))),
        blurRadius = 24.dp, noiseFactor = 0.02f
    )

    Box(
        modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = FlixDims.navSidePad, vertical = FlixDims.cardGap),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            Modifier.widthIn(max = 440.dp).fillMaxWidth(widthFraction).height(barHeight)
                .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
                .clip(shape)
                .then(if (haze != null && blur) Modifier.hazeEffect(haze, glass) else Modifier)
                .background(graphite.copy(alpha = if (blur && haze != null) 0.30f else 0.94f))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
        ) {
            val inset = 8.dp - 3.dp * c
            val slot = (maxWidth - inset * 2) / tabs.size
            // The indicator is one capsule that glides between slots (~250 ms, critically damped: no wobble).
            // Animate only the (unitless) slot index; the pixel offset is derived each frame from the current width,
            // so resizing the bar never restarts a spring and the pill can't wobble while it shrinks.
            val idx by animateFloatAsState(selected.toFloat(), tween(260, easing = FlixMotion.Standard), label = "navPill")
            Box(
                Modifier.offset { IntOffset((inset + slot * idx).roundToPx(), 0) }.width(slot).fillMaxHeight()
                    .padding(vertical = inset, horizontal = 2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.18f))
            )
            Row(Modifier.fillMaxSize().padding(horizontal = inset)) {
                tabs.forEachIndexed { i, tab ->
                    val sel = i == selected
                    val iconTint by animateColorAsState(if (sel) accent else idle, tween(250, easing = FlixMotion.Standard), label = "navIcon")
                    val labelTint by animateColorAsState(if (sel) Color.White.copy(alpha = 0.96f) else idle, tween(250, easing = FlixMotion.Standard), label = "navLabel")
                    val lift by animateFloatAsState(if (sel) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "navLift")
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50))
                            .semantics { role = Role.Tab; this.selected = sel }
                            .bounceClick {
                                if (!sel) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.size(28.dp).graphicsLayer { val sc = 1f + 0.06f * lift; scaleX = sc; scaleY = sc }, Alignment.Center) {
                            if (tab.isProfile) {
                                // Avatar in a round ring in the accent colour (dimmer while another tab is selected).
                                val ringAlpha by animateFloatAsState(if (sel) 1f else 0.65f, tween(250, easing = FlixMotion.Standard), label = "navRing")
                                Box(
                                    Modifier.size(28.dp).border(2.dp, accent.copy(alpha = ringAlpha), CircleShape).padding(3.dp),
                                    Alignment.Center
                                ) { ProfilePic(profile, 22.dp, circle = true, ring = false) }
                            } else {
                                val outline = tab.icon!!
                                val solid = tab.iconSolid!!
                                Crossfade(sel, animationSpec = tween(160), label = "navIconFill") { isOn ->
                                    Icon(if (isOn) solid else outline, tab.label, Modifier.size(24.dp), tint = iconTint)
                                }
                            }
                        }
                        // label folds away with the collapse (height + fade), leaving the icon centred
                        Box(
                            Modifier.padding(top = 5.dp * (1f - c)).height(16.dp * (1f - c)).graphicsLayer { alpha = 1f - c }
                                .clip(RoundedCornerShape(0.dp)),
                            Alignment.TopCenter
                        ) {
                            Text(
                                tab.label, maxLines = 1, softWrap = false, color = labelTint,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
