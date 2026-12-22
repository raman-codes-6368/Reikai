package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.raman.coverflix.manga.MangaHost
import com.raman.coverflix.manga.MangaPrefs
import eu.kanade.tachiyomi.source.online.HttpSource

/** Screens of the manga section that open above the tabs. */
sealed interface MangaRoute {
    data class Source(val id: Long, val latest: Boolean = false) : MangaRoute
    data class Search(val query: String = "", val migrateFrom: String? = null) : MangaRoute
    data class Details(val key: String) : MangaRoute
    data class Reader(val key: String, val chapterUrl: String) : MangaRoute
    data object Extensions : MangaRoute
    /** Your library, new chapters, history and downloads. */
    data object Library : MangaRoute
}

/** Cover art, requested with the source's own headers (many sites refuse images without a referer). */
@Composable
fun MangaCover(url: String?, sourceId: Long, title: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val request = remember(url, sourceId) {
        ImageRequest.Builder(ctx).data(url).crossfade(true).apply {
            (MangaHost.get(ctx).ref(sourceId)?.source as? HttpSource)?.let { s ->
                runCatching { s.headers.forEach { (n, v) -> addHeader(n, v) } }
                // Covers behind Cloudflare need the same clearance cookie as the source's own requests.
                if (url != null) runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }
                    .getOrNull()?.let { addHeader("Cookie", it) }
            }
        }.build()
    }
    AsyncImage(
        request, title,
        modifier.clip(RoundedCornerShape(FlixDims.posterRadius))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(FlixDims.cardBorder, CardBorderColor, RoundedCornerShape(FlixDims.posterRadius)),
        contentScale = ContentScale.Crop
    )
}

/** Poster tile; [compact] prints the title over the art, otherwise below it. */
@Composable
fun MangaTile(
    title: String, cover: String?, sourceId: Long, badge: String?, compact: Boolean,
    onClick: () -> Unit, onLongClick: (() -> Unit)? = null, dim: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.bounceClick(onClick, onLongClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            MangaCover(cover, sourceId, title, Modifier.fillMaxSize())
            if (dim) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(FlixDims.posterRadius)).background(Color.Black.copy(alpha = 0.55f)))
            if (compact) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = FlixDims.posterRadius, bottomEnd = FlixDims.posterRadius))
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                    .padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 8.dp)
            ) {
                androidx.compose.material3.Text(
                    title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
                )
            }
            if (badge != null) androidx.compose.material3.Text(
                badge, Modifier.padding(6.dp).clip(RoundedCornerShape(50)).background(cs.primary).padding(horizontal = 8.dp, vertical = 2.dp),
                color = cs.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
            )
        }
        if (!compact) androidx.compose.material3.Text(
            title, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
        )
    }
}

fun mangaGrid(): GridCells = if (FlixLayout.isTv) GridCells.Adaptive(150.dp) else GridCells.Fixed(MangaPrefs.columns.coerceIn(2, 6))

@Composable
fun ChipScroller(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = FlixDims.screenPad, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), content = content
    )
}

/** Header for manga screens opened above the tabs: back, title, actions. */
@Composable
fun MangaHeader(title: String, subtitle: String?, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = 1f)
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            if (subtitle != null) Text(subtitle, maxLines = 1, color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.labelMedium)
        }
        actions()
    }
}
