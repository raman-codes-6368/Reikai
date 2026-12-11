package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Title
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Airing schedule: every anime episode going on air over the next week, a day at a time (data from AniList). */
@Composable
fun ScheduleScreen(data: AppData, onBack: () -> Unit, onOpen: (Title) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val days = remember { (0..6).map { today.plusDays(it.toLong()) } }
    var selected by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<AniList.Airing>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        failed = false
        items = null
        val from = today.atStartOfDay(zone).toEpochSecond() - 1
        val to = today.plusDays(7).atStartOfDay(zone).toEpochSecond()
        runCatching { AniList.schedule(from, to) }
            .onSuccess { items = it }
            .onFailure { failed = true; items = emptyList() }
    }

    val shown by remember {
        derivedStateOf {
            val day = days[selected]
            items.orEmpty().filter { Instant.ofEpochSecond(it.airingAt).atZone(zone).toLocalDate() == day }
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(selected) { listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack)
            Column(Modifier.padding(start = 12.dp)) {
                Text("Airing schedule", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text("Times shown in your timezone", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(days.size) { i ->
                val d = days[i]
                val label = when (i) { 0 -> "Today"; 1 -> "Tomorrow"; else -> d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
                val on = selected == i
                Column(
                    Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) cs.primary else cs.surfaceContainer)
                        .bounceClick { selected = i }.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(label, color = if (on) cs.onPrimary else cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Text("${d.dayOfMonth}", color = if (on) cs.onPrimary else cs.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            when {
                items == null -> FlixSpinner(Modifier.align(Alignment.Center).size(32.dp))
                failed -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn’t load the schedule", color = cs.onSurfaceVariant)
                    FlixChip("Try again", true, { attempt++ }, Modifier.padding(top = 12.dp))
                }
                shown.isEmpty() -> Text("Nothing airs on this day", Modifier.align(Alignment.Center), color = cs.onSurfaceVariant)
                else -> LazyColumn(
                    state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.navigationBarsPadding()
                ) {
                    items(shown.distinctBy { "${it.title.id}-${it.episode}" }, key = { "${it.title.id}-${it.episode}" }) { a -> AiringRow(a, zone) { onOpen(a.title) } }
                }
            }
        }
    }
}

@Composable
private fun AiringRow(a: AniList.Airing, zone: ZoneId, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val at = Instant.ofEpochSecond(a.airingAt).atZone(zone)
    val nowSec = System.currentTimeMillis() / 1000
    val aired = a.airingAt <= nowSec
    val inText = if (aired) "Aired" else {
        val mins = ((a.airingAt - nowSec) / 60).toInt()
        if (mins >= 60) "in ${mins / 60}h ${mins % 60}m" else "in ${mins.coerceAtLeast(1)}m"
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainer).bounceClick(onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = a.title.poster, contentDescription = a.title.name, contentScale = ContentScale.Crop,
            modifier = Modifier.width(62.dp).height(88.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh)
        )
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(a.title.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Episode ${a.episode}" + (if (a.title.episodes > 0) " of ${a.title.episodes}" else ""),
                Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(at.format(DateTimeFormatter.ofPattern("h:mm a")), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleSmall)
            Text(inText, color = if (aired) cs.onSurfaceVariant else cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
