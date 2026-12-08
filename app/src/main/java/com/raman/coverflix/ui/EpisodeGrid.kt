@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private fun episodePrefs(c: Context) = c.getSharedPreferences("episode_view", Context.MODE_PRIVATE)
fun compactEpisodes(c: Context) = episodePrefs(c).getBoolean("compact", false)
fun saveCompactEpisodes(c: Context, on: Boolean) = episodePrefs(c).edit().putBoolean("compact", on).apply()

/** Square numbered boxes, one per episode. */
@Composable
fun EpisodeGrid(numbers: List<Int>, dimmed: Set<Int> = emptySet(), onPick: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        numbers.forEach { n ->
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh).bounceClick { onPick(n) },
                Alignment.Center
            ) {
                Text("$n", color = cs.onSurface.copy(alpha = if (n in dimmed) 0.35f else 1f), fontWeight = FontWeight.Bold)
            }
        }
    }
}
