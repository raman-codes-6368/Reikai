@file:OptIn(ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.ListStatus
import com.raman.coverflix.data.Title
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * "Add to my list" sheet for one anime: status, episode progress and score, saved to every connected account
 * (AniList and / or MyAnimeList) and to the local library in one go.
 */
@Composable
fun TrackDialog(data: AppData, t: Title, onClose: () -> Unit, onConnect: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = data.trackFor(t)
    val total = maxOf(t.episodes, existing?.title?.episodes ?: 0)
    var status by remember { mutableStateOf(existing?.status ?: ListStatus.PLANNING) }
    var progress by remember { mutableIntStateOf(existing?.progress ?: 0) }
    var score by remember { mutableIntStateOf((existing?.score ?: 0.0).roundToInt()) }
    var busy by remember { mutableStateOf(false) }

    fun step(delta: Int) {
        val max = if (total > 0) total else 9999
        progress = (progress + delta).coerceIn(0, max)
        if (total > 0 && progress >= total) status = ListStatus.COMPLETED
        else if (progress > 0 && (status == ListStatus.PLANNING || status == ListStatus.COMPLETED)) status = ListStatus.WATCHING
    }

    fun save() {
        if (!busy) scope.launch {
            busy = true
            val r = data.saveTrack(t, status, progress, score.toDouble())
            Toast.makeText(ctx, r.message, Toast.LENGTH_LONG).show()
            busy = false
            if (r.ok) onClose()
        }
    }
    fun remove() {
        if (!busy) scope.launch {
            busy = true
            val r = data.removeTrack(t)
            Toast.makeText(ctx, r.message, Toast.LENGTH_LONG).show()
            busy = false
            if (r.ok) onClose()
        }
    }

    if (!data.trackerConnected) {
        FlixDialog(
            onClose, title = t.name,
            subtitle = "Connect AniList or MyAnimeList to save this show to your list and keep your progress in sync.",
            leading = { DialogPoster(t.poster ?: t.backdrop, t.name) },
            actions = {
                DialogButton("Not now", onClose)
                DialogButton("Connect", { onClose(); onConnect() }, primary = true)
            }
        )
        return
    }

    val syncs = listOfNotNull("AniList".takeIf { data.aniAccount != null }, "MyAnimeList".takeIf { data.malAccount != null })
    FlixDialog(
        onClose, title = t.name,
        subtitle = "Saves to ${syncs.joinToString(" and ")}",
        leading = { DialogPoster(t.poster ?: t.backdrop, t.name) },
        actions = {
            if (existing != null) {
                DialogButton("Remove", ::remove, danger = true, enabled = !busy)
                Spacer(Modifier.weight(1f))
            }
            DialogButton("Cancel", onClose)
            DialogButton(if (busy) "Saving…" else "Save", ::save, primary = true, enabled = !busy)
        }
    ) {
        DialogSection("Status", first = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ListStatus.entries.forEach { s ->
                FlixChip(s.label, status == s, {
                    status = s
                    if (s == ListStatus.COMPLETED && total > 0) progress = total
                })
            }
        }

        DialogSection("Episodes watched")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(cs.surfaceContainerHighest).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlixIconButton(Ti.Minus, "Fewer episodes", { step(-1) }, size = 44.dp)
            Text(
                if (total > 0) "$progress of $total" else "$progress",
                Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
            )
            FlixIconButton(Ti.Plus, "More episodes", { step(1) }, size = 44.dp)
        }

        DialogSection("Score")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 4.dp)) {
            items((0..10).toList()) { n -> FlixChip(if (n == 0) "None" else "$n", score == n, { score = n }) }
        }

        // Favourites are an AniList feature (MyAnimeList's API has none); the anime has to be on the list first.
        if (existing != null && data.aniAccount != null) {
            DialogSection("AniList")
            DialogOption(
                "Favourite", existing.favourite, {
                    if (!busy) scope.launch {
                        busy = true
                        val r = data.setFavourite(t, !existing.favourite)
                        Toast.makeText(ctx, r.message, Toast.LENGTH_SHORT).show()
                        busy = false
                    }
                },
                subtitle = if (existing.favourite) "On your favourites" else "Add to your favourites",
                icon = Ti.Heart
            )
        }
    }
}

/** Icon that goes with each My list status. */
fun listStatusIcon(s: ListStatus) = when (s) {
    ListStatus.PLANNING -> Ti.Bookmark
    ListStatus.WATCHING -> Ti.Play
    ListStatus.REWATCHING -> Ti.Refresh
    ListStatus.PAUSED -> Ti.Pause
    ListStatus.COMPLETED -> Ti.Check
    ListStatus.DROPPED -> Ti.X
}

/** Quick "Add to my list" sheet for any title (movie, series or anime): pick Plan to watch, Watching, On hold, Completed… */
@Composable
fun ListStatusDialog(data: AppData, t: Title, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val current = data.statusOf(t)
    FlixDialog(
        onClose, title = t.name, subtitle = if (current == null) "Add to my list" else "On my list",
        leading = { DialogPoster(t.poster ?: t.backdrop, t.name) },
        actions = {
            if (current != null) {
                DialogButton("Remove", { data.setListStatus(t, null); onClose() }, danger = true)
                Spacer(Modifier.weight(1f))
            }
            DialogButton("Close", onClose)
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            ListStatus.entries.forEach { s ->
                DialogOption(s.label, current == s, { data.setListStatus(t, s); onClose() }, icon = listStatusIcon(s))
            }
        }
    }
}
