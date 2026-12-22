package com.raman.coverflix.ui

import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.activity.compose.BackHandler
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.zIndex
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.derivedStateOf
import com.raman.coverflix.data.MediaCollection
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.Crossfade
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.raman.coverflix.ui.glass.backdrops.layerBackdrop
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PersonRef
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.PlaybackSession
import com.raman.coverflix.data.Prefs
import com.raman.coverflix.data.Title

sealed interface Route {
    data object Tabs : Route
    data object Appearance : Route
    data object Downloads : Route
    data class Detail(val title: Title, val resume: Boolean = false) : Route
    data class Collection(val c: MediaCollection) : Route
    data class Manga(val screen: MangaRoute) : Route
    data class Schedule(val unused: Boolean = true) : Route
    data class Person(val ref: PersonRef) : Route
    data object Profile : Route
}

/** False while a screen is covered by another one (or a tab is hidden): autoplaying carousels and trailers pause. */
val LocalRouteActive = compositionLocalOf { true }

/** False while a page is still animating in: it holds back heavy work until the motion has finished. */
val LocalNavSettled = compositionLocalOf { true }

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

/**
 * The screen the viewer left, kept in memory for as long as the process lives. When the activity is rebuilt while the
 * process is still running (reopened after Back, recreated by Android, launcher tapped while it sat in the background),
 * the app comes back exactly as it was: same tab, same pages, same video in the same mode at the same second, playing if
 * it was playing. Once the process is gone this is empty, and a fresh launch starts normally (see PlaybackSession).
 */
private object LiveState {
    class Snap(val tab: Int, val routes: List<Pair<Route, Int>>, val watch: WatchSession?)
    var snap: Snap? = null
    fun take(): Snap? = snap.also { snap = null }
}

/** A notification was tapped: the title to open once the app is on screen (set by MainActivity). */
object OpenRequest {
    var pending by mutableStateOf<Title?>(null)
}

/** One screen above the tabs. Identity (not data equality) so the same title can be opened twice. */
private class NavEntry(val route: Route, val tab: Int, shown: Boolean = false) {
    val p = Animatable(if (shown) 1f else 0f)
    var closing by mutableStateOf(false)
}

internal class NavTab(val label: String, val icon: ImageVector, val iconSolid: ImageVector)

/**
 * The destinations, indexed by tab id (the order here is the default order; the viewer can hide and reorder them in
 * Settings → Navigation bar). One Lucide icon family: outline, with a filled twin while selected.
 * The profile is the avatar button at the top right of every tab.
 */
internal val NavTabs = listOf(
    NavTab("Movies", Ti.LuClapperboard, Ti.LuClapperboardFilled),
    NavTab("Anime", Ti.LuSparkles, Ti.LuSparklesFilled),
    NavTab("Manga", Ti.LuBook, Ti.LuBookFilled),
    NavTab("Downloads", Ti.DownloadSquare, Ti.DownloadSquareFilled),
    NavTab("Settings", Ti.Settings, Ti.SettingsFilled)
)

@Composable
fun CoverFlixApp() {
    val ctx = LocalContext.current
    val data = remember { AppData(Prefs(ctx.applicationContext)) }
    remember { DownloadFolder.init(ctx) }
    // Process still alive (app was only in the background): come back exactly as it was left.
    val live = remember { LiveState.take().takeIf { data.onboarded } }
    // Process was gone: a video left open last time waits in the mini player, paused, once the app has started normally.
    var cold by remember { mutableStateOf(if (live == null) PlaybackSession.load(ctx.applicationContext).takeIf { data.onboarded } else null) }
    // "Who's watching?" is the first thing you see on every launch, like other streaming apps (survives rotation).
    // Coming back to a live process skips it (the profile lock below still asks again after the chosen time away).
    var picking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(live == null) }
    // First launch ever: full-screen tutorial + profile creation instead of the picker.
    var onboarding by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!data.onboarded) }
    // Boot animation plays once per launch on top of everything; the app is already composed underneath it.
    var booting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(live == null) }
    // Screens above the tabs. The tabs themselves stay composed underneath, so going back is instant
    // and every scroll position, carousel and loaded row is exactly where you left it.
    val stack = remember { mutableStateListOf<NavEntry>().also { l -> live?.routes?.forEach { (r, t) -> l.add(NavEntry(r, t, shown = true)) } } }
    // The video (watch page, full screen or mini bar) lives above the stack and survives navigating underneath it.
    var watch by remember { mutableStateOf(live?.watch) }
    val watchCovers = watch?.let { it.mode != WatchMode.MINI } == true
    // A fresh launch always opens on Movies.
    var navHidden by remember { mutableStateOf(false) }
    // A fresh launch opens on the first tab of the viewer's bar (Movies by default); a hidden tab falls back to it too.
    var tab by remember { mutableIntStateOf((live?.tab ?: data.navTabs.first()).let { if (it in data.navTabs) it else data.navTabs.first() }) }
    LaunchedEffect(data.navTabs.toList()) { if (tab !in data.navTabs) tab = data.navTabs.first() }
    // Leaving (activity rebuilt, Back-exit, Android reclaiming the window): remember everything for the same process.
    // Declared before the video, so the player has already stored its position when this runs.
    DisposableEffect(Unit) {
        onDispose {
            LiveState.snap = LiveState.Snap(
                tab,
                // A detail page opened from "Continue watching" must not start the video a second time when rebuilt.
                stack.filter { !it.closing }.map { e -> (e.route.let { r -> if (r is Route.Detail && r.resume) r.copy(resume = false) else r }) to e.tab },
                watch?.rebuilt()
            )
        }
    }
    // Fresh launch: once onboarding / "Who's watching?" are done, the last video appears in the mini player, paused.
    // Only for the profile that was watching it, so nobody else's progress gets written.
    LaunchedEffect(picking, onboarding) {
        val c = cold ?: return@LaunchedEffect
        if (picking || onboarding) return@LaunchedEffect
        cold = null
        if (watch == null && (c.profile < 0 || c.profile == data.activeProfileId)) {
            watch = WatchSession(c.url, c.title, c.ctx, c.pos, startPaused = true).also { it.mode = WatchMode.MINI }
        }
    }
    LaunchedEffect(data.activeProfileId) {
        com.raman.coverflix.manga.MangaPrefs.init(ctx)
        com.raman.coverflix.manga.MangaStore.load(ctx, data.activeProfileId)
    }
    val bg = MaterialTheme.colorScheme.background
    val top = stack.lastOrNull { !it.closing }
    LaunchedEffect(tab, top) { navHidden = false }
    // The avatar button at the top right of every tab opens the profile page above the tabs.
    // Swiping the avatar up / down moves between profiles; a locked one asks for its PIN first.
    val unlockFor = remember { mutableStateOf<com.raman.coverflix.data.UserProfile?>(null) }
    var dropMenu by remember { mutableStateOf<DropMenu?>(null) }
    var dropOpen by remember { mutableStateOf(false) }
    val miniGlass = rememberTopBackdrop()
    var profileMenu by remember { mutableStateOf(false) }
    var profileShown by remember { mutableStateOf(false) }
    val openProfile = { if (stack.none { it.route == Route.Profile && !it.closing }) stack.add(NavEntry(Route.Profile, tab)) }
    val profileButton = remember(data) {
        val f: @Composable () -> Unit = {
            // Touch: the avatar opens a small menu. TV has no pointer to drop it from, so it goes straight to the page.
            ProfileTopButton(data, onLocked = { unlockFor.value = it }) {
                if (FlixLayout.isTv) openProfile() else { profileMenu = true; profileShown = true }
            }
        }
        f
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun push(r: Route) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        stack.add(NavEntry(r, tab))
    }
    fun pop() { stack.lastOrNull { !it.closing }?.closing = true }
    fun goProfile(page: String) { stack.clear(); openProfilePage(page); tab = 4; watch?.mode = WatchMode.MINI }
    val open: (Title) -> Unit = { title -> data.addRecent(title); push(Route.Detail(title)) }
    // Tapping a "continue watching" card goes straight back into the show at the right episode and second.
    val resumeTitle: (Title) -> Unit = { title -> data.addRecent(title); push(Route.Detail(title, resume = true)) }
    // On TV a video goes straight to full screen (Back still steps to the watch page, then the mini player).
    fun play(url: String, name: String, pc: PlayCtx?) {
        watch = WatchSession(url, name, pc, 0L).also { if (FlixLayout.isTv) it.mode = WatchMode.FULL }
    }
    /** Closing the player on purpose: the saved session ends here, so the next launch starts at home like normal. */
    fun closeWatch() { PlaybackSession.clear(ctx.applicationContext); watch = null }

    // Double-press Back to exit, on every tab. Registered before everything else, so it has the lowest priority:
    // search bars, profile pages, detail screens, the watch page and its panels all get Back first.
    val activity = ctx as? android.app.Activity
    var exitArmed by remember { mutableStateOf(false) }
    val atRoot = top == null && !picking && !onboarding && !booting && (watch == null || watch?.mode == WatchMode.MINI)
    // First start (or first start after this update): ask Mobile or TV once the boot animation is done.
    val askLayout = !booting && !onboarding && !FlixLayout.chosen
    val tv = FlixLayout.isTv
    LaunchedEffect(exitArmed) { if (exitArmed) { delay(2_000); exitArmed = false } }
    BackHandler(enabled = atRoot) {
        if (exitArmed) activity?.finish() else exitArmed = true
    }
    BackHandler(enabled = top != null) { pop() }

    // A tapped notification opens its title (after the picker, which sits on top anyway).
    val openReq = OpenRequest.pending
    LaunchedEffect(openReq) {
        if (openReq != null) {
            watch?.let { if (it.mode != WatchMode.MINI) it.mode = WatchMode.MINI }
            tab = (if (openReq.kind == com.raman.coverflix.data.Kind.ANIME) 1 else 0).let { if (it in data.navTabs) it else data.navTabs.first() }
            open(openReq)
            OpenRequest.pending = null
        }
    }
    // Ask once for permission to post release / trending / airing alerts, after the first screens are out of the way.
    LaunchedEffect(picking, onboarding, booting) {
        if (!picking && !onboarding && !booting) {
            delay(1_200)
            runCatching { activity?.let { ReleaseNotifier.askPermissionOnce(it) } }
        }
    }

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
        runCatching { data.autoSync(force = started <= 1) }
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
        runCatching { UpdateChecker.autoCheck(ctx.applicationContext) }.getOrNull()?.let { pendingUpdate = it }
    }

    val sheets = remember { SheetHostState() }
    CompositionLocalProvider(
        LocalSheetHost provides sheets.takeIf { !tv },
        LocalProfileButton provides profileButton, LocalCardMenu provides { t: com.raman.coverflix.data.Title -> data.listTarget = t },
        LocalDropMenu provides { m: DropMenu -> dropMenu = m; dropOpen = true },
        LocalHapticFeedback provides rememberFlixHapticFeedback(),
        LocalMiniInset provides 0.dp,
        // TV: every plain clickable shows the white focus ring instead of a ripple nobody can see from the couch.
        LocalIndication provides (if (tv) FocusRing else LocalIndication.current)
    ) {
        // Screens fully hidden under an opaque page (a details page, the full-screen player) are skipped when drawing:
        // a TV box then renders one screen per frame instead of two or three stacked heavy ones.
        val stackCovers by remember { derivedStateOf { stack.any { !it.closing && it.p.value > 0.999f } } }
        val playerCovers = watch?.mode == WatchMode.FULL
        // The add-to-list menu drops from wherever the finger last went down, over a frosted copy of the app.
        val press = remember { arrayOf(androidx.compose.ui.geometry.Offset.Zero) }
        var menuTitle by remember { mutableStateOf<com.raman.coverflix.data.Title?>(null) }
        data.listTarget?.let { menuTitle = it }
        val menuBackdrop = com.raman.coverflix.ui.glass.backdrops.rememberLayerBackdrop(onDraw = remember(bg) {
            val draw: androidx.compose.ui.graphics.drawscope.ContentDrawScope.() -> Unit = { drawRect(bg); drawContent() }
            draw
        })
        val sheetBackdrop = com.raman.coverflix.ui.glass.backdrops.rememberLayerBackdrop(onDraw = remember(bg) {
            val draw: androidx.compose.ui.graphics.drawscope.ContentDrawScope.() -> Unit = { drawRect(bg); drawContent() }
            draw
        })
        val menuGlass = !tv && glassNavSupported()
        Box(Modifier.fillMaxSize().background(bg).onFocusChanged { TvFocus.hasFocus = it.hasFocus }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }?.let { press[0] = it.position }
                    }
                }
            }) {
            // Everything the menus frost (pages and open sheets). Recorded only while a menu is up.
            Box(Modifier.fillMaxSize().then(if (menuGlass && (menuTitle != null || profileShown || dropMenu != null)) Modifier.layerBackdrop(menuBackdrop) else Modifier)) {
            // Everything the sheets frost. Recorded only while one is open.
            Box(Modifier.fillMaxSize().then(if (menuGlass && sheets.isOpen) Modifier.layerBackdrop(sheetBackdrop) else Modifier)) {
            // The tabs and pages under the mini player: recorded so its bar can be glass over them.
            Box(Modifier.fillMaxSize().recordTopBackdrop(miniGlass)) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = if (stackCovers || playerCovers) 0f else 1f }
            ) {
                TabsHost(
                    data, tab, { tab = it }, active = top == null && !watchCovers && !picking && !onboarding && !booting && !askLayout,
                    onOpen = open,
                    onResume = resumeTitle,
                    onSchedule = { push(Route.Schedule()) },
                    onCollection = { push(Route.Collection(it)) },
                    onManga = { push(Route.Manga(it)) },
                    onMangaSources = { goProfile("manga_sources") },
                    onAccounts = { goProfile("accounts") },
                    onAppearance = { push(Route.Appearance) },
                    onDownloads = { push(Route.Downloads) },
                    onPlayDownload = { url, name, pc -> play(url, name, pc) },
                    onSwitchProfile = { picking = true },
                    navHidden = navHidden, onNavHidden = { navHidden = it }
                )
            }
            val shown = stack.toList()
            shown.forEachIndexed { idx, e ->
                key(e) {
                    NavLayer(
                        e, active = e === top && !watchCovers && !askLayout, bg = bg, onRemove = { stack.remove(e) },
                        hidden = { playerCovers || shown.subList(idx + 1, shown.size).any { !it.closing && it.p.value > 0.999f } }
                    ) {
                        when (val r = e.route) {
                            Route.Tabs -> Unit
                            Route.Profile -> TabTheme(4) { ProfilePageScreen(data, open, onSwitchProfile = { picking = true }, onBack = { pop() }) }
                            Route.Appearance -> TabTheme(4) { AppearanceScreen(onBack = { pop() }) }
                            Route.Downloads -> TabTheme(e.tab) { DownloadsScreen(onBack = { pop() }, onPlay = { url, name, pc -> play(url, name, pc) }) }
                            is Route.Schedule -> TabTheme(1) { ScheduleScreen(data, onBack = { pop() }, onOpen = open) }
                            is Route.Detail -> DetailScreen(
                                r.title, data, onBack = { pop() }, onOpen = open, autoResume = r.resume,
                                onPlay = { url, name, pc -> play(url, name, pc) },
                                onSources = { goProfile("sources") },
                                onPerson = { push(Route.Person(it)) }
                            )
                            is Route.Person -> TabTheme(e.tab) { PersonScreen(r.ref, data, onBack = { pop() }, onOpen = open) }
                            is Route.Collection -> TabTheme(e.tab) { CollectionScreen(r.c, data, onBack = { pop() }, onOpen = open) }
                            is Route.Manga -> TabTheme(2) {
                                val openManga = { next: MangaRoute ->
                                    // Migration finishing replaces the search screen, so Back doesn't return to it.
                                    if (r.screen is MangaRoute.Search && r.screen.migrateFrom != null) pop()
                                    push(Route.Manga(next))
                                }
                                when (val screen = r.screen) {
                                    is MangaRoute.Source -> MangaSourceScreen(data, screen, openManga, onBack = { pop() })
                                    is MangaRoute.Search -> MangaSearchScreen(data, screen, openManga, onBack = { pop() })
                                    is MangaRoute.Details -> MangaDetailScreen(screen.key, openManga, onBack = { pop() })
                                    is MangaRoute.Reader -> MangaReaderScreen(screen.key, screen.chapterUrl, onBack = { pop() })
                                    MangaRoute.Extensions -> MangaExtensionsScreen(data, onBack = { pop() })
                                    MangaRoute.Library -> MangaLibraryScreen(data, openManga, onBack = { pop() })
                                }
                            }
                        }
                    }
                }
            }
            }
            // Bottom nav is covered by detail screens; on the tabs the mini bar sits just above it.
            val miniBottom by animateDpAsState(
                if (top != null) 0.dp else if (tv) 24.dp else if (navHidden) 0.dp
                else if (data.navStyle == "floating") FlixDims.navFloatHeight + FlixDims.navFloatGap + 6.dp else FlixDims.navHeight, spring(dampingRatio = 1f, stiffness = 400f), label = "miniBottom"
            )
            watch?.let { s ->
                key(s) {
                    // The mini player stays reachable from the tabs with the remote, so it never blocks focus.
                    val reading = (top?.route as? Route.Manga)?.screen is MangaRoute.Reader && s.mode == WatchMode.MINI
                    Box(Modifier.fillMaxSize().offset(x = if (reading) 10_000.dp else 0.dp).tvLayer(active = s.mode != WatchMode.MINI && !askLayout, block = false)) {
                        WatchOverlay(s, data, miniBottom, miniGlass.takeIf { glassNavSupported() && !tv }, onClose = { closeWatch() }, onOpenTitle = { t -> s.mode = WatchMode.MINI; open(t) })
                    }
                }
            }
            AnimatedVisibility(
                visible = exitArmed, modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 2 }, exit = fadeOut(tween(200))
            ) {
                val pill = RoundedCornerShape(50)
                Text(
                    "Press back again to exit",
                    Modifier.navigationBarsPadding().padding(bottom = if (tv) 40.dp else if (watch != null) 164.dp else 80.dp)
                        .shadow(10.dp, pill).clip(pill).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 20.dp, vertical = 11.dp),
                    color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                )
            }
            data.trackTarget?.let { t ->
                TrackDialog(data, t, onClose = { data.trackTarget = null }, onConnect = { goProfile("accounts") })
            }
            unlockFor.value?.let { pr ->
                PinEntryDialog(
                    "Enter PIN", "${pr.name} is locked", { data.checkPin(pr.id, it) }, { unlockFor.value = null },
                    { unlockFor.value = null; data.switchProfile(pr.id) }
                )
            }
            if (onboarding) OnboardingScreen(data) { data.completeOnboarding(); onboarding = false; picking = false }
            else if (picking) WhoIsWatching(data) { picking = false }
            if (booting) ReikaiBootSplash { booting = false }
            if (!booting && !picking && !onboarding && !askLayout) pendingUpdate?.let { ReikaiUpdateDialog(it) { pendingUpdate = null } }
            if (askLayout) LayoutPickerDialog(onDone = { })
            // One question at a time: the folder is asked after the layout, the tutorial and the profile picker.
            else if (!booting && !picking && !onboarding && !DownloadFolder.asked) DownloadFolderDialog()
            }
            SheetLayer(sheets, sheetBackdrop.takeIf { menuGlass })
            }
            // TV keeps the dialog, which holds the remote's focus.
            if (tv) data.listTarget?.let { t -> ListStatusDialog(data, t, onClose = { data.listTarget = null }) }
            else menuTitle?.let { t ->
                ListStatusMenu(data, t, press[0], menuBackdrop.takeIf { menuGlass }, onGone = { menuTitle = null; data.listExtra = null })
            }
            dropMenu?.let { m ->
                GlassMenuHost(dropOpen, press[0], menuBackdrop.takeIf { menuGlass }, onClose = { dropOpen = false }, onGone = { dropMenu = null }) {
                    m.title?.let {
                        androidx.compose.material3.Text(
                            it, Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                            color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1
                        )
                    }
                    m.items.forEach { item -> MenuRow(item.label, item.icon, item.selected) { item.onClick(); dropOpen = false } }
                }
            }
            if (!tv && profileShown) ProfileMenu(
                data, profileMenu, press[0], menuBackdrop.takeIf { menuGlass },
                onClose = { profileMenu = false }, onGone = { profileShown = false },
                onOpenProfile = { openProfile() }, onSwitch = { picking = true }
            )
        }
    }
}

/** Slide-and-fade entrance / exit for one screen above the tabs: a single cheap transform, no re-composition. */
@Composable
private fun NavLayer(
    e: NavEntry, active: Boolean, bg: Color, onRemove: () -> Unit, hidden: () -> Boolean = { false },
    content: @Composable () -> Unit
) {
    val hiddenNow = androidx.compose.runtime.rememberUpdatedState(hidden)
    val covered by remember { derivedStateOf { hiddenNow.value() } }
    var settled by remember { mutableStateOf(e.p.value >= 1f) }
    LaunchedEffect(e.closing) {
        if (e.closing) {
            e.p.animateTo(0f, tween(260, easing = FlixMotion.Exit))
            onRemove()
        } else if (e.p.value < 1f) {
            // Let the new page compose, measure and draw once before the clock starts. Otherwise that slow first frame
            // is counted as animation time: the card opens a little, freezes, then jumps to full size.
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            e.p.animateTo(1f, tween(380, easing = FlixMotion.Enter))
            settled = true
        }
    }
    val origin = remember { androidx.compose.ui.graphics.TransformOrigin(TapOrigin.x, TapOrigin.y) }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val v = e.p.value
                transformOrigin = origin
                scaleX = 0.90f + 0.10f * v; scaleY = scaleX
                clip = v < 0.999f
                shape = RoundedCornerShape(32.dp * (1f - v).coerceIn(0f, 1f))
                // Solid within the first third, and faded as ONE layer: fading each child separately let the tabs show
                // through the artwork and gradients, which looked like flicker. The tiny floor keeps the warm-up frames drawn.
                alpha = if (covered) 0f else (v / 0.35f).coerceIn(if (e.closing) 0f else 0.01f, 1f)
            }
            .background(bg)
            .tvLayer(active)
    ) {
        CompositionLocalProvider(LocalRouteActive provides active, LocalNavSettled provides settled) { content() }
    }
}

/**
 * The four tabs. Each one stays composed once visited (state, scroll and carousels survive tab switches and
 * detail pages); switching only cross-fades, and hidden tabs are measured at zero size so they cost nothing.
 */
@Composable
private fun TabsHost(
    data: AppData, tab: Int, onTab: (Int) -> Unit, active: Boolean,
    onOpen: (Title) -> Unit, onResume: (Title) -> Unit, onSchedule: () -> Unit,
    onCollection: (MediaCollection) -> Unit, onManga: (MangaRoute) -> Unit,
    onMangaSources: () -> Unit, onAccounts: () -> Unit,
    onAppearance: () -> Unit, onSwitchProfile: () -> Unit, onDownloads: () -> Unit,
    onPlayDownload: (String, String, PlayCtx?) -> Unit,
    navHidden: Boolean = false, onNavHidden: (Boolean) -> Unit = {}
) {
    val homeState = rememberLazyListState()
    val animeState = rememberLazyListState()
    val mangaState = rememberLazyListState()
    val visited = remember { mutableListOf(tab) }
    if (tab !in visited) visited.add(tab)
    val displayed = visited.toList()
    val selectedIndex = displayed.indexOf(tab)

    val tv = FlixLayout.isTv
    // Bottom bar: slides away while you scroll down and comes back as soon as you scroll up (or switch tab).
    val hide = remember { Animatable(0f) }
    LaunchedEffect(navHidden) { hide.animateTo(if (navHidden) 1f else 0f, tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val setHidden by androidx.compose.runtime.rememberUpdatedState(onNavHidden)
    val navConn = remember {
        object : NestedScrollConnection {
            var acc = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy == 0f) return Offset.Zero
                if ((dy > 0f) != (acc > 0f)) acc = 0f
                acc += dy
                if (acc < -56f) setHidden(true) else if (acc > 40f) setHidden(false)
                return Offset.Zero
            }
        }
    }
    val navInsetPx = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    // Floating liquid-glass bar: the page is recorded into a layer the glass samples (blur + lens). Only done while the
    // floating style is on and the phone can blur (Android 12+); otherwise the pages draw exactly as before.
    val floating = !tv && data.navStyle == "floating"
    val glass = floating && glassNavSupported()
    val pageBg = MaterialTheme.colorScheme.background
    val paintBackdrop: androidx.compose.ui.graphics.drawscope.ContentDrawScope.() -> Unit = remember(pageBg) { { drawRect(pageBg); drawContent() } }
    val backdrop = com.raman.coverflix.ui.glass.backdrops.rememberLayerBackdrop(onDraw = paintBackdrop)
    // TV: one requester per rail item, so Back (and entering the rail) lands on the current tab.
    val railFocus = remember { List(NavTabs.size) { androidx.compose.ui.focus.FocusRequester() } }
    var contentFocused by remember { mutableStateOf(false) }
    // TV: Back from inside a tab first moves to the side menu, like Google TV; from the menu it exits as usual.
    BackHandler(enabled = tv && active && contentFocused) { runCatching { railFocus[tab].requestFocus() } }
    Box(Modifier.fillMaxSize().tvLayer(active).then(if (tv) Modifier else Modifier.nestedScroll(navConn))) {
      Box(
          Modifier.fillMaxSize().padding(start = if (tv) TvRailWidth else 0.dp)
              // Phones: the page ends where the opaque bottom bar starts, so nothing hides behind it; as the bar slides
              // away the page grows into the freed space (read in the layout phase, so no recomposition per frame).
              .then(
                  if (tv) Modifier else Modifier.layout { m, c ->
                      // Floating: the page runs under the bar and only stops at the system bar.
                      val bar = if (data.navStyle == "floating") 0f else FlixDims.navHeight.toPx()
                      val reserve = Math.round((bar + navInsetPx) * (1f - hide.value))
                      val h = (c.maxHeight - reserve).coerceAtLeast(0)
                      val p = m.measure(c.copy(minHeight = h, maxHeight = h))
                      layout(p.width, c.maxHeight) { p.place(0, 0) }
                  }
              )
              .then(if (glass) Modifier.layerBackdrop(backdrop) else Modifier)
              .then(
                  if (tv) Modifier.onFocusChanged { contentFocused = it.hasFocus }
                      // Right from the menu returns to the card that was focused before, not the nearest one.
                      .focusGroup().focusRestorer()
                  else Modifier
              )
      ) {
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
                                            0 -> HomeScreen(data, homeState, onOpen, onCollection, onDownloads, onResume)
                                            1 -> AnimeScreen(data, animeState, onOpen, onCollection, onAccounts, onDownloads, onResume, onSchedule)
                                            2 -> MangaScreen(data, mangaState, onManga)
                                            3 -> DownloadsScreen(onBack = null, onPlay = onPlayDownload)
                                            else -> ProfileScreen(data, onOpen, onAppearance, onSwitchProfile, onManga)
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
            if (tv) {
                FlixSideRail(tab, data.navTabs.toList(), onTab, railFocus, Modifier.align(Alignment.CenterStart).zIndex(3f))
            } else if (floating) {
                FloatingGlassBar(tab, data.navTabs.toList(), if (glass) backdrop else null, onTab, { hide.value }, Modifier.align(Alignment.BottomCenter).zIndex(3f))
            } else {
                FlixBottomBar(tab, data.navTabs.toList(), onTab, { hide.value }, Modifier.align(Alignment.BottomCenter).zIndex(3f))
            }
        }
    }
}

/**
 * Stacked style: docked, fully opaque bottom bar: page colour, a single divider on top, and each destination stacked as
 * a small icon over its name. The current one swaps to its filled icon and takes the accent (white with the Mono accent).
 */
@Composable
private fun FlixBottomBar(
    selected: Int, ids: List<Int>, onSelect: (Int) -> Unit, hide: () -> Float, modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().graphicsLayer { translationY = hide() * size.height }
            .background(cs.background).navigationBarsPadding().height(FlixDims.navHeight)
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(cs.surfaceContainerHigh))
        Row(Modifier.fillMaxSize()) {
            ids.forEach { id ->
                val tab = NavTabs[id]
                val sel = id == selected
                val tint by animateColorAsState(if (sel) cs.primary else cs.onSurface, tween(180), label = "navTint")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .semantics { role = Role.Tab; this.selected = sel }
                        .bounceClick(if (sel) Haptic.TICK else Haptic.CLICK) { if (!sel) onSelect(id) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Icon(if (sel) tab.iconSolid else tab.icon, null, Modifier.size(22.dp), tint = tint)
                    Text(
                        tab.label, Modifier.padding(top = 3.dp), color = tint, maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}


/**
 * Round avatar button at the far right of every tab's top bar. A tap opens the profile page; swiping it up or down
 * switches profile, like the account switcher in Google's apps: the avatar follows the finger, the next one slides
 * in from below (or the previous from above) with a scale-and-fade, and it springs into place on release.
 */
@Composable
private fun ProfileTopButton(data: AppData, onLocked: (com.raman.coverflix.data.UserProfile) -> Unit, onClick: () -> Unit) {
    val size = LocalGlassButtonSize.current
    val haptic = LocalHapticFeedback.current
    val hPx = with(androidx.compose.ui.platform.LocalDensity.current) { size.toPx() }
    var dragY by remember { mutableFloatStateOf(0f) }
    val profiles = data.profiles.toList().distinctBy { it.id }
    val n = profiles.size
    val idx = profiles.indexOfFirst { it.id == data.activeProfileId }.coerceAtLeast(0)
    val current = profiles.getOrNull(idx) ?: data.activeProfile
    // Swipe up: the next profile rises from below. Swipe down: the previous one drops in from above.
    val incoming = if (n > 1 && dragY != 0f) profiles[(idx + (if (dragY < 0f) 1 else -1) + n) % n] else null
    val settle = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.78f, stiffness = 380f)

    Box(
        Modifier.size(size).bounceClick(onClick).clip(CircleShape)
            .draggable(
                orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
                enabled = n > 1,
                state = androidx.compose.foundation.gestures.rememberDraggableState { d -> dragY = (dragY + d * 0.9f).coerceIn(-hPx, hPx) },
                onDragStopped = { v ->
                    val list = data.profiles.toList().distinctBy { it.id }
                    val i = list.indexOfFirst { it.id == data.activeProfileId }.coerceAtLeast(0)
                    val dir = when {
                        dragY < -hPx * 0.38f || v < -900f -> 1
                        dragY > hPx * 0.38f || v > 900f -> -1
                        else -> 0
                    }
                    val target = if (dir != 0 && list.size > 1) list[(i + dir + list.size) % list.size] else null
                    if (target == null || target.locked) {
                        androidx.compose.animation.core.animate(dragY, 0f, v, settle) { x, _ -> dragY = x }
                        if (target != null) onLocked(target)
                    } else {
                        androidx.compose.animation.core.animate(dragY, -dir * hPx, v, settle) { x, _ -> dragY = x }
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        data.switchProfile(target.id)
                        dragY = 0f
                    }
                }
            ),
        Alignment.Center
    ) {
        Box(
            Modifier.graphicsLayer {
                val p = (kotlin.math.abs(dragY) / hPx).coerceIn(0f, 1f)
                translationY = dragY * 0.9f
                scaleX = 1f - 0.35f * p; scaleY = 1f - 0.35f * p
                alpha = 1f - 0.9f * p
            }
        ) { ProfilePic(current, size - 10.dp, circle = true, ring = false) }
        if (incoming != null) Box(
            Modifier.graphicsLayer {
                val p = (kotlin.math.abs(dragY) / hPx).coerceIn(0f, 1f)
                translationY = dragY + (if (dragY < 0f) hPx else -hPx)
                scaleX = 0.65f + 0.35f * p; scaleY = 0.65f + 0.35f * p
                alpha = p
            }
        ) { ProfilePic(incoming, size - 10.dp, circle = true, ring = false) }
    }
}

/** Collapsed width of the TV side rail; the tab content is inset by this much. */
private val TvRailWidth = 80.dp
private val TvRailExpanded = 236.dp

/**
 * TV navigation: a slim icon rail on the left that widens with labels while it holds focus (Google TV style).
 * Focused item = solid white pill with dark content; the current tab keeps an accent tint. OK / click switches tab.
 */
@Composable
private fun FlixSideRail(
    selected: Int, ids: List<Int>, onSelect: (Int) -> Unit,
    itemFocus: List<androidx.compose.ui.focus.FocusRequester>, modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var railFocused by remember { mutableStateOf(false) }
    val w by animateDpAsState(if (railFocused) TvRailExpanded else TvRailWidth, spring(dampingRatio = 1f, stiffness = 520f), label = "railWidth")
    Box(
        modifier.fillMaxHeight().width(w)
            .background(if (railFocused) cs.surfaceContainer else cs.background)
            .onFocusChanged { railFocused = it.hasFocus }
    ) {
        Column(
            Modifier.fillMaxHeight().padding(horizontal = 16.dp, vertical = 28.dp)
                // Entering the menu lands on the current tab first time, then on wherever it was left.
                .focusGroup().focusRestorer(itemFocus[selected]),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
        ) {
            ids.forEach { i ->
                val tab = NavTabs[i]
                val sel = i == selected
                val src = remember { MutableInteractionSource() }
                val focused by src.collectIsFocusedAsState()
                val bgc by animateColorAsState(
                    when { focused -> Color.White; sel -> cs.primary.copy(alpha = 0.22f); else -> Color.Transparent },
                    tween(140), label = "railItemBg"
                )
                val fg = when { focused -> Color.Black; sel -> cs.primary; else -> Color.White }
                Row(
                    Modifier.height(48.dp).then(if (railFocused) Modifier.fillMaxWidth() else Modifier.width(48.dp))
                        .focusRequester(itemFocus[i])
                        .clip(RoundedCornerShape(50)).background(bgc)
                        .semantics { role = Role.Tab; this.selected = sel }
                        .clickable(interactionSource = src, indication = null) { if (!sel) onSelect(i) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(24.dp), Alignment.Center) {
                        Icon(if (sel || focused) tab.iconSolid else tab.icon, tab.label, Modifier.size(24.dp), tint = fg)
                    }
                    if (railFocused) Text(
                        tab.label, Modifier.padding(start = 14.dp), color = fg, maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.titleSmall, fontWeight = if (sel || focused) FontWeight.Bold else FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
