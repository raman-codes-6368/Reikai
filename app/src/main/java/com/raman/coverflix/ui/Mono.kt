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
 * monochrome theme: pure black surfaces, white accent, black text on white.
 * Typography and shapes are inherited, so fonts and text scale still follow the user's settings.
 */
@Composable
fun MonoTheme(content: @Composable () -> Unit) {
    val scheme = remember {
        ottColorScheme(Color.White, ThemeMode.AMOLED).copy(
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF111111),
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF1E1E1E),
            outlineVariant = Color(0xFF2A2A2A),
            primaryContainer = Color(0xFF242424),
            onPrimaryContainer = Color.White,
            onSurfaceVariant = Color(0xFFA0A0A0),
        )
    }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground) { content() }
    }
}
