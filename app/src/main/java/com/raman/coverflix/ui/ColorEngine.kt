package com.raman.coverflix.ui

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Brand colours taken from the Reikai icon: brush-stroke red, ink black and paper white. */
val ReikaiRed = Color(0xFFF4161A)
val ReikaiWhite = Color(0xFFF7F6F4)
val MoviesRed = ReikaiRed
val AnimeYellow = ReikaiRed
val LiveCyan = ReikaiRed
val ProfileWhite = ReikaiWhite
/** Every tab, Profile and Settings included, uses the icon's red. */
val TabAccents = List(5) { ReikaiRed }

val DefaultSeedColor = MoviesRed

object BrandDark {
    val background = Color(0xFF101116)
    val surface = Color(0xFF191B23)
    val elevated = Color(0xFF222531)
    val outline = Color(0xFF343744)
    val accent = Color(0xFFA9BEFF)
    val secondary = Color(0xFF899BCB)
    val textPrimary = Color(0xFFF2F3F8)
    val textSecondary = Color(0xFFA0A3B0)
}

enum class ThemeMode { LIGHT, DARK, AMOLED }

/** Accent for the "custom colour" hue slider. */
fun accentFromHue(hue: Float): Color = hsl(hue, 0.72f, 0.58f)

fun Color.hueDegrees(): Float = toHsl().h

class ThemePreset(val id: String, val label: String, val seed: Color)

/** Eight primary accents only: the brand red, then the classic primaries plus white. */
val ThemePresets: List<ThemePreset> = listOf(
    ThemePreset("reikai", "Red", DefaultSeedColor),
    ThemePreset("mono", "White", Color(0xFFF2F2F3)),
    ThemePreset("blue", "Blue", Color(0xFF3B82F6)),
    ThemePreset("green", "Green", Color(0xFF22C55E)),
    ThemePreset("yellow", "Yellow", Color(0xFFFACC15)),
    ThemePreset("orange", "Orange", Color(0xFFFB923C)),
    ThemePreset("violet", "Violet", Color(0xFFA78BFA)),
    ThemePreset("pink", "Pink", Color(0xFFF472B6)),
)

val DynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private class Hsl(val h: Float, val s: Float, val l: Float)

private fun Color.toHsl(): Hsl {
    val r = red
    val g = green
    val b = blue
    val mx = max(r, max(g, b))
    val mn = min(r, min(g, b))
    val l = (mx + mn) / 2f
    val d = mx - mn
    if (d < 1e-5f) return Hsl(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-5f)
    var h = when {
        mx == r -> ((g - b) / d) % 6f
        mx == g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    if (h < 0f) h += 360f
    return Hsl(h, s.coerceIn(0f, 1f), l)
}

private fun hsl(h: Float, s: Float, l: Float): Color {
    val hh = ((h % 360f) + 360f) % 360f
    val ll = l.coerceIn(0f, 1f)
    val c = (1f - abs(2f * ll - 1f)) * s.coerceIn(0f, 1f)
    val x = c * (1f - abs((hh / 60f) % 2f - 1f))
    val m = ll - c / 2f
    val r: Float
    val g: Float
    val b: Float
    when {
        hh < 60f -> { r = c; g = x; b = 0f }
        hh < 120f -> { r = x; g = c; b = 0f }
        hh < 180f -> { r = 0f; g = c; b = x }
        hh < 240f -> { r = 0f; g = x; b = c }
        hh < 300f -> { r = x; g = 0f; b = c }
        else -> { r = c; g = 0f; b = x }
    }
    return Color(
        (r + m).coerceIn(0f, 1f),
        (g + m).coerceIn(0f, 1f),
        (b + m).coerceIn(0f, 1f)
    )
}

private class SurfaceLadder(
    val bg: Color, val lowest: Color, val low: Color, val container: Color,
    val high: Color, val highest: Color,
    val outline: Color, val outlineVariant: Color,
    val onSurface: Color, val onSurfaceVariant: Color,
    val surfaceVariant: Color
)

/**
 * Three clearly separated, neutral layers so depth reads without blur, shadows or outlines:
 * page (black) -> cards, sheets and dialogs (very dark) -> buttons, chips and fields (clearly lighter).
 */
private fun surfaceLadder(mode: ThemeMode): SurfaceLadder =
    if (mode == ThemeMode.AMOLED) NeutralAmoled else NeutralDark

/**
 * Applies one tonal surface ladder to a scheme. Material 3 components read every surface role, so the ladder
 * also fills surfaceDim / surfaceBright; otherwise those keep the stock baseline-purple values and any
 * component that uses them looks off-palette. Works identically for light, dark and AMOLED.
 */
private fun ColorScheme.withLadder(l: SurfaceLadder): ColorScheme {
    val isDark = l.bg.luminance() < 0.5f
    val dim = if (isDark) l.lowest else lerp(l.highest, l.outlineVariant, 0.55f)
    val bright = if (isDark) lerp(l.highest, l.onSurface, 0.06f) else l.lowest
    return copy(
        surfaceDim = dim, surfaceBright = bright
    ).withLadderRoles(l)
}

private fun ColorScheme.withLadderRoles(l: SurfaceLadder): ColorScheme = copy(
    background = l.bg, onBackground = l.onSurface,
    surface = l.bg, onSurface = l.onSurface,
    surfaceVariant = l.surfaceVariant, onSurfaceVariant = l.onSurfaceVariant,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = l.lowest, surfaceContainerLow = l.low, surfaceContainer = l.container,
    surfaceContainerHigh = l.high, surfaceContainerHighest = l.highest,
    inverseSurface = l.onSurface, inverseOnSurface = l.bg,
    outline = l.outline, outlineVariant = l.outlineVariant,
    scrim = Color.Black
)

private val NeutralDark = SurfaceLadder(
    bg = Color.Black, lowest = Color.Black, low = Color(0xFF101010), container = Color(0xFF161616),
    high = Color(0xFF2C2C2C), highest = Color(0xFF383838),
    outline = Color(0xFF6F6D6A), outlineVariant = Color(0xFF343434),
    onSurface = Color.White, onSurfaceVariant = SubtextGray, surfaceVariant = Color(0xFF2C2C2C)
)
private val NeutralAmoled = SurfaceLadder(
    bg = Color.Black, lowest = Color.Black, low = Color(0xFF101010), container = Color(0xFF161616),
    high = Color(0xFF2C2C2C), highest = Color(0xFF383838),
    outline = Color(0xFF6F6D6A), outlineVariant = Color(0xFF343434),
    onSurface = Color.White, onSurfaceVariant = SubtextGray, surfaceVariant = Color(0xFF2C2C2C)
)

/** Dark-only OTT scheme: neutral graphite surfaces (pure black for AMOLED) with one vivid [accent]. */
fun ottColorScheme(accent: Color, mode: ThemeMode): ColorScheme {
    val hs = accent.toHsl()
    val h = hs.h
    val k = if (hs.s < 0.12f) 0f else 1f // greys / white stay perfectly neutral (no tinted containers)
    val onAccent = when {
        k == 0f -> Color(0xFF121214)
        accent.luminance() > 0.40f -> Color(0xFF1B1400)
        else -> Color.White
    }
    return darkColorScheme(
        primary = accent, onPrimary = onAccent,
        primaryContainer = hsl(h, 0.55f * k, if (k == 0f) 0.24f else 0.22f), onPrimaryContainer = hsl(h, 0.95f * k, if (k == 0f) 0.94f else 0.88f),
        inversePrimary = hsl(h, 0.60f * k, 0.40f),
        secondary = hsl(h, 0.30f * k, 0.76f), onSecondary = hsl(h, 0.30f * k, 0.14f),
        secondaryContainer = hsl(h, 0.22f * k, 0.25f), onSecondaryContainer = hsl(h, 0.40f * k, 0.90f),
        tertiary = ReikaiWhite, onTertiary = Color(0xFF121214),
        tertiaryContainer = Color(0xFF2A2A2E), onTertiaryContainer = Color(0xFFF7F6F4),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
    ).withLadder(if (mode == ThemeMode.AMOLED) NeutralAmoled else NeutralDark)
}

private fun brandColorScheme(mode: ThemeMode): ColorScheme = ottColorScheme(MoviesRed, mode)

fun seedColorScheme(seed: Color, mode: ThemeMode): ColorScheme {
    if (seed.copy(alpha = 1f) == DefaultSeedColor) return brandColorScheme(mode)
    val hsl = seed.toHsl()
    // Mono: a true white accent (white pills, black text) instead of a tinted one.
    if (hsl.s < 0.08f) return ottColorScheme(seed, mode)
    val hue = hsl.h
    // Restrained saturation keeps every theme "rich but not neon": deep primaries in light, softened in dark,
    // with muted tonal containers (mint for green, and the matching soft tint for every other hue).
    val s = hsl.s.coerceIn(0.52f, 0.92f)
    val dark = mode != ThemeMode.LIGHT
    val tertiaryHue = hue + 80f

    fun p(l: Float, sMul: Float = 1f) = hsl(hue, s * sMul, l)
    fun sec(l: Float) = hsl(hue, s * 0.46f, l)
    fun ter(l: Float) = hsl(tertiaryHue, s * 0.85f, l)

    val ladder = surfaceLadder(mode)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val withRoles = if (dark) {
        base.copy(
            primary = p(0.80f, 0.95f), onPrimary = p(0.12f, 0.95f),
            primaryContainer = p(0.32f, 0.78f), onPrimaryContainer = p(0.93f, 0.90f),
            inversePrimary = p(0.34f),
            secondary = sec(0.78f), onSecondary = sec(0.20f),
            secondaryContainer = sec(0.34f), onSecondaryContainer = sec(0.92f),
            tertiary = ter(0.80f), onTertiary = ter(0.20f),
            tertiaryContainer = ter(0.28f), onTertiaryContainer = ter(0.90f),
            error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        base.copy(
            primary = p(0.30f, 0.95f), onPrimary = Color.White,
            primaryContainer = p(0.84f, 0.85f), onPrimaryContainer = p(0.10f),
            inversePrimary = p(0.78f, 0.85f),
            secondary = sec(0.38f), onSecondary = Color.White,
            secondaryContainer = sec(0.84f), onSecondaryContainer = sec(0.12f),
            tertiary = ter(0.36f), onTertiary = Color.White,
            tertiaryContainer = ter(0.90f), onTertiaryContainer = ter(0.14f),
            error = Color(0xFFBA1A1A), onError = Color.White,
            errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002)
        )
    }
    return withRoles.withLadder(ladder)
}

fun wallpaperColorScheme(context: Context, mode: ThemeMode): ColorScheme? {
    if (!DynamicColorAvailable) return null
    val scheme = if (mode == ThemeMode.LIGHT) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
    return scheme
        .withLadder(surfaceLadder(mode))
}
