package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Minimal edge shadow: a gentle, eased fade of the page colour at the screen edge so content melts away under the
 * status bar instead of being cut off. [alpha] lets a screen reveal it only once something scrolls underneath.
 */
@Composable
fun ProgressiveBlurEdge(
    top: Boolean, height: Dp, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }, radius: Dp = 24.dp
) {
    val bg = MaterialTheme.colorScheme.background
    val stops = if (top) arrayOf(
        0f to bg.copy(alpha = 0.92f), 0.4f to bg.copy(alpha = 0.60f), 0.75f to bg.copy(alpha = 0.20f), 1f to Color.Transparent
    ) else arrayOf(
        0f to Color.Transparent, 0.3f to bg.copy(alpha = 0.18f), 0.65f to bg.copy(alpha = 0.55f), 1f to bg.copy(alpha = 0.88f)
    )
    Box(
        modifier.fillMaxWidth().height(height * 0.7f).graphicsLayer { this.alpha = alpha() }
            .background(Brush.verticalGradient(colorStops = stops))
    )
}
