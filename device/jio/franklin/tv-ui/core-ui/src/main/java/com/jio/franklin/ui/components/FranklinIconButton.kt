package com.jio.franklin.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Round icon-only button, as tall as the [FranklinConnectedButton]s and filter pills beside it
 * ([size] Compact = 34dp, or custom [diameter] such as 40dp beside a pill search bar). Resting
 * `surfaceContainerHigh` with an `onSurfaceVariant` icon; focused `primary` with `onPrimary`, like
 * every other button. [contentDescription] is required: there is no visible label.
 */
@Composable
fun FranklinIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: FranklinButtonSize = FranklinButtonSize.Compact,
    diameter: Dp = size.height,
    active: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = FranklinTheme.colors
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(diameter)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            }
            .tvPointerClick(enabled = enabled, shape = CircleShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) colors.secondaryContainer else colors.surfaceContainerHigh,
            contentColor = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceContainerLow,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(size.iconSize + 2.dp))
        }
    }
}
