package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.raman.coverflix.data.Addons
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Detail
import com.raman.coverflix.data.Jikan
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.Tmdb

/** Extra details about what is playing; every field fills in when (and if) it can be fetched. */
internal data class PlayerAbout(val detail: Detail? = null, val logo: String? = null, val episodeTitle: String? = null)

@Composable
internal fun rememberPlayerAbout(ctx: PlayCtx?, data: AppData): PlayerAbout {
    var about by remember(ctx?.title?.key, ctx?.videoId) { mutableStateOf(PlayerAbout(logo = ctx?.title?.let { Tmdb.cachedLogo(it) })) }
    LaunchedEffect(ctx?.title?.key, ctx?.videoId) {
        val c = ctx ?: return@LaunchedEffect
        val t = c.title
        if (t.src.startsWith("http")) {
            val addon = data.addonFor(t.src) ?: return@LaunchedEffect
            runCatching { Addons.metaDetail(addon, t.type.ifBlank { "movie" }, t.id) }.getOrNull()?.let { meta ->
                about = about.copy(detail = meta.first, episodeTitle = meta.second.firstOrNull { it.videoId == c.videoId }?.title?.takeIf { it.isNotBlank() })
            }
        } else {
            val detail = runCatching {
                when (t.kind) {
                    Kind.MOVIE, Kind.SERIES -> if (data.tmdbKey.isBlank()) null else Tmdb.detail(data.tmdbKey, t)
                    Kind.ANIME -> if (t.src == AniList.SRC) AniList.detail(t.id) else Jikan.detail(t.id)
                    Kind.FREE -> null
                }
            }.getOrNull()
            about = about.copy(detail = detail)
            val code = Regex("S(\\d+)E(\\d+)").find(c.label)
            if (t.kind == Kind.SERIES && code != null && data.tmdbKey.isNotBlank()) {
                val (s, e) = code.destructured
                val name = runCatching { Tmdb.season(data.tmdbKey, t.id, s.toInt(), detail?.imdbId) }.getOrDefault(emptyList())
                    .firstOrNull { it.number == e.toInt() }?.title
                about = about.copy(episodeTitle = name?.takeIf { it.isNotBlank() })
            }
        }
        if (about.logo == null && data.tmdbKey.isNotBlank() && !Tmdb.logoKnown(t)) {
            about = about.copy(logo = runCatching { Tmdb.logo(data.tmdbKey, t) }.getOrNull())
        }
    }
    return about
}

internal fun metaLine(ctx: PlayCtx, about: PlayerAbout): String = listOfNotNull(
    ctx.title.year.takeIf { it.isNotBlank() },
    (if (com.raman.coverflix.data.Imdb.applies(ctx.title)) com.raman.coverflix.data.Imdb.cached(ctx.title)?.let { "IMDb %.1f".format(it) }
        else ctx.title.rating.takeIf { it > 0 }?.let { "★ %.1f".format(it) }),
    about.detail?.runtime?.takeIf { it.isNotBlank() },
    about.detail?.genres?.take(3)?.joinToString(", ")?.takeIf { it.isNotBlank() }
).joinToString("  •  ")

/** Full-screen "You're watching" card shown while paused. It takes no touches. */
@Composable
internal fun PauseInfoOverlay(ctx: PlayCtx, episode: String?, about: PlayerAbout) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.9f), Color.Black.copy(alpha = 0.55f), Color.Transparent))
        )
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 48.dp, vertical = 24.dp).widthIn(max = 460.dp)) {
            Text("You’re watching", color = Color(0xFFB8B8B8), style = MaterialTheme.typography.titleSmall)
            if (about.logo != null) AsyncImage(
                about.logo, ctx.title.name, Modifier.padding(top = 10.dp).height(76.dp).widthIn(max = 300.dp),
                contentScale = ContentScale.Fit, alignment = Alignment.CenterStart
            ) else Text(
                ctx.title.name, Modifier.padding(top = 8.dp), color = Color.White, fontSize = 34.sp, lineHeight = 38.sp,
                fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            listOfNotNull(episode, about.episodeTitle).joinToString("  •  ").takeIf { it.isNotBlank() }?.let {
                Text(it, Modifier.padding(top = 10.dp), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            metaLine(ctx, about).takeIf { it.isNotBlank() }?.let {
                Text(it, Modifier.padding(top = 8.dp), color = Color(0xFFCCCCCC), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (ctx.title.overview.isNotBlank()) Text(
                ctx.title.overview, Modifier.padding(top = 12.dp), color = Color(0xFFD6D6D6),
                style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The same details inside the About sheet, with the cast. */
@Composable
internal fun PlayerAboutContent(ctx: PlayCtx, episode: String?, about: PlayerAbout) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Text(ctx.title.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        listOfNotNull(episode, about.episodeTitle).joinToString("  •  ").takeIf { it.isNotBlank() }?.let {
            Text(it, Modifier.padding(top = 4.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        metaLine(ctx, about).takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(top = 6.dp), color = PlSecondary, fontSize = 13.sp) }
        if (ctx.title.overview.isNotBlank()) Text(ctx.title.overview, Modifier.padding(top = 10.dp), color = Color(0xFFD6D6D6), fontSize = 14.sp, lineHeight = 21.sp)
        val cast = about.detail?.cast.orEmpty().take(12)
        if (cast.isNotEmpty()) Row(
            Modifier.padding(top = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            cast.forEach { p ->
                Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AsyncImage(p.photo, null, Modifier.size(60.dp).clip(CircleShape).background(PlTile), contentScale = ContentScale.Crop)
                    Text(p.name, Modifier.padding(top = 6.dp), color = Color.White, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
