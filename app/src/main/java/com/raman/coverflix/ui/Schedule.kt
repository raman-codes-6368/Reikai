package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.time.LocalTime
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
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(days.size) { i ->
                val d = days[i]
                val on = selected == i
                val bg by animateColorAsState(if (on) cs.primary else cs.surfaceContainer, tween(180), label = "day")
                Column(
                    Modifier.width(104.dp).clip(RoundedCornerShape(24.dp)).background(bg)
                        .bounceClick { selected = i }.padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(d.format(DateTimeFormatter.ofPattern("MMM d")), color = if (on) Color.White.copy(alpha = 0.8f) else cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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
                else -> {
                    val groups = shown.distinctBy { "${it.title.id}-${it.episode}" }
                        .groupBy { Instant.ofEpochSecond(it.airingAt).atZone(zone).hour }
                    FlixLazyColumn(
                        state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 32.dp),
                        modifier = Modifier.fillMaxSize().navigationBarsPadding()
                    ) {
                        groups.forEach { (hour, list) ->
                            item(key = "h$hour") {
                                Row(Modifier.timelineRail(cs.primary).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Ti.ChevronRight, null, Modifier.padding(start = 24.dp).size(20.dp), tint = Color.White)
                                    Text(
                                        LocalTime.of(hour, 0).format(DateTimeFormatter.ofPattern("h:mm a")),
                                        Modifier.padding(start = 10.dp), color = Color.White,
                                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            items(list, key = { "${it.title.id}-${it.episode}" }) { a ->
                                Box(Modifier.timelineRail(null).padding(start = 28.dp, bottom = 10.dp)) { AiringRow(a, zone) { onOpen(a.title) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Vertical line down the left edge, with a dot on the hour headers. */
private fun Modifier.timelineRail(dot: Color?): Modifier = fillMaxWidth().drawBehind {
    val x = 8.dp.toPx()
    drawLine(Color(0xFF343436), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
    if (dot != null) drawCircle(dot, 7.dp.toPx(), Offset(x, size.height / 2))
}

@Composable
private fun AiringRow(a: AniList.Airing, zone: ZoneId, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val at = Instant.ofEpochSecond(a.airingAt).atZone(zone)
    val nowSec = System.currentTimeMillis() / 1000
    val aired = a.airingAt <= nowSec
    val format = a.title.extra.substringBefore(" • ").takeIf { it.isNotBlank() && !it.endsWith("eps") && !it.startsWith("Ep ") }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).bounceClick(onClick).padding(10.dp).height(IntrinsicSize.Min)
    ) {
        AsyncImage(
            model = a.title.poster, contentDescription = a.title.name, contentScale = ContentScale.Crop,
            modifier = Modifier.width(84.dp).height(116.dp).clip(RoundedCornerShape(18.dp)).background(cs.surfaceContainerHigh)
        )
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 4.dp)) {
            Row {
                Text(a.title.name, Modifier.weight(1f).padding(end = 8.dp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(at.format(DateTimeFormatter.ofPattern("h:mm")), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text("Episode ${a.episode}", color = cs.mutedText, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (format != null) Badge(format, true)
                if (a.title.year.isNotBlank()) Badge(a.title.year, false)
                Spacer(Modifier.weight(1f))
                Text(if (aired) "AIRED" else countdown(a.airingAt - nowSec), color = if (aired) cs.mutedText else Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun countdown(seconds: Long): String {
    val m = (seconds / 60).toInt().coerceAtLeast(1)
    return if (m >= 1440) "IN ${m / 1440}D" else if (m >= 60) "IN ${m / 60}H ${m % 60}M" else "IN ${m}M"
}

@Composable
private fun Badge(text: String, solid: Boolean) {
    Text(
        text, Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50))
            .background(if (solid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = Color.White, maxLines = 1,
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
    )
}
