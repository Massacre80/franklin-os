package com.jio.franklin.ui.motion

import androidx.compose.animation.core.AnimationSpec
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
 * - The glide is a critically damped spring: no overshoot, and when the next key press arrives
 *   mid-scroll it carries on from the current speed instead of stopping and restarting, which is
 *   what made holding the D-pad stutter.
 */
object FranklinScroll {
    /** Room kept between the focused item and the edge: a share of the list, capped. */
    private const val EdgeShare = 0.12f

    val ScrollSpring: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)

    fun bringIntoViewSpec(edgeMaxPx: Float): BringIntoViewSpec = object : BringIntoViewSpec {
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override val scrollAnimationSpec: AnimationSpec<Float> = ScrollSpring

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
}

/** The theme's [FranklinScroll] spec for the current density. */
@Composable
fun rememberFranklinBringIntoViewSpec(): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density) { FranklinScroll.bringIntoViewSpec(with(density) { 56.dp.toPx() }) }
}
