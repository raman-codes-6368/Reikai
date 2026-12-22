package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Central spacing / size tokens. Composables read these instead of hard-coding dimensions. */
object FlixDims {
    val posterRadius = 12.dp
    val buttonRadius = 20.dp
    val chipRadius = 12.dp
    // TV: wider side margins (overscan-safe, and rows line up with the hero text like Google TV).
    val screenPad get() = if (FlixLayout.isTv) 32.dp else 20.dp
    val cardGap = 12.dp
    val sectionGap = 32.dp
    val small = 8.dp

    val posterWidth = 138.dp
    val posterWidthCompact = 120.dp
    val rankPosterWidth = 124.dp
    val landscapeWidth = 280.dp

    val chipHeight = 38.dp
    val cardBorder = 0.75.dp
    val accentBarWidth = 3.dp
    val accentBarHeight = 18.dp

    val navHeight = 64.dp
    /** Floating glass bar: its height, and the gap between it and the screen's bottom edge (above the system bar). */
    val navFloatHeight = 66.dp
    val navFloatGap = 12.dp

    // TV screens are short (~540 dp tall): keep the hero under the fold so the first row peeks in.
    val heroMin get() = if (FlixLayout.isTv) 300.dp else 480.dp
    val heroMax get() = if (FlixLayout.isTv) 420.dp else 680.dp
    const val HERO_SCREEN_FRACTION = 0.70f
    val heroButtonHeight = 52.dp
    val heroCircleButton = 48.dp
}

/** One card look for the whole app: 24dp corners, solid surface, no outline (the Saved/Watching/Addons card). */
val FlixCardShape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)

@androidx.compose.runtime.Composable
fun Modifier.flixCard(): Modifier {
    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    return this
        .clip(FlixCardShape)
        .background(cs.surfaceContainer)
}

/** Muted tier of the text ladder: a soft grey so metadata (year, type, hints) sits clearly under titles. */
val ColorScheme.mutedText: Color get() = onSurfaceVariant

/** Hairline rim for posters and cards: barely-there white on dark. */
val CardBorderColor = Color.White.copy(alpha = 0.12f)

/** Secondary text colour used everywhere (cards, sheets, player). One value so the whole app dims together. */
val SubtextGray = Color(0xFF9A9AA3)

/** Radius of every bottom sheet and dialog. */
val SheetRadius = 28.dp
