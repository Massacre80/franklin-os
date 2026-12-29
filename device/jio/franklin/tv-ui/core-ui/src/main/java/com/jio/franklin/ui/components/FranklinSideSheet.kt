package com.jio.franklin.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinSettingsIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.launch

/** Metrics of [FranklinSideSheet] (Paper `Quick Settings v3` / `System · 01 Side Sheet`). */
object FranklinSideSheetDefaults {
    val Width: Dp = 400.dp
    val OuterPadding: Dp = 16.dp
    /** Concentric with internal 20dp `FranklinSection`/card blocks + 16dp uniform padding (20 + 16 = 36dp). */
    val Shape = RoundedCornerShape(36.dp)
}

/**
 * Right-docked full-height TV side sheet (Paper `System · 01 Side Sheet`).
 *
 * - Slides in on the Draw layer (`graphicsLayer` only) with `FranklinMotion.surfaceEnter()`.
 * - [dimBackground] defaults to `false` so live content (TV guide, video playback) stays visible
 *   while toggling display options; pass `true` when dimming behind the sheet is desired.
 * - Uses [suppressSelectKeyUp], `focusRestorer().focusGroup()`, and consumes pointer taps inside
 *   the sheet while letting clicks on the backdrop dismiss.
 * - When [canNavigateBack] is true, shows a back arrow beside [title] and routes Back to [onBack]
 *   instead of dismissing the sheet.
 */
@Composable
fun FranklinSideSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    width: Dp = FranklinSideSheetDefaults.Width,
    dimBackground: Boolean = false,
    canNavigateBack: Boolean = false,
    onBack: (() -> Unit)? = null,
    suppressFirstKeyUp: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val density = LocalDensity.current
    val slideStartPx = with(density) { 40.dp.toPx() }
    val sheetAlpha = remember { Animatable(0f) }
    val sheetOffsetX = remember { Animatable(slideStartPx) }

    LaunchedEffect(Unit) {
        launch { sheetAlpha.animateTo(1f, FranklinMotion.quick()) }
        launch { sheetOffsetX.animateTo(0f, FranklinMotion.surfaceEnter()) }
    }

    Dialog(
        onDismissRequest = {
            if (canNavigateBack && onBack != null) onBack() else onDismiss()
        },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        if (!dimBackground) FranklinClearDialogWindowDim()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (dimBackground) Modifier.background(colors.scrim) else Modifier)
                .tvPointerClick(
                    hoverHighlight = false,
                    onClick = { onDismiss() },
                )
                .padding(FranklinSideSheetDefaults.OuterPadding),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                modifier = modifier
                    .width(width)
                    .fillMaxHeight()
                    .graphicsLayer {
                        alpha = sheetAlpha.value
                        translationX = sheetOffsetX.value
                    }
                    .clip(FranklinSideSheetDefaults.Shape)
                    .background(colors.surface)
                    .border(1.dp, colors.outline, FranklinSideSheetDefaults.Shape)
                    .pointerInput(Unit) { detectTapGestures { /* keep clicks inside sheet */ } }
                    .suppressSelectKeyUp(enabled = suppressFirstKeyUp)
                    .focusRestorer()
                    .focusGroup()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (canNavigateBack) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = FranklinSettingsIcons.Back,
                            contentDescription = null,
                            tint = colors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = title,
                            style = FranklinTheme.typography.headline,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = title,
                            style = FranklinTheme.typography.headline,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = FranklinTheme.typography.body,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                content()
            }
        }
    }
}

/**
 * Depth-aware sliding sub-page host inside a [FranklinSideSheet], using [FranklinMotion.pageStep].
 */
@Composable
fun <T> FranklinSideSheetPages(
    page: T,
    depth: (T) -> Int,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val distancePx = with(LocalDensity.current) { 72.dp.roundToPx() }
    AnimatedContent(
        targetState = page,
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            // `using null`: no SizeTransform, so a page of another height is not re-measured on
            // every frame of the step (the sheet is full height; only translation and alpha move).
            FranklinMotion.pageStep(
                forward = depth(targetState) >= depth(initialState),
                distancePx = distancePx,
            ) using null
        },
        label = "franklinSideSheetPage",
    ) { shown ->
        content(shown)
    }
}
