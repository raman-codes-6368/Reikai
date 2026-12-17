package com.raman.coverflix.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.MangaInfo
import com.raman.coverflix.data.MangaMeta
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.toTitle
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** The Manga tab's web shelves (AniList, MyAnimeList as backup), kept for the session like the Movies / Anime feeds. */
object MangaFeed {
    class Shelf(val name: String, val items: List<MangaInfo>) {
        val titles: List<Title> = items.map { it.toTitle() }
    }

    var shelves by mutableStateOf<List<Shelf>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var loaded = false

    /** A genre chip was tapped: the search page opens with it already typed. */
    var pendingSearch: String = ""

    /** Every loaded title by its card key, so a tapped card finds its details. */
    fun find(key: String): MangaInfo? = shelves.firstNotNullOfOrNull { s -> s.items.firstOrNull { it.toTitle().key == key } }
        ?: searched[key]

    private val searched = HashMap<String, MangaInfo>()
    fun keep(infos: List<MangaInfo>) = infos.forEach { searched[it.toTitle().key] = it }

    suspend fun load(force: Boolean = false) {
        if (loading || (loaded && !force)) return
        loading = true
        val got = coroutineScope {
            listOf(
                "Trending now" to async { MangaMeta.trending() },
                "Most popular" to async { MangaMeta.popular() },
                "Top rated" to async { MangaMeta.topRated() },
                "Manhwa" to async { MangaMeta.manhwa() }
            ).map { (n, d) -> Shelf(n, d.await().distinctBy { it.title }) }.filter { it.items.isNotEmpty() }
        }
        if (got.isNotEmpty()) { shelves = got; loaded = true }
        failed = got.isEmpty() && shelves.isEmpty()
        loading = false
    }
}

/** Facts about a title plus a way to find it in the installed sources. */
@Composable
fun MangaInfoDialog(m: MangaInfo, onDismiss: () -> Unit, onFind: () -> Unit) {
    FlixDialog(onDismiss, title = m.title, subtitle = listOf(m.format, m.status, m.year).filter { it.isNotBlank() }.joinToString(" · "), actions = {
        DialogButton("Close", onDismiss)
        DialogButton("Find in sources", onFind, primary = true)
    }) {
        MangaInfoBody(m, expandable = false)
    }
}

/** Score, creators, counts, genres and synopsis. Shared by the info dialog and the manga details page. */
@Composable
fun MangaInfoBody(m: MangaInfo, expandable: Boolean = true, showSynopsis: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val facts = listOfNotNull(
            m.score.takeIf { it > 0 }?.let { "★ %.1f".format(it) },
            m.chapters.takeIf { it > 0 }?.let { "$it chapters" },
            m.volumes.takeIf { it > 0 }?.let { "$it volumes" }
        ).joinToString("  ·  ")
        if (facts.isNotBlank()) androidx.compose.material3.Text(facts, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        if (m.authors.isNotEmpty()) androidx.compose.material3.Text(m.authors.joinToString(" · "), color = cs.mutedText, style = MaterialTheme.typography.bodySmall)
        if (m.genres.isNotEmpty()) androidx.compose.material3.Text(m.genres.take(8).joinToString(" · "), color = cs.mutedText, style = MaterialTheme.typography.bodySmall)
        if (showSynopsis && m.description.isNotBlank()) androidx.compose.material3.Text(
            m.description,
            Modifier.then(if (expandable) Modifier.bounceClick { open = !open } else Modifier),
            maxLines = if (expandable && !open) 4 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
        )
        if (m.site.isNotBlank()) androidx.compose.material3.Text("Details from ${m.site}", color = cs.mutedText, style = MaterialTheme.typography.labelSmall)
    }
}
