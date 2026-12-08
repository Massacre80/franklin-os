package com.jio.franklin.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Material 3 Expressive Motion System for Franklin TV OS.
 *
 * Mirrors official Android Jetpack Compose MotionScheme architecture:
 * - Spatial springs (underdamped): organic physical settle for position & scale.
 * - Effects springs (critically damped, dampingRatio = 1.0f): zero-overshoot alpha/color.
 * - All continuous transforms are read inside Modifier.graphicsLayer { } so Android's
 *   GPU RenderThread updates native RenderNodes directly with zero per-frame recomposition
 *   or layout passes (60fps on Amlogic S905X2 Mali-G31 MP2).
 */
object FranklinMotion {

    // Spatial specs — position, translation, scale
    fun <T> fastSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.84f,
        stiffness = 700f,
    )

    fun <T> defaultSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = 420f,
    )

    fun <T> gentleSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.86f,
        stiffness = 280f,
    )

    // Effects specs — opacity, color (critically damped so alpha never overshoots 1.0f)
    fun <T> fastEffects(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1400f,
    )

    fun <T> defaultEffects(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 650f,
    )

    /**
     * Directional horizontal step transition for multi-step flows (Setup Wizard).
     */
    fun stepTransition(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        val enter = fadeIn(animationSpec = defaultEffects()) +
            slideInHorizontally(animationSpec = defaultSpatial<IntOffset>()) { fullWidth ->
                (fullWidth * 0.06f * dir).toInt()
            }
        val exit = fadeOut(animationSpec = fastEffects()) +
            slideOutHorizontally(animationSpec = fastSpatial<IntOffset>()) { fullWidth ->
                (-fullWidth * 0.04f * dir).toInt()
            }
        return enter togetherWith exit
    }

    // region Tween tokens (M3 Expressive easing and duration scale; same values as the launcher)
    //
    // For things that must never overshoot: sheets and overlays sliding in from an edge, pages
    // stepping inside a sheet, fades and loading pulses. Springs above stay for focus and scale.
    // Every tween here follows the system animator duration scale (Compose reads
    // ANIMATOR_DURATION_SCALE), so "Remove animations" makes them instant.

    /** M3 easing curves. */
    object Easing {
        /** Most on-screen movement and fades (also the launcher's "emphasized"). */
        val Standard: androidx.compose.animation.core.Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

        /** Something arriving on screen: fast start, long gentle settle. */
        val EmphasizedDecelerate: androidx.compose.animation.core.Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

        /** Something leaving the screen along the way it came: slow start, quick exit. */
        val EmphasizedAccelerate: androidx.compose.animation.core.Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

        /** Fades that go out of view. */
        val StandardAccelerate: androidx.compose.animation.core.Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

        /** Symmetric in-out, for looping pulses. */
        val Pulse: androidx.compose.animation.core.Easing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)
    }

    /** M3 duration tokens, in milliseconds. */
    object Duration {
        /** Small fades: content leaving during a page step. */
        const val Short3: Int = 150

        /** Exits of large surfaces (a sheet leaving) and short fades in. */
        const val Short4: Int = 200

        /** Page steps inside a surface; rows fading in. */
        const val Medium2: Int = 300

        /** Large surfaces arriving from a screen edge (the launcher's overlay duration). */
        const val Medium4: Int = 400

        /** One half-cycle of a loading pulse (the launcher's shimmer duration is a full 1200). */
        const val Pulse: Int = 900
    }

    /** A tween with the given duration and easing; no overshoot. */
    fun <T> tween(durationMillis: Int, easing: androidx.compose.animation.core.Easing, delayMillis: Int = 0): TweenSpec<T> =
        androidx.compose.animation.core.tween(durationMillis = durationMillis, delayMillis = delayMillis, easing = easing)

    /** Large surface (sheet, panel) arriving from a screen edge. */
    fun <T> surfaceEnter(): TweenSpec<T> = tween(Duration.Medium4, Easing.EmphasizedDecelerate)

    /** The same surface leaving along the same path. */
    fun <T> surfaceExit(): TweenSpec<T> = tween(Duration.Short4, Easing.EmphasizedAccelerate)

    /**
     * Horizontal shared-axis step between pages of one surface (M3): the old page fades out
     * quickly while drifting away, the new one drifts in by [distancePx] and fades in after it.
     * No overshoot. [forward] slides towards the start (deeper); back slides towards the end.
     */
    fun sharedAxisX(forward: Boolean, distancePx: Int): ContentTransform {
        val dir = if (forward) 1 else -1
        val enter = fadeIn(animationSpec = tween(Duration.Medium2 - Duration.Short3 / 2, Easing.Standard, delayMillis = Duration.Short3 / 2)) +
            slideInHorizontally(animationSpec = tween(Duration.Medium2, Easing.EmphasizedDecelerate)) { distancePx * dir }
        val exit = fadeOut(animationSpec = tween(Duration.Short3 / 2 + 15, Easing.StandardAccelerate)) +
            slideOutHorizontally(animationSpec = tween(Duration.Medium2, Easing.EmphasizedAccelerate)) { -distancePx * dir / 2 }
        return enter togetherWith exit
    }

    // endregion

    /**
     * Subtle vertical pane transition for Settings detail panes.
     */
    fun paneTransition(): ContentTransform {
        val enter = fadeIn(animationSpec = defaultEffects()) +
            slideInVertically(animationSpec = defaultSpatial<IntOffset>()) { fullHeight ->
                (fullHeight * 0.035f).toInt()
            }
        val exit = fadeOut(animationSpec = fastEffects()) +
            slideOutVertically(animationSpec = fastSpatial<IntOffset>()) { fullHeight ->
                (-fullHeight * 0.02f).toInt()
            }
        return enter togetherWith exit
    }
}

/**
 * GPU-accelerated staggered entrance animation using Modifier.graphicsLayer { }.
 *
 * Skips Composition and Layout phases during animation frames by updating the native
 * Android RenderNode directly on the RenderThread.
 *
 * @param index Item stagger index (capped at 6 so long lists remain immediate).
 * @param key Re-triggers entrance when screen/step/category key changes.
 * @param slideDp Vertical travel distance in dp.
 * @param stepDelayMs Stagger delay per index in milliseconds.
 */
fun Modifier.franklinStaggerEntrance(
    index: Int,
    key: Any = Unit,
    slideDp: Dp = 16.dp,
    stepDelayMs: Long = 38L,
): Modifier = composed {
    val density = LocalDensity.current
    val initialOffsetPx = with(density) { slideDp.toPx() }
    val alphaAnim = remember(key) { Animatable(0f) }
    val offsetAnim = remember(key) { Animatable(initialOffsetPx) }

    LaunchedEffect(key) {
        val waitMs = index.coerceIn(0, 6) * stepDelayMs
        if (waitMs > 0L) delay(waitMs)
        launch {
            alphaAnim.animateTo(1f, animationSpec = FranklinMotion.defaultEffects())
        }
        launch {
            offsetAnim.animateTo(0f, animationSpec = FranklinMotion.defaultSpatial())
        }
    }

    graphicsLayer {
        alpha = alphaAnim.value
        translationY = offsetAnim.value
    }
}

/**
 * False while the system says not to animate (developer option "Animator duration scale" off,
 * or "Remove animations"). Follows the setting live. Use it to hold looping animations still:
 * one-shot tweens already finish at once by themselves.
 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val enabled by produceState(initialValue = true) {
        // The window's scale is snapshot state that Compose keeps in step with the setting.
        val scale = coroutineContext[MotionDurationScale] ?: return@produceState
        snapshotFlow { scale.scaleFactor > 0f }.collect { value = it }
    }
    return enabled
}
