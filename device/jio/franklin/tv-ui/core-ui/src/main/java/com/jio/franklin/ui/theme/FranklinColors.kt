package com.jio.franklin.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Exact Material 3 Expressive Monochrome Graphite token palette
 * synced 1:1 with Paper `TV UI` (`01 · TV Design System`).
 */
@Immutable
data class FranklinExtendedColors(
    val surfaceDim: Color = Color(0xFF121316),
    val surface: Color = Color(0xFF191A1E),
    val surfaceContainerLowest: Color = Color(0xFF121316),
    val surfaceContainerLow: Color = Color(0xFF202127),
    val surfaceContainer: Color = Color(0xFF272930),
    val surfaceContainerHigh: Color = Color(0xFF31343D),
    val surfaceContainerHighest: Color = Color(0xFF3B3F4A),
    val surfaceBright: Color = Color(0xFF343741),

    val primary: Color = Color(0xFFF5F6FA),
    val onPrimary: Color = Color(0xFF191A1E),
    val primaryContainer: Color = Color(0xFF2B2D35),
    val onPrimaryContainer: Color = Color(0xFFF5F6FA),

    val onSurface: Color = Color(0xFFF5F6FA),
    val onSurfaceVariant: Color = Color(0xFF9A9DA8),
    val onSurfaceMuted: Color = Color(0xFF656875),

    val focusSurface: Color = Color(0xFFF5F6FA),
    val onFocusSurface: Color = Color(0xFF191A1E),

    val outline: Color = Color(0xFF2D2F38),
    val outlineStrong: Color = Color(0xFF454854),

    val secondary: Color = Color(0xFF8BB4FF),
    val onSecondary: Color = Color(0xFF0B2552),
    val secondaryContainer: Color = Color(0xFF1B3668),
    val onSecondaryContainer: Color = Color(0xFFD8E6FF),

    val info: Color = Color(0xFF7AA8FF),
    val infoSurface: Color = Color(0xFF1C2536),

    val success: Color = Color(0xFF4ADE80),
    val successSurface: Color = Color(0xFF172A21),

    val warning: Color = Color(0xFFFBBF24),
    val warningSurface: Color = Color(0xFF2D2516),

    val error: Color = Color(0xFFF87171),
    val errorSurface: Color = Color(0xFF2E1B1E),

    val scrim: Color = Color(0xB8000000),
)

val DefaultFranklinColors = FranklinExtendedColors()
