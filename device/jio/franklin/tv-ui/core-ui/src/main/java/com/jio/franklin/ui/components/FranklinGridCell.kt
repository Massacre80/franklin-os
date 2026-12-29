package com.jio.franklin.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/** Colours for text inside a [FranklinGridCell], so every grid uses the same contrast steps. */
object FranklinGridCellDefaults {
    /** Padding inside a cell, the same on every side so nested shapes stay concentric. */
    val ContentPadding: Dp = 8.dp

    /** Space between a cell's date (or title) and the lines under it. */
    val HeadingGap: Dp = 7.dp

    /** Main text (the date, a highlighted entry). */
    @Composable
    fun contentColor(focused: Boolean, enabled: Boolean = true): Color {
        val c = FranklinTheme.colors
        return when {
            !enabled -> c.onSurfaceMuted
            focused -> c.onPrimary
            else -> c.onSurface
        }
    }

    /** Secondary text (entry lines, "+2 more", past days). */
    @Composable
    fun secondaryContentColor(focused: Boolean, enabled: Boolean = true): Color {
        val c = FranklinTheme.colors
        return when {
            !enabled -> c.onSurfaceMuted
            focused -> c.onPrimary.copy(alpha = FocusedSecondaryAlpha)
            else -> c.onSurfaceVariant
        }
    }
}

/**
 * One cell of a connected 2D group (a calendar month or week): the connected-button group
 * extended to a grid. Cells are plain rectangles with 6dp corners; only the block's outer corners
 * are fully rounded ([FranklinShapes.groupedGridCell]). Lay cells out with 3dp gaps.
 *
 * States match [FranklinConnectedButton]: resting `surfaceContainerHigh`; focused `primary` fill
 * with `onPrimary` content; [selected] `surfaceContainerHighest` with a 1dp `outlineStrong`
 * border; disabled (![enabled], e.g. days of another month) `surfaceContainerLow`, not focusable.
 * No scale on focus, so a dense grid never overlaps. Content sits [FranklinGridCellDefaults.ContentPadding]
 * in on every side; a shape inside it takes [FranklinShapes.concentric] corners
 * (e.g. [FranklinShapes.groupedGridCellStartInset] for a thumbnail).
 *
 * [content] gets whether the cell is focused, to pick colours from [FranklinGridCellDefaults].
 */
@Composable
fun FranklinGridCell(
    row: Int,
    col: Int,
    rows: Int,
    cols: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.(focused: Boolean) -> Unit,
) {
    val colors = FranklinTheme.colors
    val shape = remember(row, col, rows, cols) { FranklinShapes.groupedGridCell(row, col, rows, cols) }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        interactionSource = interactionSource,
        // A disabled cell (another month's day) is skipped by the D-pad, not just greyed out.
        modifier = modifier
            .focusProperties { canFocus = enabled }
            .tvPointerClick(enabled = enabled, shape = shape, onLongClick = onLongClick, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceContainerLow,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (selected && enabled) Border(BorderStroke(SelectedBorderWidth, colors.outlineStrong)) else Border.None,
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(FranklinGridCellDefaults.ContentPadding),
        ) {
            content(focused && enabled)
        }
    }
}

/** Secondary text on a focused (primary) fill. */
private const val FocusedSecondaryAlpha = 0.68f

/** The selected cell's outline (same as a selected connected button). */
private val SelectedBorderWidth = 1.dp

/**
 * A cell of the same connected grid as [FranklinGridCell] that is not a button itself: it holds
 * focusable things (media tiles in a week's day). Same shape and padding; filled states only, no
 * outline: resting `surfaceContainer` (the connected button group's grey), [selected]
 * `surfaceContainerHigh`. The focus (a primary fill) is on what it holds.
 */
@Composable
fun FranklinGridCellContainer(
    row: Int,
    col: Int,
    rows: Int,
    cols: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val shape = remember(row, col, rows, cols) { FranklinShapes.groupedGridCell(row, col, rows, cols) }
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.surfaceContainerHigh else colors.surfaceContainer)
            .padding(FranklinGridCellDefaults.ContentPadding),
        content = content,
    )
}
