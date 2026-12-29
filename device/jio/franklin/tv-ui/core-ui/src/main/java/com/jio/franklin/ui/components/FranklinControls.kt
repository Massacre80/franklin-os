package com.jio.franklin.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * M3E Selectable Filter / Suggestion Chip.
 */
@Composable
fun FranklinChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    val colors = FranklinTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(34.dp)
            .tvPointerClick(shape = CircleShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) colors.surfaceContainerHigh else colors.surfaceContainerLow,
            contentColor = if (selected) colors.onSurface else colors.onSurfaceVariant,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, if (selected) colors.outlineStrong else colors.outline)),
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = FranklinTheme.typography.body,
                maxLines = 1,
            )
        }
    }
}

/**
 * M3E D-pad Controllable Pill-Fill Slider matching Paper `System · 01` & `04 · TV Settings`.
 * Seamlessly integrates into grouped `FranklinSection` stacks (no mismatched outer border).
 * Left/Right D-pad or pointer tap adjusts value cleanly.
 *
 * With [adjustOnSelect] the slider behaves like the TV-platform sliders that share a row with
 * other controls: Left/Right move focus past it, OK starts adjusting (Left/Right then change the
 * value), and OK, Back, Up or Down finish adjusting; arrows around the value mark adjust mode.
 * Without it Left/Right always adjust.
 */
@Composable
fun FranklinSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueLabel: String = "${(value * 100).toInt()}%",
    leadingIcon: ImageVector? = null,
    position: FranklinShapes.GroupPosition = FranklinShapes.GroupPosition.Single,
    pillStyle: Boolean = false,
    step: Float = 0.05f,
    /** Overrides the track shape, e.g. a cell of a connected group; null keeps the default. */
    shape: Shape? = null,
    /** Overrides the fill shape (inset 4dp in [pillStyle], 6dp otherwise); null keeps the default. */
    fillShape: Shape? = null,
    adjustOnSelect: Boolean = false,
) {
    val colors = FranklinTheme.colors
    val clamped = value.coerceIn(0f, 1f)
    val rowShape = shape ?: remember(pillStyle, position) {
        if (pillStyle) CircleShape else FranklinShapes.groupedRow(position)
    }
    val resolvedFillShape = fillShape ?: if (pillStyle) CircleShape else SliderDefaultFillShape
    var focused by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    val active = focused

    Surface(
        onClick = { if (adjustOnSelect) adjusting = !adjusting },
        modifier = modifier
            .fillMaxWidth()
            .height(if (pillStyle) 48.dp else 56.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) adjusting = false
            }
            .onPreviewKeyEvent { ev ->
                if (adjustOnSelect && !adjusting) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (ev.type == KeyEventType.KeyDown) {
                            val delta = if (ev.key == Key.DirectionLeft) -step else step
                            onValueChange((clamped + delta).coerceIn(0f, 1f))
                        }
                        true
                    }
                    Key.Back, Key.Escape -> {
                        if (adjustOnSelect) {
                            if (ev.type == KeyEventType.KeyUp) adjusting = false
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (adjustOnSelect) adjusting = false
                        false
                    }
                    else -> false
                }
            },
        shape = ClickableSurfaceDefaults.shape(rowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.surfaceContainerHigh,
            focusedContentColor = colors.onSurface,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        val currentOnValueChange by rememberUpdatedState(onValueChange)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (size.width > 0) {
                            currentOnValueChange((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped.coerceAtLeast(0.06f))
                    .fillMaxHeight()
                    .padding(if (pillStyle) 4.dp else 6.dp)
                    .clip(resolvedFillShape)
                    .background(if (active) colors.primary else colors.surfaceContainerHighest),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (active && clamped >= 0.10f) colors.onPrimary else colors.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = label,
                        style = FranklinTheme.typography.rowTitle,
                        color = if (active && clamped >= 0.22f) colors.onPrimary else colors.onSurface,
                    )
                }
                Text(
                    text = if (adjustOnSelect && adjusting) "‹ $valueLabel ›" else valueLabel,
                    style = FranklinTheme.typography.monoValue,
                    color = if (active && clamped >= 0.95f) colors.onPrimary else colors.onSurface,
                )
            }
        }
    }
}

private val SliderDefaultFillShape = RoundedCornerShape(12.dp)

/**
 * Monochrome Graphite status badge / pill (e.g. `JIO JHSD200 · AOSP 17 TV`, `Connected`, `Pairing`).
 */
@Composable
fun FranklinStatusPill(
    text: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    leadingIcon: ImageVector? = null,
    iconTint: Color? = null,
    containerColor: Color = FranklinTheme.colors.surfaceContainerLow,
    contentColor: Color = FranklinTheme.colors.onSurfaceVariant,
    monospace: Boolean = true,
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, FranklinTheme.colors.outline, CircleShape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = iconTint ?: contentColor,
            )
        } else if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = text,
            style = if (monospace) FranklinTheme.typography.monoTag else FranklinTheme.typography.caption,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * Segmented Storage Bar matching Paper `Settings · 05 Apps` / `Storage`.
 */
@Composable
fun FranklinStorageBar(
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
    /** Free-space track; pick one that contrasts with the bar's container. */
    trackColor: Color = FranklinTheme.colors.surfaceContainerHigh,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        segments.forEachIndexed { idx, (fraction, segColor) ->
            val clamped = fraction.coerceIn(0.02f, 1f)
            val shape = when {
                segments.size == 1 -> CircleShape
                idx == 0 -> StorageStartShape
                idx == segments.lastIndex -> StorageEndShape
                else -> StorageMiddleShape
            }
            Box(
                modifier = Modifier
                    .weight(clamped)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(segColor),
            )
        }
        val used = segments.sumOf { it.first.toDouble() }.toFloat()
        if (used < 0.98f) {
            Box(
                modifier = Modifier
                    .weight((1f - used).coerceAtLeast(0.02f))
                    .fillMaxHeight()
                    .clip(StorageEndShape)
                    .background(trackColor),
            )
        }
    }
}

private val StorageStartShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 2.dp, bottomEnd = 2.dp)
private val StorageMiddleShape = RoundedCornerShape(2.dp)
private val StorageEndShape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp)
