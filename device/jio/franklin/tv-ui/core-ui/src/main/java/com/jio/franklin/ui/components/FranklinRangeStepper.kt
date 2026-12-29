package com.jio.franklin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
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
 * One control for paging through a range (a week, a month): "‹ Dec 6 – 12 ›", in one pill.
 *
 * D-pad: the two chevrons are the focus stops; OK on one calls [onPrevious] / [onNext], holding
 * OK calls [onClick] when given (e.g. back to today). Left / Right move focus as everywhere
 * else, so the stepper never traps the row (the controls after it stay reachable). The chevrons
 * dim when [canGoPrevious] / [canGoNext] is false.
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
    /** Read out with the label, e.g. "Week". */
    contentDescription: String? = null,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = modifier
            .height(FranklinButtonSize.Compact.height)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = StepperInset)
            .focusGroup()
            .semantics {
                stateDescription = label
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StepperArrow(Icons.Rounded.ChevronLeft, "Previous", canGoPrevious, onPrevious, onClick)
        Text(
            text = label,
            style = FranklinTheme.typography.buttonCompact,
            color = colors.onSurface,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = labelMinWidth),
        )
        StepperArrow(FranklinIcons.ChevronRight, "Next", canGoNext, onNext, onClick)
    }
}

/** Inside the pill, around the chevrons: their circles are concentric with its ends. */
private val StepperInset = 3.dp

@Composable
private fun StepperArrow(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onStep: () -> Unit,
    onHold: (() -> Unit)?,
) {
    val colors = FranklinTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val size = FranklinButtonSize.Compact.height - StepperInset * 2
    Surface(
        onClick = { if (enabled) onStep() },
        onLongClick = onHold,
        interactionSource = interactionSource,
        modifier = Modifier
            .size(size)
            .semantics { this.contentDescription = description }
            .tvPointerClick(shape = CircleShape, onLongClick = onHold) { if (enabled) onStep() },
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurfaceVariant,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp).alpha(if (enabled) 1f else 0.35f),
            )
        }
    }
}
