package com.jio.franklin.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Resting label colour of a connected button. Every button in one group should use the same
 * emphasis so the group reads as one control; focus always turns a button white (Paper kit:
 * "Filled Focused").
 * - [High]: `onSurface` label (Paper kit "Tonal Resting"; hero actions).
 * - [Default]: `onSurfaceVariant` label (settings and setup groups).
 */
enum class FranklinButtonEmphasis { High, Default }

/** Connected button metrics. Regular = settings/dialog groups, Compact = hero actions. */
enum class FranklinButtonSize(
    val height: Dp,
    val horizontalPadding: Dp,
    val iconSize: Dp,
    val iconGap: Dp,
) {
    Regular(height = 44.dp, horizontalPadding = 16.dp, iconSize = 15.dp, iconGap = 7.dp),
    Compact(height = 34.dp, horizontalPadding = 14.dp, iconSize = 13.dp, iconGap = 6.dp),
}

/**
 * M3E Pill Action Button (standalone CTA / Skip / Continue).
 */
@Composable
fun FranklinPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    height: Dp = 44.dp,
    enabled: Boolean = true,
) {
    val colors = FranklinTheme.colors
    val pillShape = remember(height) { RoundedCornerShape(height / 2f) }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(height)
            .focusProperties { canFocus = enabled }
            .tvPointerClick(enabled = enabled, shape = pillShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = pillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (emphasized) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceContainerLow,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        border = ClickableSurfaceDefaults.border(
            border = if (!emphasized) Border(BorderStroke(1.dp, colors.outline)) else Border.None,
            focusedBorder = Border.None,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                style = FranklinTheme.typography.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * M3E Continuous Connected Button Group (exact half-height outer pill + 6.dp inner + 3.dp gap).
 *
 * The group draws its buttons' backgrounds itself, with a sliding highlight for the selected
 * button and another for the focused one ([FranklinSlideIndicatorState]): moving focus or
 * changing the selection glides the fill from button to button instead of cross-fading.
 */
@Composable
fun FranklinButtonGroup(
    modifier: Modifier = Modifier,
    fallbackFocus: FocusRequester = FocusRequester.Default,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val indicator = rememberFranklinSlideIndicator(
        selectedColor = colors.surfaceContainerHighest,
        selectedBorder = colors.outlineStrong,
    )
    CompositionLocalProvider(LocalFranklinSlideIndicator provides indicator) {
        Row(
            modifier = modifier
                // Restorer BEFORE the group: its enter/exit properties apply to the first focus
                // target after it in the chain, which must be this group (not each button).
                .focusRestorer(fallbackFocus)
                .focusGroup()
                .franklinSlideIndicatorHost(indicator),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun FranklinConnectedButton(
    text: String,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    destructive: Boolean = false,
    leadingIcon: ImageVector? = null,
    /** Short mono value after the label, e.g. a category count (Paper: Apps Hub tabs). */
    trailingText: String? = null,
    trailingVisible: Boolean = true,
    emphasis: FranklinButtonEmphasis = FranklinButtonEmphasis.Default,
    size: FranklinButtonSize = FranklinButtonSize.Regular,
    height: Dp = size.height,
    enabled: Boolean = true,
    /** Shows a spinner in the icon slot (e.g. "Scanning…"); the label keeps its place. */
    loading: Boolean = false,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val buttonShape = remember(position, height) { FranklinShapes.connectedButton(position, height) }
    val baseContainer = when {
        destructive -> colors.errorSurface
        selected -> colors.surfaceContainerHighest
        else -> colors.surfaceContainerHigh
    }
    val baseContent = when {
        destructive -> colors.error
        selected -> colors.onSurface
        emphasis == FranklinButtonEmphasis.High -> colors.onSurface
        else -> colors.onSurfaceVariant
    }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val textStyle = when (size) {
        FranklinButtonSize.Regular -> typography.button
        FranklinButtonSize.Compact -> typography.buttonCompact
    }
    val focusedContainer = if (destructive) colors.error else colors.primary
    val focusedContent = colors.onPrimary

    // Inside a FranklinButtonGroup the group draws this button's background (resting tile and
    // the sliding selected/focused highlights); on its own the button draws it itself.
    val group = LocalFranklinSlideIndicator.current
    val slideModifier = if (group != null) {
        val outer = height / 2f
        val inner = 6.dp
        val (topStart, topEnd) = when (position) {
            FranklinShapes.GroupPosition.Single -> outer to outer
            FranklinShapes.GroupPosition.First -> outer to inner
            FranklinShapes.GroupPosition.Middle -> inner to inner
            FranklinShapes.GroupPosition.Last -> inner to outer
        }
        Modifier.franklinSlideItem(
            state = group,
            selected = selected && !destructive,
            focused = focused && enabled,
            restingColor = when {
                !enabled -> colors.surfaceContainerLow
                destructive -> colors.errorSurface
                else -> colors.surfaceContainerHigh
            },
            focusColor = focusedContainer,
            topStart = topStart,
            topEnd = topEnd,
            bottomEnd = topEnd,
            bottomStart = topStart,
        )
    } else {
        Modifier
    }
    val restingContainer = if (group != null) Color.Transparent else baseContainer
    val activeContainer = if (group != null) Color.Transparent else focusedContainer
    val currentContent = when {
        !enabled -> colors.onSurfaceMuted
        focused -> focusedContent
        else -> baseContent
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .then(slideModifier)
            .height(height)
            .focusProperties { canFocus = enabled }
            .tvPointerClick(enabled = enabled, shape = buttonShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = restingContainer,
            contentColor = baseContent,
            focusedContainerColor = activeContainer,
            focusedContentColor = focusedContent,
            pressedContainerColor = activeContainer,
            pressedContentColor = focusedContent,
            disabledContainerColor = if (group != null) Color.Transparent else colors.surfaceContainerLow,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (group == null && selected && !destructive) {
                Border(BorderStroke(1.dp, colors.outlineStrong))
            } else {
                Border.None
            },
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        // The tv Surface wraps content in a Box that does not pass its min width on, so this
        // Row wraps its label; align() centres it when the button is stretched (weight(1f))
        // and changes nothing when the button wraps its label.
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxHeight()
                .padding(horizontal = size.horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(size.iconGap, Alignment.CenterHorizontally),
        ) {
            if (loading) {
                FranklinSpinner(size = size.iconSize, color = currentContent)
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(size.iconSize),
                )
            }
            Text(
                text = text,
                style = textStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingText != null) {
                Text(
                    text = trailingText,
                    style = typography.caption,
                    // Hidden, not removed: the slot keeps its width, so a marker that moves
                    // between the buttons of a group (a sort arrow) never resizes them.
                    color = when {
                        !trailingVisible -> Color.Transparent
                        focused -> colors.onPrimary.copy(alpha = 0.58f)
                        else -> colors.onSurfaceMuted
                    },
                    maxLines = 1,
                )
            }
        }
    }
}
