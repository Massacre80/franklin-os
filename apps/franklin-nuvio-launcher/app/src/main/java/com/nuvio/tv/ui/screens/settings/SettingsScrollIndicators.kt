@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon

private const val INDICATOR_FADE_MS = 150
private val IndicatorIconSize = NuvioTheme.spacing.xxl
private val IndicatorEdgeInset = NuvioTheme.spacing.xxs

/**
 * Bottom padding of a settings list. The page itself has no bottom margin: rows run to the
 * screen's edge under [SettingsVerticalScrollIndicators]' fade, and the last row stops this far
 * up once the list is at its end.
 */
internal val SettingsListBottomPadding = FranklinLayout.ScreenMarginBottom

private val BottomFadeHeight = 56.dp
private val TopFadeHeight = 20.dp

/**
 * Edge fades of a scrolling settings list (Paper `04 · TV Settings`: a 56dp fade to the surface
 * at the bottom), shown only while there is more to scroll that way. Draws over the list, so put
 * it last in the list's Box.
 */
@Composable
internal fun BoxScope.SettingsVerticalScrollIndicators(
    state: ScrollableState,
    modifier: Modifier = Modifier,
    suppressBackward: Boolean = false,
    suppressForward: Boolean = false,
    forceBackward: Boolean = false,
    forceForward: Boolean = false
) {
    val surface = FranklinTheme.colors.surface
    AnimatedVisibility(
        visible = (state.canScrollBackward || forceBackward) && !suppressBackward,
        modifier = modifier.align(Alignment.TopCenter),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(TopFadeHeight)
                .background(Brush.verticalGradient(listOf(surface, surface.copy(alpha = 0f))))
        )
    }
    AnimatedVisibility(
        visible = (state.canScrollForward || forceForward) && !suppressForward,
        modifier = modifier.align(Alignment.BottomCenter),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(BottomFadeHeight)
                .background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface)))
        )
    }
}

@Composable
internal fun BoxScope.SettingsHorizontalScrollIndicators(
    state: ScrollableState,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = state.canScrollBackward,
        modifier = modifier
            .align(Alignment.CenterStart)
            .padding(start = IndicatorEdgeInset),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = null,
            tint = NuvioTheme.colors.TextSecondary.copy(alpha = 0.55f),
            modifier = Modifier.size(IndicatorIconSize)
        )
    }
    AnimatedVisibility(
        visible = state.canScrollForward,
        modifier = modifier
            .align(Alignment.CenterEnd)
            .padding(end = IndicatorEdgeInset),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NuvioTheme.colors.TextSecondary.copy(alpha = 0.55f),
            modifier = Modifier.size(IndicatorIconSize)
        )
    }
}
