package com.jio.franklin.ui.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FloatAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min

/**
 * How every list and row scrolls when the D-pad moves focus to something that isn't fully on
 * screen (provided once by the theme as `LocalBringIntoViewSpec`; a list with its own pivot still
 * overrides it locally).
 *
 * - The focused item stops a margin short of the edge it is moving toward, so the next one peeks
 *   in and you can see there is more (Android TV: keep focus away from the screen edge).
 * - Nothing moves while the focused item is already comfortably on screen.
 * - The glide is [StepGlide]: Google TV's 500ms quintic ease-out per D-pad step. It cannot
 *   overshoot, and when the next key press arrives mid-scroll it carries on from the current
 *   position without ever slowing down first, so holding the D-pad does not stutter.
 */
object FranklinScroll {
    /** Room kept between the focused item and the edge: a share of the list, capped. */
    private const val EdgeShare = 0.12f

    /**
     * One D-pad scroll step, as Google TV does it: the distance is covered in
     * [FranklinMotion.Duration.ScrollStep] (500ms) on a quintic ease-out
     * ([FranklinMotion.Ease.ScrollStep]). Used by [bringIntoViewSpec] and [horizontalShelfSpec];
     * a list with its own `BringIntoViewSpec` should return this from `scrollAnimationSpec`.
     */
    val StepGlide: AnimationSpec<Float> = QuinticStepSpec(FranklinMotion.Duration.ScrollStep)

    /**
     * The earlier critically damped scroll spring (zero overshoot, carries velocity). Kept for
     * callers that still name it; the theme's specs now use [StepGlide].
     */
    val ScrollSpring: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 360f)

    /** The earlier horizontal shelf spring. Kept for callers that still name it; see [StepGlide]. */
    val HorizontalShelfSpring: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)

    fun bringIntoViewSpec(edgeMaxPx: Float): BringIntoViewSpec = object : BringIntoViewSpec {
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override val scrollAnimationSpec: AnimationSpec<Float> = StepGlide

        override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
            val child = abs(size)
            val margin = min(containerSize * EdgeShare, edgeMaxPx)
            val leading = offset
            val trailing = offset + child
            return when {
                // Bigger than the room between the margins: line its start up with the margin.
                child >= containerSize - 2 * margin -> leading - min(margin, (containerSize - child).coerceAtLeast(0f))
                leading < margin -> leading - margin
                trailing > containerSize - margin -> trailing - (containerSize - margin)
                else -> 0f
            }
        }
    }

    /**
     * Google TV-style horizontal shelf pivot: keeps the focused card aligned cleanly at
     * [leadingOffsetPx] (matching `contentPadding`'s start inset) with [StepGlide], so every
     * D-pad Right/Left glides by one card width with zero edge jump.
     */
    fun horizontalShelfSpec(leadingOffsetPx: Float): BringIntoViewSpec = object : BringIntoViewSpec {
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override val scrollAnimationSpec: AnimationSpec<Float> = StepGlide

        override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
            if (containerSize <= 0f) return 0f
            val childSize = abs(size)
            val spaceAvailable = containerSize - leadingOffsetPx
            val targetLeading = if (childSize <= containerSize && spaceAvailable < childSize) {
                containerSize - childSize
            } else {
                leadingOffsetPx
            }
            return offset - targetLeading
        }
    }
}

/** The theme's [FranklinScroll] spec for the current density. */
@Composable
fun rememberFranklinBringIntoViewSpec(): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density) { FranklinScroll.bringIntoViewSpec(with(density) { 56.dp.toPx() }) }
}

/** Horizontal shelf [BringIntoViewSpec] aligned to [leadingOffset] with [FranklinScroll.StepGlide]. */
@Composable
fun rememberFranklinHorizontalShelfSpec(leadingOffset: androidx.compose.ui.unit.Dp): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density, leadingOffset) {
        FranklinScroll.horizontalShelfSpec(with(density) { leadingOffset.toPx() })
    }
}

/**
 * A quintic ease-out to the target over [durationMillis] that can be picked up at any point.
 *
 * Why not `tween(500, quinticEasing)`: the scroller that fulfils bring-into-view requests
 * (foundation `UpdatableAnimationState.animateToZero`) does not run a spec from 0 to its
 * duration. Every frame it asks the spec for the value one frame after "now", handing in only
 * the distance still to go and the velocity the spec reported the frame before. A tween ignores
 * that velocity, so each frame would be the first frame of a new 500ms tween: an exponential
 * crawl whose tail takes about twice as long. A spring uses the velocity but starts from rest,
 * so it eases in, which Google TV's curve does not.
 *
 * This spec is the quintic curve written so that distance-to-go and velocity are enough to know
 * where on the curve we are. With `s` the share of the duration still left (1 at the start, 0
 * at the end), the curve is `remaining = d * s^5` and `velocity = -5 * d * s^4 / T`, hence
 * `s = 5 * |remaining| / (|velocity| * T)`.
 *
 * - One step: exactly `(t - 1)^5 + 1` over [durationMillis].
 * - A new target mid-scroll (the next key): the distance to go grows, `s` comes out above 1 and
 *   is capped there, i.e. a fresh full-length ease-out from the current position. Its starting
 *   speed, `5 * remaining / T`, is then higher than the current speed, so the scroll only ever
 *   speeds up when a key arrives, never dips. When `s` stays below 1 the scroll just continues
 *   at its current speed and ends sooner.
 * - Reversing direction, or no usable velocity: a fresh ease-out.
 * - It decelerates all the way, so it cannot overshoot.
 *
 * Stateless and allocation-free.
 */
private class QuinticStepSpec(durationMillis: Int) : FloatAnimationSpec {
    private val durationNanos = durationMillis * 1_000_000L
    private val durationSeconds = durationMillis / 1000f

    /** Share of the duration still to run, from the distance to go and the current velocity. */
    private fun shareLeft(remaining: Float, velocity: Float): Float {
        // Moving toward the target means the velocity has the sign opposite to `remaining`.
        if (velocity == 0f || (velocity < 0f) != (remaining > 0f)) return 1f
        val s = 5f * abs(remaining) / (abs(velocity) * durationSeconds)
        return if (s > 0f && s < 1f) s else 1f
    }

    override fun getValueFromNanos(
        playTimeNanos: Long,
        initialValue: Float,
        targetValue: Float,
        initialVelocity: Float,
    ): Float {
        val remaining = initialValue - targetValue
        if (remaining == 0f) return targetValue
        val s = shareLeft(remaining, initialVelocity)
        val after = (s - playTimeNanos.toFloat() / durationNanos).coerceAtLeast(0f)
        val k = after / s
        return targetValue + remaining * (k * k * k * k * k)
    }

    override fun getVelocityFromNanos(
        playTimeNanos: Long,
        initialValue: Float,
        targetValue: Float,
        initialVelocity: Float,
    ): Float {
        val remaining = initialValue - targetValue
        if (remaining == 0f) return 0f
        val s = shareLeft(remaining, initialVelocity)
        val after = (s - playTimeNanos.toFloat() / durationNanos).coerceAtLeast(0f)
        val k = after / s
        // d/dt of remaining * (after / s)^5, per second.
        return -5f * remaining * (k * k * k * k) / (s * durationSeconds)
    }

    override fun getDurationNanos(initialValue: Float, targetValue: Float, initialVelocity: Float): Long {
        val remaining = initialValue - targetValue
        if (remaining == 0f) return 0L
        return (shareLeft(remaining, initialVelocity) * durationNanos).toLong()
    }
}
