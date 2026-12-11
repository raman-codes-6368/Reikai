@file:OptIn(ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.foundation.layout.widthIn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AppData
import kotlinx.coroutines.launch
import kotlin.math.abs

private class TutorialPage(val title: String, val body: String)

private val tutorial = listOf(
    TutorialPage("Welcome to Reikai", "Movies, series, anime and live TV in one beautiful app."),
    TutorialPage("Three feeds, one swipe", "Movies, Anime and Live TV each get a featured carousel and shelves of fresh picks. Long-press a poster to save it, pull down to refresh."),
    TutorialPage("Press play, we find the stream", "Add Stremio / Nuvio addons or CloudStream repositories in Settings → Sources. Reikai asks them all at once and starts the best working link."),
    TutorialPage("Your list, your place", "Sync with AniList and MyAnimeList, keep a watchlist and resume exactly where you stopped. Settings is the gear on your Profile tab."),
)

/**
 * First launch only, full screen: a short swipeable tutorial, then profile creation (name, avatar, optional bio).
 * The profile that already exists on a fresh install ("You") is the one that gets filled in, so nothing is duplicated.
 */
@Composable
fun OnboardingScreen(data: AppData, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val total = tutorial.size + 1
    val profilePage = tutorial.size
    val pager = rememberPagerState(pageCount = { total })
    var draft by remember { mutableStateOf(data.activeProfile.copy(name = "", bio = "")) }
    var characters by remember { mutableStateOf(false) }

    val page = pager.currentPage
    val onProfile = page == profilePage
    val canFinish = draft.name.isNotBlank()

    fun go(to: Int) { scope.launch { pager.animateScrollToPage(to.coerceIn(0, total - 1)) } }
    fun finish() {
        if (!canFinish) return
        data.updateProfile(draft.copy(name = draft.name.trim(), bio = draft.bio.trim()))
        onDone()
    }
    // Back steps through the pages; on the first page it leaves the app like anywhere else.
    BackHandler(enabled = page > 0) { go(page - 1) }

    Box(
        Modifier.fillMaxSize().tvOverlay().background(cs.background)
            .scrimClickable { }
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(cs.primary.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.20f), radius = size.width * 0.95f
                    )
                )
            }
    ) {
        // TV: a centred column of phone-like width instead of a page stretched across a 16:9 screen.
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .then(if (FlixLayout.isTv) Modifier.align(Alignment.Center).widthIn(max = 620.dp) else Modifier)
        ) {
            // top row: back arrow (after the first page) and Skip (tutorial pages only)
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp), Alignment.CenterStart) {
                    if (page > 0) GlassIconButton(Ti.ArrowLeft, "Back", { go(page - 1) }, solid = 1f, size = 40.dp)
                }
                Spacer(Modifier.weight(1f))
                if (!onProfile) Text(
                    "Skip", Modifier.clip(CircleShape).clickable { go(profilePage) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                )
            }

            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { p ->
                // distance of this page from the centre: drives the parallax and fade while swiping
                val offset = (pager.currentPage - p) + pager.currentPageOffsetFraction
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        translationX = offset * size.width * 0.25f
                        alpha = (1f - abs(offset)).coerceIn(0f, 1f)
                    }
                ) {
                    if (p < tutorial.size) TutorialContent(p, tutorial[p], active = pager.currentPage == p)
                    else ProfileSetup(
                        draft, { draft = it }, characters, { characters = it }
                    )
                }
            }

            // bottom: page dots + main button
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(total) { i ->
                        val w by animateDpAsState(if (i == page) 24.dp else 7.dp, flixSpring(0.8f, 500f), label = "dotW")
                        val c by animateColorAsState(if (i == page) cs.primary else Color.White.copy(alpha = 0.22f), FlixMotion.tweenFor(200), label = "dotC")
                        Box(Modifier.height(7.dp).width(w).clip(CircleShape).background(c))
                    }
                }
                Spacer(Modifier.height(18.dp))
                BouncyButton(
                    when {
                        onProfile -> "Start watching"
                        page == profilePage - 1 -> "Create my profile"
                        else -> "Next"
                    },
                    if (onProfile) Ti.Play else Ti.ChevronRight,
                    { if (onProfile) finish() else go(page + 1) },
                    Modifier.fillMaxWidth().graphicsLayer { alpha = if (onProfile && !canFinish) 0.4f else 1f },
                    vPad = 18.dp
                )
            }
        }
    }
}

/** One tutorial page: a glowing illustration that springs in when the page becomes current, then the title and text. */
@Composable
private fun TutorialContent(index: Int, page: TutorialPage, active: Boolean) {
    val cs = MaterialTheme.colorScheme
    val pop by animateFloatAsState(if (active) 1f else 0f, flixSpring(0.6f, 260f), label = "tutPop")
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(230.dp).graphicsLayer { val s = 0.7f + 0.3f * pop; scaleX = s; scaleY = s; alpha = pop.coerceIn(0f, 1f) },
            Alignment.Center
        ) {
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawCircle(Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.38f), Color.Transparent)))
                }
            )
            when (index) {
                0 -> Image(painterResource(com.raman.coverflix.R.drawable.reikai_logo), null, Modifier.size(132.dp))
                1 -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeatureTile(Ti.LuClapperboard, "Movies")
                    FeatureTile(Ti.LuSparkles, "Anime")
                    FeatureTile(Ti.LuTv, "Live TV")
                }
                2 -> OnboardIconTile(Ti.Bolt)
                else -> OnboardIconTile(Ti.ListCheck)
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            page.body, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun OnboardIconTile(icon: ImageVector) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(116.dp).clip(RoundedCornerShape(36.dp)).background(cs.primary.copy(alpha = 0.16f))
            .border(1.dp, cs.primary.copy(alpha = 0.45f), RoundedCornerShape(36.dp)),
        Alignment.Center
    ) { Icon(icon, null, Modifier.size(54.dp), tint = cs.primary) }
}

@Composable
private fun FeatureTile(icon: ImageVector, label: String) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.width(66.dp).clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainerHigh)
            .border(0.75.dp, CardBorderColor, RoundedCornerShape(22.dp)).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, Modifier.size(28.dp), tint = cs.primary)
        Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Last page: live preview, name, optional bio and an avatar (emoji or anime character art). Everything else is editable later. */
@Composable
private fun ProfileSetup(
    draft: com.raman.coverflix.data.UserProfile, onDraft: (com.raman.coverflix.data.UserProfile) -> Unit,
    characters: Boolean, onCharacters: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(4.dp))
        ProfilePic(draft, 112.dp, selected = true)
        Text(
            "Create your profile", Modifier.padding(top = 16.dp),
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
        )
        Text(
            "Your watchlist, progress and lists live in your profile. You can add more profiles later.",
            Modifier.padding(top = 8.dp, bottom = 20.dp), color = cs.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
        )
        ProfileField(draft.name, { onDraft(draft.copy(name = it.take(16))) }, "Your name")
        Spacer(Modifier.height(8.dp))
        ProfileField(draft.bio, { onDraft(draft.copy(bio = it.take(80))) }, "Bio (optional)")
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlixChip("Emoji", !characters, { onCharacters(false) })
            FlixChip("Anime characters", characters, { onCharacters(true) })
        }
        Spacer(Modifier.height(14.dp))
        if (!characters) FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AvatarStyles.indices.forEach { i ->
                ProfileAvatar(
                    i, 52.dp, Modifier.bounceClick { onDraft(draft.copy(avatar = i, avatarUrl = "")) },
                    selected = draft.avatarUrl.isBlank() && i == draft.avatar
                )
            }
        } else ImagePicker(
            AniList.PickKind.CHARACTER, setOf(draft.avatarUrl), 68.dp, 68.dp, "Search characters"
        ) { onDraft(draft.copy(avatarUrl = it)) }
        Spacer(Modifier.height(16.dp))
    }
}
