package com.jio.franklin.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

val LocalFranklinColors = staticCompositionLocalOf { DefaultFranklinColors }
val LocalFranklinTypography = staticCompositionLocalOf { DefaultFranklinTypography }

object FranklinTheme {
    val colors: FranklinExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFranklinColors.current

    val typography: FranklinTypographyTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalFranklinTypography.current
}

@Composable
fun FranklinTvTheme(
    colors: FranklinExtendedColors = DefaultFranklinColors,
    typography: FranklinTypographyTokens = DefaultFranklinTypography,
    content: @Composable () -> Unit,
) {
    val tvColorScheme = remember(colors) {
        darkColorScheme(
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            primaryContainer = colors.primaryContainer,
            onPrimaryContainer = colors.onPrimaryContainer,
            secondary = colors.secondary,
            onSecondary = colors.onSecondary,
            secondaryContainer = colors.secondaryContainer,
            onSecondaryContainer = colors.onSecondaryContainer,
            tertiary = colors.success,
            onTertiary = colors.onPrimary,
            tertiaryContainer = colors.successSurface,
            onTertiaryContainer = colors.success,
            background = colors.surface,
            onBackground = colors.onSurface,
            surface = colors.surface,
            onSurface = colors.onSurface,
            surfaceVariant = colors.surfaceContainerLow,
            onSurfaceVariant = colors.onSurfaceVariant,
            border = colors.outline,
            borderVariant = colors.outlineStrong,
            error = colors.error,
            onError = colors.onPrimary,
            errorContainer = colors.errorSurface,
            onErrorContainer = colors.error,
            scrim = colors.scrim,
        )
    }
    val tvTypography = remember(typography) { typography.toTvTypography() }

    CompositionLocalProvider(
        LocalFranklinColors provides colors,
        LocalFranklinTypography provides typography,
        // One way of scrolling to off-screen items everywhere (FranklinScroll).
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides
            com.jio.franklin.ui.motion.rememberFranklinBringIntoViewSpec(),
    ) {
        MaterialTheme(
            colorScheme = tvColorScheme,
            typography = tvTypography,
            content = content,
        )
    }
}
