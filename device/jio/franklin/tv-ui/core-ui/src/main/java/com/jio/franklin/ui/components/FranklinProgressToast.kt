package com.jio.franklin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.delay

/** How long a finished toast stays up with a full bar before it goes. */
private const val DONE_HOLD_MS = 700L

/** Padding inside the toast, the same on every side so the bar's corners are concentric with it. */
private val ToastPadding = 16.dp

/** The bar track: concentric with the toast (20dp card, 16dp in: 4dp). */
private val TrackShape = RoundedCornerShape(FranklinShapes.concentric(FranklinShapes.CardRadius, ToastPadding))

/**
 * A toast for work in progress ("Looking up your shows · 12 of 40"): a message, an optional
 * short [detail] on the right, and a slim linear bar, determinate when [progress] (0..1) is
 * known, otherwise an indeterminate sweep. It never takes focus, so the page stays usable
 * underneath (Material snackbar guidance: brief, at the bottom, never interrupts).
 *
 * Place it in the screen's bottom-end corner inside the safe area (e.g. `Alignment.BottomEnd`
 * with `FranklinLayout.ScreenMarginHorizontal` / `ScreenMarginBottom` padding).
 *
 * Auto-hide: when [visible] turns false the bar fills to the end, holds briefly, then the toast
 * slides away. The last message stays on screen while it leaves, so it never collapses mid-exit.
 */
@Composable
fun FranklinProgressToast(
    visible: Boolean,
    message: String,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    detail: String? = null,
    icon: ImageVector? = null,
    width: Dp = 296.dp,
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography

    // What is shown, kept while the toast animates out.
    var shown by remember { mutableStateOf(visible) }
    var finishing by remember { mutableStateOf(false) }
    var lastMessage by remember { mutableStateOf(message) }
    var lastDetail by remember { mutableStateOf(detail) }
    var lastProgress by remember { mutableStateOf(progress) }
    if (visible) {
        lastMessage = message
        lastDetail = detail
        lastProgress = progress
    }
    LaunchedEffect(visible) {
        if (visible) {
            finishing = false
            shown = true
        } else if (shown) {
            finishing = true
            delay(DONE_HOLD_MS)
            shown = false
        }
    }
    val target = if (finishing) 1f else lastProgress?.takeIf { it > 0f && !it.isNaN() }

    AnimatedVisibility(
        visible = shown,
        modifier = modifier,
        enter = fadeIn(FranklinMotion.defaultEffects()) +
            slideInVertically(FranklinMotion.defaultSpatial()) { it / 2 },
        exit = fadeOut(FranklinMotion.fastEffects()) +
            slideOutVertically(FranklinMotion.fastSpatial()) { it / 2 },
    ) {
        Column(
            modifier = Modifier
                .width(width)
                .clip(FranklinShapes.Card)
                .background(colors.surfaceContainerHigh)
                .border(1.dp, colors.outlineStrong, FranklinShapes.Card)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    progressBarRangeInfo = target?.let { ProgressBarRangeInfo(it.coerceIn(0f, 1f), 0f..1f) }
                        ?: ProgressBarRangeInfo.Indeterminate
                }
                .padding(ToastPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = lastMessage,
                    style = type.body,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val d = lastDetail
                if (d != null) {
                    Text(text = d, style = type.caption, color = colors.onSurfaceVariant, maxLines = 1)
                }
            }
            ToastBar(target)
        }
    }
}

/**
 * The toast's slim bar: 4dp, on a track one step lighter than the toast so it reads.
 * Drawn in the Draw phase (`drawBehind`) so indeterminate sweeps never trigger layout passes.
 * Any `null` or `<= 0f` progress renders the smooth indeterminate sweep instead of a frozen dot.
 */
@Composable
private fun ToastBar(progress: Float?) {
    val colors = FranklinTheme.colors
    val determinate = progress != null && progress > 0f && !progress.isNaN()
    val shownFraction = animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = FranklinMotion.defaultEffects(),
        label = "toastProgress",
    )
    val sweep = if (!determinate) {
        rememberInfiniteTransition(label = "toastSweep").animateFloat(
            initialValue = -0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "toastSweepPhase",
        )
    } else {
        null
    }
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(TrackShape)
            .background(colors.surfaceContainerHighest)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                if (determinate) {
                    val fillW = (size.width * shownFraction.value.coerceIn(0.03f, 1f))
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
