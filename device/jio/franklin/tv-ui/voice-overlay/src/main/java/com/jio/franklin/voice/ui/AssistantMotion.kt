package com.jio.franklin.voice.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.components.FranklinSkeletonBox
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Assistant motion tokens grounded in Material 3 Expressive TV motion & FranklinMotion:
 * - Spatial spring (damping 0.85, stiffness 380): interruptible, fluid pill morph & bounds glide.
 * - Critically damped effects (damping 1.0): zero alpha/color overshoot.
 * - Skeleton loading uses FranklinSkeletonHost (single shared pulse clock, zero per-frame Brush).
 */
internal object AssistantMotion {
    /** Half screen ↔ full screen: the pill, question, answer and tiles glide to their new places. */
    const val MorphMs = 360
    /** The overlay arriving: pill rises & expands on spatial spring. */
    const val EnterMs = FranklinMotion.Duration.Base
    /** The overlay leaving: quick, so whatever it opened isn't kept waiting. */
    const val ExitMs = FranklinMotion.Duration.Instant

    /** M3 Expressive TV spatial spring for pill entrance & interactive morphs. */
    fun pillSpring(): SpringSpec<Float> = spring(dampingRatio = 0.85f, stiffness = 380f)

    /** Critically damped spring for opacity/effects. */
    fun effectsSpring(): SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 420f)
}

/** The scopes a shared element needs: the [SharedTransitionScope] and the expand/collapse content. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal class AssistantShared(val transition: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

internal val LocalAssistantShared = compositionLocalOf<AssistantShared?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val MorphBounds = BoundsTransform { _, _ -> tween(AssistantMotion.MorphMs, easing = FranklinMotion.Ease.Standard) }

/**
 * Marks a top-level element present in both compact and full-screen layouts.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.assistantShared(key: String, remeasure: Boolean = false): Modifier {
    val shared = LocalAssistantShared.current ?: return this
    return with(shared.transition) {
        this@assistantShared.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = shared.visibility,
            enter = fadeIn(tween(FranklinMotion.Duration.Quick, easing = FranklinMotion.Ease.Standard)),
            exit = fadeOut(tween(FranklinMotion.Duration.Instant, easing = FranklinMotion.Ease.Standard)),
            boundsTransform = MorphBounds,
            resizeMode = if (remeasure) SharedTransitionScope.ResizeMode.RemeasureToBounds
            else SharedTransitionScope.ResizeMode.scaleToBounds(),
        )
    }
}

/**
 * Lazy-list-safe shared bounds (Compose animation.md §2.1): attaches `sharedBounds` ONLY while
 * the tile is actually visible inside the viewport so offscreen / pre-fetched tiles never pay
 * SharedTransitionScope instantiation overhead during fast D-pad scrolling.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.assistantSharedVisible(key: String): Modifier {
    val shared = LocalAssistantShared.current ?: return this
    var visible by remember(key) { mutableStateOf(false) }
    val sharedMod = if (visible) {
        with(shared.transition) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key),
                animatedVisibilityScope = shared.visibility,
                enter = fadeIn(tween(FranklinMotion.Duration.Quick, easing = FranklinMotion.Ease.Standard)),
                exit = fadeOut(tween(FranklinMotion.Duration.Instant, easing = FranklinMotion.Ease.Standard)),
                boundsTransform = MorphBounds,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
            )
        }
    } else {
        Modifier
    }
    return this
        .onVisibilityChanged(minFractionVisible = 0.01f) { visible = it }
        .then(sharedMod)
}

private val SkeletonTileShape = RoundedCornerShape(Spec.TileRadius)
private val SkeletonBarShape = RoundedCornerShape(5.dp)

/**
 * Result tile placeholder powered by [FranklinSkeletonBox] inside a [FranklinSkeletonHost]:
 * zero per-frame Brush.linearGradient allocations on Mali-G31.
 */
@Composable
internal fun ResultTileSkeleton(large: Boolean, modifier: Modifier = Modifier) {
    val c = FranklinTheme.colors
    val artHeight: Dp = if (large) 168.dp else 150.dp
    Column(
        modifier
            .width(PosterTileWidth)
            .clip(SkeletonTileShape)
            .background(c.surfaceContainer),
    ) {
        FranklinSkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(artHeight),
            shape = RoundedCornerShape(0.dp),
        )
        Spacer(Modifier.height(10.dp))
        FranklinSkeletonBox(
            modifier = Modifier
                .padding(start = 10.dp)
                .fillMaxWidth(0.78f)
                .height(10.dp),
            shape = SkeletonBarShape,
        )
        Spacer(Modifier.height(6.dp))
        FranklinSkeletonBox(
            modifier = Modifier
                .padding(start = 10.dp)
                .fillMaxWidth(0.48f)
                .height(8.dp),
            shape = SkeletonBarShape,
        )
        Spacer(Modifier.height(12.dp))
    }
}
