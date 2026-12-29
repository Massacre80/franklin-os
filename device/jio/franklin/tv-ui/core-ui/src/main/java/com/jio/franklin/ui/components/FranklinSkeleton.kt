package com.jio.franklin.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.rememberMotionEnabled
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Shared 0f..1f pulse progress for all [FranklinSkeletonBox] / [Modifier.franklinSkeleton] nodes
 * inside a [FranklinSkeletonHost]. Read strictly during the Draw phase so pulsing triggers zero
 * recompositions, zero relayouts, and zero per-frame allocations.
 */
private val StaticZeroPulse: State<Float> = object : State<Float> {
    override val value: Float = 0f
}

private val LocalFranklinSkeletonPulse = compositionLocalOf<State<Float>?> { null }

/**
 * Hosts a single shared skeleton pulse clock for an entire loading layout (e.g. the Home
 * skeleton or a placeholder row).
 *
 * Performance guarantees (verified for low-RAM / ALU-bound TV GPUs such as Mali-G31):
 * - At most **one** [rememberInfiniteTransition] runs for all descendants combined.
 * - Zero [androidx.compose.ui.graphics.Brush] / shader allocations per frame — placeholders draw
 *   a cached [androidx.compose.ui.graphics.Outline] with an alpha-blended Graphite fill.
 * - Honors [rememberMotionEnabled]: when system animator scale is 0, runs **zero** animations and
 *   renders crisp static Graphite placeholders.
 * - Disposed automatically the instant the skeleton leaves composition (0% ongoing overhead).
 */
@Composable
fun FranklinSkeletonHost(
    content: @Composable () -> Unit,
) {
    val existing = LocalFranklinSkeletonPulse.current
    if (existing != null) {
        content()
        return
    }
    val motionEnabled = rememberMotionEnabled()
    val pulse: State<Float> = if (motionEnabled) {
        val transition = rememberInfiniteTransition(label = "FranklinSkeletonPulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "skeletonPulse",
        )
    } else {
        StaticZeroPulse
    }
    CompositionLocalProvider(LocalFranklinSkeletonPulse provides pulse, content = content)
}

/**
 * Draws a Monochrome Graphite skeleton fill strictly in the Draw phase.
 *
 * When placed inside [FranklinSkeletonHost], shares the host's single clock; otherwise falls back
 * to a static [baseColor] fill so stray placeholders never spawn surprise infinite animations.
 */
@Composable
fun Modifier.franklinSkeleton(
    shape: Shape = FranklinShapes.MediaCard,
    baseColor: Color = FranklinTheme.colors.surfaceContainerLow,
    pulseColor: Color = FranklinTheme.colors.surfaceContainerHigh,
): Modifier {
    val pulse = LocalFranklinSkeletonPulse.current ?: StaticZeroPulse
    return this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawBehind {
            drawOutline(outline = outline, color = baseColor)
            val a = pulse.value
            if (a > 0.005f) {
                drawOutline(outline = outline, color = pulseColor, alpha = a * SkeletonMaxPulseAlpha)
            }
        }
    }
}

/**
 * Monochrome Graphite skeleton placeholder block (tiles, cards, hero elements, pills).
 * Non-focusable so it never steals D-pad focus from navigation while content is loading.
 */
@Composable
fun FranklinSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = FranklinShapes.MediaCard,
    baseColor: Color = FranklinTheme.colors.surfaceContainerLow,
    pulseColor: Color = FranklinTheme.colors.surfaceContainerHigh,
) {
    Spacer(
        modifier = modifier.franklinSkeleton(
            shape = shape,
            baseColor = baseColor,
            pulseColor = pulseColor,
        ),
    )
}

/** Pill-rounded skeleton bar for row headers, titles, subtitles, and metadata chips. */
@Composable
fun FranklinSkeletonTextLine(
    width: Dp,
    modifier: Modifier = Modifier,
    height: Dp = 12.dp,
    shape: Shape = CircleShape,
    baseColor: Color = FranklinTheme.colors.surfaceContainerLow,
    pulseColor: Color = FranklinTheme.colors.surfaceContainerHigh,
) {
    FranklinSkeletonBox(
        modifier = modifier
            .width(width)
            .height(height),
        shape = shape,
        baseColor = baseColor,
        pulseColor = pulseColor,
    )
}

/** Caps peak brightness in the Monochrome Graphite range (~#202127 -> ~#292B33). */
private const val SkeletonMaxPulseAlpha = 0.55f
