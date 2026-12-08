package com.raman.coverflix.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.raman.coverflix.R

val CoverflixSans = FontFamily(
    Font(R.font.jetbrains_sans_bold,     weight = FontWeight.Bold),
    Font(R.font.jetbrains_sans_semibold, weight = FontWeight.SemiBold),
    Font(R.font.jetbrains_sans_regular,  weight = FontWeight.Normal),
)

val GoogleSansFlexRounded = FontFamily(
    Font(R.font.google_sans_flex_rounded_regular,   weight = FontWeight.Light),
    Font(R.font.google_sans_flex_rounded_medium,    weight = FontWeight.Normal),
    Font(R.font.google_sans_flex_rounded_semibold,  weight = FontWeight.Medium),
    Font(R.font.google_sans_flex_rounded_bold,      weight = FontWeight.SemiBold),
    Font(R.font.google_sans_flex_rounded_extrabold, weight = FontWeight.Bold),
    Font(R.font.google_sans_flex_rounded_extrabold, weight = FontWeight.ExtraBold),
)

val PlusJakartaFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular,   weight = FontWeight.Light),
    Font(R.font.plus_jakarta_sans_medium,    weight = FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_semibold,  weight = FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_bold,      weight = FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_extrabold, weight = FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, weight = FontWeight.ExtraBold),
)

enum class AppFont(val label: String, val tagline: String, val family: FontFamily) {
    COVERFLIX_SANS("JetBrains Sans", "Default", CoverflixSans),
    GOOGLE_SANS_FLEX("Google Sans Flex", "Rounded, friendly", GoogleSansFlexRounded),
    PLUS_JAKARTA("Plus Jakarta Sans", "Warm and geometric", PlusJakartaFontFamily),
    SYSTEM("System", "Your phone's font", FontFamily.Default);

    companion object {
        fun fromName(name: String?): AppFont = entries.firstOrNull { it.name == name } ?: COVERFLIX_SANS
    }
}

private val CenteredLines = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

private fun role(
    weight: FontWeight,
    size: Int,
    lineHeight: Int,
    tracking: Float,
    tabular: Boolean = false,
    family: FontFamily = CoverflixSans,
    lineBreak: LineBreak = LineBreak.Simple
) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
    lineHeightStyle = CenteredLines,
    lineBreak = lineBreak,
    fontFeatureSettings = if (tabular) "tnum" else null
)

/**
 * Type scale tuned for a media app: a clear jump between levels (display > headline > title > body > label),
 * slightly larger reading sizes than before, generous line height on body text, tighter tracking on big
 * sizes and open tracking on small ones, and sensible line breaking (balanced headings, calm paragraphs).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun flixTypography(font: AppFont? = null): Typography {
    val family = font?.family ?: CoverflixSans
    val heading = LineBreak.Heading
    val paragraph = LineBreak.Paragraph
    val base = Typography(
        displayLarge  = role(FontWeight.Bold,     38, 42, -1.2f, family = family, lineBreak = heading),
        displayMedium = role(FontWeight.Bold,     32, 36, -1.0f, family = family, lineBreak = heading),
        displaySmall  = role(FontWeight.Bold,     28, 32, -0.8f, family = family, lineBreak = heading),

        headlineLarge  = role(FontWeight.SemiBold, 26, 30, -0.8f, family = family, lineBreak = heading),
        headlineMedium = role(FontWeight.SemiBold, 22, 26, -0.4f, family = family, lineBreak = heading),
        headlineSmall  = role(FontWeight.SemiBold, 18, 22, 0.0f,  family = family, lineBreak = heading),

        titleLarge  = role(FontWeight.SemiBold, 18, 24, 0.0f, family = family, lineBreak = heading),
        titleMedium = role(FontWeight.SemiBold, 16, 20, 0.0f, family = family, lineBreak = heading),
        titleSmall  = role(FontWeight.SemiBold, 14, 18, 0.0f, family = family, lineBreak = heading),

        bodyLarge  = role(FontWeight.Normal, 15, 22, 0.0f, family = family, lineBreak = paragraph),
        bodyMedium = role(FontWeight.Normal, 14, 20, 0.0f, family = family, lineBreak = paragraph),
        bodySmall  = role(FontWeight.Normal, 13, 18, 0.0f, family = family, lineBreak = paragraph),

        labelLarge  = role(FontWeight.SemiBold, 14, 18, 0.0f, family = family),
        labelMedium = role(FontWeight.SemiBold, 12, 14, 0.8f, family = family),
        labelSmall  = role(FontWeight.SemiBold, 11, 14, 0.0f, family = family),
    )
    // Material 3 Expressive "emphasized" styles: same size and metrics, one step heavier. Components such as
    // ButtonGroup, toggle buttons and the loading indicator read these, so they must come from the same family.
    fun TextStyle.bolder(w: FontWeight = FontWeight.Bold) = copy(fontWeight = w)
    return base.copy(
        displayLargeEmphasized = base.displayLarge.bolder(),
        displayMediumEmphasized = base.displayMedium.bolder(),
        displaySmallEmphasized = base.displaySmall.bolder(),
        headlineLargeEmphasized = base.headlineLarge.bolder(FontWeight.ExtraBold),
        headlineMediumEmphasized = base.headlineMedium.bolder(FontWeight.ExtraBold),
        headlineSmallEmphasized = base.headlineSmall.bolder(),
        titleLargeEmphasized = base.titleLarge.bolder(),
        titleMediumEmphasized = base.titleMedium.bolder(),
        titleSmallEmphasized = base.titleSmall.bolder(FontWeight.SemiBold),
        bodyLargeEmphasized = base.bodyLarge.bolder(FontWeight.SemiBold),
        bodyMediumEmphasized = base.bodyMedium.bolder(FontWeight.SemiBold),
        bodySmallEmphasized = base.bodySmall.bolder(FontWeight.SemiBold),
        labelLargeEmphasized = base.labelLarge.bolder(),
        labelMediumEmphasized = base.labelMedium.bolder(FontWeight.SemiBold),
        labelSmallEmphasized = base.labelSmall.bolder(FontWeight.SemiBold),
    )
}
