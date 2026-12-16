package com.jio.franklin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.jio.franklin.ui.motion.FranklinMotion
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

enum class FranklinTone { Neutral, Info, Success, Warning, Error }

/**
 * Exact Paper `System · 03 Dialogs & Popups` top-center floating Monochrome Graphite Toast Pill.
 * Retains last text during exit animation so the pill never collapses/jumps while fading out.
 */
@Composable
fun FranklinToastPill(
    message: String?,
    tone: FranklinTone = FranklinTone.Neutral,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    var cachedMessage by remember { mutableStateOf("") }
    var cachedTone by remember { mutableStateOf(tone) }
    if (!message.isNullOrBlank()) {
        cachedMessage = message
        cachedTone = tone
    }

    val icon = when (cachedTone) {
        FranklinTone.Success -> FranklinIcons.CheckCircle
        FranklinTone.Error -> FranklinIcons.Close
        else -> FranklinIcons.Info
    }
    val iconTint = when (cachedTone) {
        FranklinTone.Success -> colors.success
        FranklinTone.Warning -> colors.warning
        FranklinTone.Error -> colors.error
        FranklinTone.Info -> colors.info
        FranklinTone.Neutral -> colors.onSurfaceVariant
    }

    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        // Toasts: instant fade, the pill moves on the standard curve; the exit is the faster one.
        enter = fadeIn(FranklinMotion.instant()) + slideInVertically(FranklinMotion.quick()) { -it },
        exit = fadeOut(FranklinMotion.instant()) + slideOutVertically(FranklinMotion.instant()) { -it },
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.surfaceContainer)
                .border(1.dp, colors.outlineStrong, CircleShape)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = iconTint,
            )
            Text(
                text = cachedMessage,
                style = FranklinTheme.typography.body,
                color = colors.onSurface,
                maxLines = 2,
            )
        }
    }
}

/**
 * M3E Tonal Card matching Paper `01 · TV Design System`.
 */
@Composable
fun FranklinCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.tvPointerClick(shape = FranklinShapes.Card, onClick = onClick),
            shape = ClickableSurfaceDefaults.shape(FranklinShapes.Card),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surfaceContainerLow,
                contentColor = colors.onSurface,
                focusedContainerColor = colors.surfaceContainerHigh,
                focusedContentColor = colors.onSurface,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, colors.outline)),
                focusedBorder = Border(BorderStroke(2.dp, colors.primary)),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    } else {
        Column(
            modifier = modifier
                .clip(FranklinShapes.Card)
                .background(colors.surfaceContainerLow)
                .border(1.dp, colors.outline, FranklinShapes.Card)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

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
    val rowShape = shape ?: if (pillStyle) CircleShape else FranklinShapes.groupedRow(position)
    val fillShape = fillShape ?: if (pillStyle) CircleShape else RoundedCornerShape(12.dp)
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var adjusting by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // Focused looks the same in both modes (filled, like every other focused control); adjusting
    // is shown only by the ‹ › arrows around the value.
    val active = focused

    Surface(
        onClick = { if (adjustOnSelect) adjusting = !adjusting },
        modifier = modifier
            .fillMaxWidth()
            .height(if (pillStyle) 48.dp else 56.dp)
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
                    // Leaving adjust mode: Back is consumed (it must not close the screen),
                    // Up/Down finish adjusting and still move focus.
                    Key.Back, Key.Escape -> {
                        if (adjustOnSelect) {
                            if (ev.type == KeyEventType.KeyUp) adjusting = false
                            true
                        } else false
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
        // Latest callback without restarting the tap detector on every recomposition.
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
            // Pill-fill active progress bar (Paper 27E-0 exact aesthetic)
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped.coerceAtLeast(0.06f))
                    .fillMaxHeight()
                    .padding(if (pillStyle) 4.dp else 6.dp)
                    .clip(fillShape)
                    .background(if (active) colors.primary else colors.surfaceContainerHighest),
            )
            // Foreground label + icon + Mono percentage (contrast-aware against fill width)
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
                    // While adjusting, arrows show that Left/Right now change the value.
                    text = if (adjustOnSelect && adjusting) "‹ $valueLabel ›" else valueLabel,
                    style = FranklinTheme.typography.monoValue,
                    color = if (active && clamped >= 0.95f) colors.onPrimary else colors.onSurface,
                )
            }
        }
    }
}

/**
 * M3E Linear Progress Indicator (determinate or smooth draw-phase indeterminate sweep).
 * Any `null` or `<= 0f` progress renders the indeterminate sweep instead of a frozen dot.
 */
@Composable
fun FranklinProgressBar(
    progress: Float? = null,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val determinate = progress != null && progress > 0f && !progress.isNaN()
    val shownFraction = animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = FranklinMotion.defaultEffects(),
        label = "progressBar",
    )
    val sweep = if (!determinate) {
        rememberInfiniteTransition(label = "progress").animateFloat(
            initialValue = -0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "progressSweep",
        )
    } else {
        null
    }
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                if (determinate) {
                    val fillW = size.width * shownFraction.value.coerceIn(0.03f, 1f)
                    drawRoundRect(
                        color = colors.primary,
                        topLeft = Offset.Zero,
                        size = Size(fillW, size.height),
                        cornerRadius = radius,
                    )
                } else {
                    val phase = sweep?.value ?: 0f
                    val segW = size.width * 0.35f
                    val left = (phase * size.width).coerceAtLeast(0f)
                    val right = (phase * size.width + segW).coerceAtMost(size.width)
                    if (right > left) {
                        drawRoundRect(
                            color = colors.primary,
                            topLeft = Offset(left, 0f),
                            size = Size(right - left, size.height),
                            cornerRadius = radius,
                        )
                    }
                }
            },
    )
}

/**
 * M3E Floating Toast Pill & Semantic Alert Banner.
 */
@Composable
fun FranklinToast(
    message: String,
    tone: FranklinTone = FranklinTone.Neutral,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val (bg, fg) = when (tone) {
        FranklinTone.Neutral -> colors.surfaceContainer to colors.onSurface
        FranklinTone.Info -> colors.infoSurface to colors.info
        FranklinTone.Success -> colors.successSurface to colors.success
        FranklinTone.Warning -> colors.warningSurface to colors.warning
        FranklinTone.Error -> colors.errorSurface to colors.error
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, colors.outlineStrong, CircleShape)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = fg)
        }
        Text(text = message, style = FranklinTheme.typography.body, color = fg)
    }
}

@Composable
fun FranklinAlertBanner(
    title: String,
    body: String,
    tone: FranklinTone = FranklinTone.Info,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val (bg, accent) = when (tone) {
        FranklinTone.Neutral -> colors.surfaceContainerLow to colors.onSurface
        FranklinTone.Info -> colors.infoSurface to colors.info
        FranklinTone.Success -> colors.successSurface to colors.success
        FranklinTone.Warning -> colors.warningSurface to colors.warning
        FranklinTone.Error -> colors.errorSurface to colors.error
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(32.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = FranklinTheme.typography.rowTitleFocused, color = colors.onSurface)
            Text(body, style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
        }
    }
}
