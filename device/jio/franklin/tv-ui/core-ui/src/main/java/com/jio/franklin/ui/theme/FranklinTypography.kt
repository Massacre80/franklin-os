package com.jio.franklin.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Typography
import com.jio.franklin.ui.R

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
)

/**
 * Typography tokens matching Paper `TV UI`.
 *
 * Rules:
 * - Inter (`InterFontFamily`) for all headings, labels, categories, and body copy.
 * - JetBrains Mono (`JetBrainsMonoFontFamily`) strictly for numbers, specs, IPs,
 *   MAC addresses, frequencies, storage values, and step telemetry.
 */
@Immutable
data class FranklinTypographyTokens(
    val displayTitle: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.025).em,
        textMotion = TextMotion.Animated,
    ),
    val screenTitle: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.025).em,
        textMotion = TextMotion.Animated,
    ),
    /** Title of a standalone message block (empty states, inline notices). */
    val headline: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.02).em,
        textMotion = TextMotion.Animated,
    ),
    val sectionTitle: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.01.em,
        textMotion = TextMotion.Animated,
    ),
    val rowTitle: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.015).em,
        textMotion = TextMotion.Animated,
    ),
    val rowTitleFocused: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.015).em,
        textMotion = TextMotion.Animated,
    ),
    val sidebarLabel: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.015).em,
        textMotion = TextMotion.Animated,
    ),
    val body: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.01).em,
        textMotion = TextMotion.Animated,
    ),
    val caption: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = (-0.01).em,
        textMotion = TextMotion.Animated,
    ),
    val button: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.01).em,
        textMotion = TextMotion.Animated,
    ),
    /** Compact (36dp) connected-button label: hero actions, launcher tabs. One style for all. */
    val buttonCompact: TextStyle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = (-0.01).em,
        textMotion = TextMotion.Animated,
    ),
    val monoMetric: TextStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.02).em,
        textMotion = TextMotion.Animated,
    ),
    val monoValue: TextStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.02.em,
        textMotion = TextMotion.Animated,
    ),
    val monoTag: TextStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.05.em,
        textMotion = TextMotion.Animated,
    ),
)

val DefaultFranklinTypography = FranklinTypographyTokens()

/**
 * The type rule for a value whose content varies (a tag, a subtitle, a trailing label):
 * numbers, codes and all-caps tags ("2024", "S01 E02", "PG-13", "12 APPS") are JetBrains Mono;
 * anything with lowercase letters is words ("Movie", "Nuvio Sync") and is Inter.
 */
fun isMonoContent(text: String): Boolean =
    text.any { it.isLetterOrDigit() } && text.none { it.isLowerCase() }

/** [mono] when [text] is mono content per [isMonoContent], otherwise [body]. */
fun FranklinTypographyTokens.forContent(text: String, mono: TextStyle, body: TextStyle): TextStyle =
    if (isMonoContent(text)) mono else body

fun FranklinTypographyTokens.toTvTypography(): Typography = Typography(
    displayLarge = displayTitle,
    displayMedium = screenTitle,
    headlineLarge = screenTitle,
    headlineMedium = screenTitle,
    titleLarge = rowTitleFocused,
    titleMedium = rowTitle,
    titleSmall = sidebarLabel,
    bodyLarge = rowTitle,
    bodyMedium = body,
    bodySmall = caption,
    labelLarge = button,
    labelMedium = sectionTitle,
    labelSmall = monoTag,
)
