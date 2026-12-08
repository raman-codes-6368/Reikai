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

    FlixDialog(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(48.dp).height(68.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHighest)) {
                    AsyncImage(t.poster ?: t.backdrop, t.name, Modifier.fillMaxWidth().height(68.dp), contentScale = ContentScale.Crop)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("Your anime list", color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black)
                    Text(t.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }

            if (!data.trackerConnected) {
                Text(
                    "Connect AniList or MyAnimeList to save this show to your list and keep your progress in sync.",
                    Modifier.padding(top = 18.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                )
                BouncyButton("Connect an account", Ti.User, { onClose(); onConnect() }, Modifier.fillMaxWidth().padding(top = 18.dp), vPad = 16.dp)
                return@Column
            }

            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Syncs to", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                if (data.aniAccount != null) InfoPill("AniList", cs.primaryContainer, cs.onPrimaryContainer)
                if (data.malAccount != null) InfoPill("MyAnimeList", cs.primaryContainer, cs.onPrimaryContainer)
            }

            Text("Status", Modifier.padding(top = 18.dp, bottom = 8.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ListStatus.entries.forEach { s ->
                    FlixChip(s.label, status == s, {
                        status = s
                        if (s == ListStatus.COMPLETED && total > 0) progress = total
                    })
                }
            }

            Text("Episodes watched", Modifier.padding(top = 18.dp, bottom = 8.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlixIconButton(Ti.Minus, "Fewer episodes", { step(-1) }, size = 48.dp)
                Text(
                    if (total > 0) "$progress / $total" else "$progress",
                    Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black
                )
                FlixIconButton(Ti.Plus, "More episodes", { step(1) }, size = 48.dp)
            }

            Text("Score", Modifier.padding(top = 18.dp, bottom = 8.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 4.dp)) {
                items((0..10).toList()) { n -> FlixChip(if (n == 0) "–" else "$n", score == n, { score = n }) }
            }

            // Favourites are an AniList feature (MyAnimeList's API has none); the anime has to be on the list first.
            if (existing != null && data.aniAccount != null) {
                Text("Favourite", Modifier.padding(top = 18.dp, bottom = 8.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlixChip(if (existing.favourite) "★ On your AniList favourites" else "☆ Add to AniList favourites", existing.favourite, {
                    if (!busy) scope.launch {
                        busy = true
                        val r = data.setFavourite(t, !existing.favourite)
                        Toast.makeText(ctx, r.message, Toast.LENGTH_SHORT).show()
                        busy = false
                    }
                })
            }

            Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (existing != null) FlixIconButton(Ti.Trash, "Remove from list", {
                    if (!busy) scope.launch {
                        busy = true
                        val r = data.removeTrack(t)
                        Toast.makeText(ctx, r.message, Toast.LENGTH_LONG).show()
                        busy = false
                        if (r.ok) onClose()
                    }
                })
                BouncyButton(if (busy) "Saving…" else "Save", Ti.Check, {
                    if (!busy) scope.launch {
                        busy = true
                        val r = data.saveTrack(t, status, progress, score.toDouble())
                        Toast.makeText(ctx, r.message, Toast.LENGTH_LONG).show()
                        busy = false
                        if (r.ok) onClose()
                    }
                }, Modifier.weight(1f), vPad = 18.dp)
            }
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
    FlixDialog(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(48.dp).height(68.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHighest)) {
                    AsyncImage(t.poster ?: t.backdrop, t.name, Modifier.fillMaxWidth().height(68.dp), contentScale = ContentScale.Crop)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("My list", color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black)
                    Text(t.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ListStatus.entries.forEach { s ->
                    val on = current == s
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(if (on) cs.primaryContainer else cs.surfaceContainerHighest)
                            .bounceClick { data.setListStatus(t, s); onClose() }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(listStatusIcon(s), null, Modifier.size(22.dp), tint = if (on) cs.onPrimaryContainer else cs.onSurface)
                        Text(
                            s.label, Modifier.weight(1f).padding(start = 14.dp), color = if (on) cs.onPrimaryContainer else cs.onSurface,
                            style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium
                        )
                        if (on) Icon(Ti.Check, null, Modifier.size(20.dp), tint = cs.onPrimaryContainer)
                    }
                }
            }
            if (current != null) BouncyButton(
                "Remove from my list", Ti.Trash, { data.setListStatus(t, null); onClose() },
                Modifier.fillMaxWidth().padding(top = 16.dp), filled = false, vPad = 16.dp
            )
        }
    }
}
