package com.jio.franklin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinNoStagger
import com.jio.franklin.ui.motion.LocalFranklinStagger
import com.jio.franklin.ui.motion.franklinEnter
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * M3E Grouped Section Container (label + rows connected with [FranklinShapes.GroupGap]).
 */
@Composable
fun FranklinSection(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    /** Replaces [trailing] with content of its own (e.g. a status pill); keep it 20dp tall or less. */
    trailingContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val enterModifier = if (LocalFranklinStagger.current != null) Modifier.franklinEnter() else Modifier
    // The section arrives as one block of a page's staggered entrance; its rows don't stagger.
    Column(
        modifier = modifier.then(enterModifier).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (title.isNotEmpty() || !trailing.isNullOrEmpty() || trailingContent != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = FranklinTheme.typography.sectionTitle,
                    color = colors.focusSurface,
                )
                if (trailingContent != null) {
                    trailingContent()
                } else if (trailing != null) {
                    Text(
                        text = trailing,
                        style = FranklinTheme.typography.monoTag,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        }
        FranklinNoStagger {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
                content = content,
            )
        }
    }
}

/**
 * M3E Grouped Setting Row (supports subtitle, leading icon, mono value, chevron, or custom trailing).
 */
@Composable
fun FranklinSettingRow(
    title: String,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueMonospace: Boolean = false,
    leadingIcon: ImageVector? = null,
    leadingContent: (@Composable (focused: Boolean) -> Unit)? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    trailingContent: (@Composable (focused: Boolean) -> Unit)? = null,
    /** Error-coloured title at rest (e.g. Forget); focused it takes the normal fill. */
    destructive: Boolean = false,
) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    val rowHeight = if (subtitle != null) 58.dp else 50.dp
    val rowShape = remember(position) { FranklinShapes.groupedRow(position, focused = false) }
    val enterModifier = if (LocalFranklinStagger.current != null) Modifier.franklinEnter() else Modifier

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            // Rows directly in a page stagger in; inside a FranklinSection or LazyColumn no node is allocated.
            .then(enterModifier)
            .fillMaxWidth()
            .heightIn(min = rowHeight)
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(enabled = enabled, shape = rowShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(
            shape = rowShape,
            focusedShape = rowShape,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceContainerLow.copy(alpha = 0.55f),
            disabledContentColor = colors.onSurfaceMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = rowHeight)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (leadingContent != null) {
                    leadingContent(focused)
                } else if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = if (focused) FranklinTheme.typography.rowTitleFocused else FranklinTheme.typography.rowTitle,
                        color = if (destructive && !focused && enabled) colors.error else Color.Unspecified,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = FranklinTheme.typography.body,
                            color = if (focused) {
                                colors.onPrimary.copy(alpha = 0.74f)
                            } else {
                                colors.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (value != null) {
                    Text(
                        text = value,
                        style = if (valueMonospace) {
                            FranklinTheme.typography.monoValue
                        } else {
                            FranklinTheme.typography.body
                        },
                        color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 260.dp),
                    )
                }
                if (trailingContent != null) {
                    trailingContent(focused)
                } else if (showChevron) {
                    Icon(
                        imageVector = FranklinIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                    )
                }
            }
        }
    }
}

/**
 * M3E Expressive Pill Switch (matches Paper `m3eSwitch` with checkmark when ON and inverted state on focus).
 */
@Composable
fun FranklinM3eSwitch(
    checked: Boolean,
    inverted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val trackColor = when {
        inverted && checked -> colors.onPrimary
        inverted && !checked -> colors.onPrimary.copy(alpha = 0.22f)
        checked -> colors.primary
        else -> colors.surfaceContainerHigh
    }
    val thumbColor = when {
        inverted && checked -> colors.primary
        inverted && !checked -> colors.onPrimary
        checked -> colors.onPrimary
        else -> colors.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(horizontal = 3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(if (checked) 18.dp else 16.dp)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = FranklinIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(11.dp),
                    tint = if (inverted) colors.onPrimary else colors.primary,
                )
            }
        }
    }
}

@Composable
fun FranklinToggleRow(
    title: String,
    checked: Boolean,
    position: FranklinShapes.GroupPosition,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    leadingContent: (@Composable (focused: Boolean) -> Unit)? = null,
    enabled: Boolean = true,
) {
    FranklinSettingRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = leadingIcon,
        leadingContent = leadingContent,
        position = position,
        enabled = enabled,
        onClick = { onToggle(!checked) },
        modifier = modifier,
        showChevron = false,
        trailingContent = { focused ->
            FranklinM3eSwitch(checked = checked, inverted = focused)
        },
    )
}
