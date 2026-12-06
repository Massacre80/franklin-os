package com.jio.franklin.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
