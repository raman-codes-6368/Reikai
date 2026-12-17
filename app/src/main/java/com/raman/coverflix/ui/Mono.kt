package com.raman.coverflix.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/** Hairline used by the black & white surfaces (player, stream picker). */
val MonoBorder = Color.White.copy(alpha = 0.10f)

/**
 * Player / stream picker theme: pure black surfaces with the app's own accent colour (so a chosen accent shows up here too).
 * Typography and shapes are inherited, so fonts and text scale still follow the user's settings.
 */
@Composable
fun MonoTheme(content: @Composable () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val scheme = remember(accent) {
        ottColorScheme(accent, ThemeMode.AMOLED).copy(
            surfaceContainerLow = Color(0xFF101010),
            surfaceContainer = Color(0xFF161616),
            surfaceContainerHigh = Color(0xFF2C2C2C),
            surfaceContainerHighest = Color(0xFF383838),
            outlineVariant = Color(0xFF343434),
            primaryContainer = Color(0xFF242424),
            onPrimaryContainer = Color.White,
            onSurfaceVariant = SubtextGray,
        )
    }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground) { content() }
    }
}
