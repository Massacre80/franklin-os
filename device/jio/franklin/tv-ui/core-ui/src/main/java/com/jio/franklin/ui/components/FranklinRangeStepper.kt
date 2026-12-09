package com.jio.franklin.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * One control for paging through a range (a week, a month): "‹ Dec 6 – 12 ›".
 *
 * D-pad: LEFT / RIGHT on the focused stepper call [onPrevious] / [onNext] (the focus stays on it,
 * like [FranklinSlider]); OK calls [onClick] when given (e.g. back to today). Up and Down move
 * focus as usual, so keep the stepper alone on its row horizontally, or put anything else beside
 * it where Up / Down reach it. The chevrons dim when [canGoPrevious] / [canGoNext] is false.
 *
 * Same height and colours as the compact buttons and filter pills ([FranklinButtonSize.Compact]).
 * [labelMinWidth] keeps the pill from changing width as the label changes.
 */
@Composable
fun FranklinRangeStepper(
    label: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    canGoPrevious: Boolean = true,
    canGoNext: Boolean = true,
    labelMinWidth: Dp = 84.dp,
    /** Read out with the label, e.g. "Week. Left or Right to change". */
    contentDescription: String? = null,
) {
    val colors = FranklinTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val height = FranklinButtonSize.Compact.height
    Surface(
        onClick = { onClick?.invoke() },
        interactionSource = interactionSource,
        modifier = modifier
            .height(height)
            .onDpadHorizontal(
                left = { if (canGoPrevious) onPrevious(); true },
                right = { if (canGoNext) onNext(); true },
            )
            .semantics {
                stateDescription = label
                if (contentDescription != null) this.contentDescription = contentDescription
            }
            .tvPointerClick(shape = CircleShape) { onClick?.invoke() },
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        val chevron = if (focused) colors.onPrimary else colors.onSurfaceVariant
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = null,
                tint = chevron,
                modifier = Modifier.size(16.dp).alpha(if (canGoPrevious) 1f else 0.35f),
            )
            Text(
                text = label,
                style = FranklinTheme.typography.buttonCompact,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = labelMinWidth),
            )
            Icon(
                imageVector = FranklinIcons.ChevronRight,
                contentDescription = null,
                tint = chevron,
                modifier = Modifier.size(16.dp).alpha(if (canGoNext) 1f else 0.35f),
            )
        }
    }
}
