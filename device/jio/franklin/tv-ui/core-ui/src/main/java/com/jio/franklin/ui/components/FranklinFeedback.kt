package com.jio.franklin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.rememberMotionEnabled
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.delay

enum class FranklinTone { Neutral, Info, Success, Warning, Error }

private val SpinnerArcEasing = CubicBezierEasing(0.333f, 0f, 0.667f, 1f)

/**
 * The one circular indeterminate spinner for all Franklin TV surfaces.
 *
 * Pure Compose draw-phase rendering (`drawWithCache` + `onDrawBehind`): reading the animation
 * state inside the draw lambda avoids recomposition and layout work every frame on low-end TV
 * hardware. Respects [rememberMotionEnabled] (holds a static indicator when animations are off).
 */
@Composable
fun FranklinSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    strokeWidth: Dp = (size.value * 0.1f).coerceIn(2f, 4.5f).dp,
    color: Color = Color.Unspecified,
    trackColor: Color = Color.Transparent,
) {
    val resolvedColor = if (color == Color.Unspecified) FranklinTheme.colors.primary else color
    val motionEnabled = rememberMotionEnabled()
    val frame = if (motionEnabled) {
        rememberInfiniteTransition(label = "franklinSpinner").animateFloat(
            initialValue = 0f,
            targetValue = 60f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1800, easing = LinearEasing)),
            label = "franklinSpinnerFrame",
        )
    } else {
        null
    }
    Spacer(
        modifier = modifier
            .size(size)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }
            .drawWithCache {
                val strokePx = strokeWidth.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(
                    (this.size.width - strokePx).coerceAtLeast(1f),
                    (this.size.height - strokePx).coerceAtLeast(1f),
                )
                val topLeft = Offset(inset, inset)
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                onDrawBehind {
                    if (trackColor != Color.Transparent) {
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                    }
                    if (frame == null) {
                        drawArc(
                            color = resolvedColor,
                            startAngle = -90f,
                            sweepAngle = 240f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                    } else {
                        val f = frame.value
                        val start = lerp(0f, 99f, SpinnerArcEasing.transform(((f - 10f) / 50f).coerceIn(0f, 1f)))
                        val end = lerp(1f, 100f, SpinnerArcEasing.transform((f / 50f).coerceIn(0f, 1f)))
                        val sweep = ((end - start) * 3.6f).coerceAtLeast(12f)
                        drawArc(
                            color = resolvedColor,
                            startAngle = -90f + f / 60f * 360f + start * 3.6f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                    }
                }
            },
    )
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
    FranklinLinearBar(
        progress = progress,
        height = 6.dp,
        shape = CircleShape,
        trackColor = FranklinTheme.colors.surfaceContainerHigh,
        modifier = modifier,
    )
}

/**
 * Shared draw-phase linear bar used by both [FranklinProgressBar] and [FranklinProgressToast].
 * Reads animated fraction/sweep only in `drawBehind` and respects [rememberMotionEnabled].
 */
@Composable
private fun FranklinLinearBar(
    progress: Float?,
    height: Dp,
    shape: Shape,
    trackColor: Color,
    modifier: Modifier = Modifier,
    stepped: Boolean = false,
) {
    val colors = FranklinTheme.colors
    val determinate = progress != null && progress > 0f && !progress.isNaN()
    val motionEnabled = rememberMotionEnabled()
    val shownFraction = animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = FranklinMotion.defaultEffects(),
        label = "linearBarProgress",
    )
    val step = remember { mutableIntStateOf(0) }
    if (!determinate && stepped) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000)
                step.intValue = (step.intValue + 1) % 4
            }
        }
    }
    val sweep = if (!determinate && motionEnabled && !stepped) {
        rememberInfiniteTransition(label = "linearBarSweep").animateFloat(
            initialValue = -0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "linearBarSweepPhase",
        )
    } else {
        null
    }
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(trackColor)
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
                    val phase = if (stepped) step.intValue * 0.65f / 3f else sweep?.value ?: 0.32f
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

private class ToastPillSnapshot(var message: String = "", var tone: FranklinTone = FranklinTone.Neutral)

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
    val snapshot = remember { ToastPillSnapshot() }
    if (!message.isNullOrBlank()) {
        snapshot.message = message
        snapshot.tone = tone
    }

    val icon = when (snapshot.tone) {
        FranklinTone.Success -> FranklinIcons.CheckCircle
        FranklinTone.Error -> FranklinIcons.Close
        else -> FranklinIcons.Info
    }
    val iconTint = when (snapshot.tone) {
        FranklinTone.Success -> colors.success
        FranklinTone.Warning -> colors.warning
        FranklinTone.Error -> colors.error
        FranklinTone.Info -> colors.info
        FranklinTone.Neutral -> colors.onSurfaceVariant
    }

    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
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
                text = snapshot.message,
                style = FranklinTheme.typography.body,
                color = colors.onSurface,
                maxLines = 2,
            )
        }
    }
}

/** How long a finished toast stays up with a full bar before it goes. */
private const val DONE_HOLD_MS = 700L

/** Padding inside the toast, the same on every side so the bar's corners are concentric with it. */
private val ToastPadding = 16.dp

/** The bar track: concentric with the toast (20dp card, 16dp in: 4dp). */
private val TrackShape = RoundedCornerShape(FranklinShapes.concentric(FranklinShapes.CardRadius, ToastPadding))

private class ProgressToastSnapshot(
    var message: String = "",
    var detail: String? = null,
    var progress: Float? = null,
)

/**
 * A toast for work in progress ("Looking up your shows · 12 of 40"): a message, an optional
 * short [detail] on the right, and a slim linear bar, determinate when [progress] (0..1) is
 * known, otherwise an indeterminate sweep. It never takes focus, so the page stays usable
 * underneath (Material snackbar guidance: brief, at the bottom, never interrupts).
 *
 * Place it in the screen's bottom-end corner inside the safe area (e.g. `Alignment.BottomEnd`
 * with `FranklinLayout.ScreenMarginHorizontal` / `ScreenMarginBottom` padding).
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
    /** With no known progress, the bar moves once a second instead of every frame (long background work). */
    stepped: Boolean = false,
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography

    var shown by remember { mutableStateOf(visible) }
    var finishing by remember { mutableStateOf(false) }
    val snapshot = remember { ProgressToastSnapshot(message, detail, progress) }
    if (visible) {
        snapshot.message = message
        snapshot.detail = detail
        snapshot.progress = progress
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
    val target = if (finishing) 1f else snapshot.progress?.takeIf { it > 0f && !it.isNaN() }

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
                    text = snapshot.message,
                    style = type.body,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val d = snapshot.detail
                if (d != null) {
                    Text(text = d, style = type.caption, color = colors.onSurfaceVariant, maxLines = 1)
                }
            }
            FranklinLinearBar(
                progress = target,
                height = 4.dp,
                shape = TrackShape,
                trackColor = colors.surfaceContainerHighest,
                stepped = stepped,
            )
        }
    }
}

/**
 * The one error state for every Franklin TV surface, mirroring [FranklinEmptyState] with an
 * error-tinted icon badge and optional Retry CTA. Keeps text within 10-foot reading width.
 */
@Composable
fun FranklinErrorState(
    message: AnnotatedString,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector = FranklinIcons.Info,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    retryFocusRequester: FocusRequester? = null,
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.errorSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = colors.error, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(4.dp))
            if (!title.isNullOrBlank()) {
                Text(title, style = type.headline, color = colors.onSurface, textAlign = TextAlign.Center)
            }
            Text(
                text = message,
                style = type.body,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (retryLabel != null && onRetry != null) {
                Spacer(Modifier.height(8.dp))
                FranklinConnectedButton(
                    text = retryLabel,
                    position = FranklinShapes.GroupPosition.Single,
                    onClick = onRetry,
                    emphasis = FranklinButtonEmphasis.High,
                    size = FranklinButtonSize.Compact,
                    modifier = if (retryFocusRequester != null) Modifier.focusRequester(retryFocusRequester) else Modifier,
                )
            }
        }
    }
}

/** String convenience overload of [FranklinErrorState]. */
@Composable
fun FranklinErrorState(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector = FranklinIcons.Info,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    retryFocusRequester: FocusRequester? = null,
) {
    FranklinErrorState(
        message = remember(message) { AnnotatedString(message) },
        modifier = modifier,
        title = title,
        icon = icon,
        retryLabel = retryLabel,
        onRetry = onRetry,
        retryFocusRequester = retryFocusRequester,
    )
}
