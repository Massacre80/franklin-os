package com.jio.franklin.voice.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme

/*
 * The assistant's motion, on the Franklin motion tokens (FranklinMotion): one standard curve for
 * things moving on screen, the entrance curve for things arriving, nothing linear but the shimmer.
 */
internal object AssistantMotion {
    /** Half screen ↔ full screen: the pill, question, answer and tiles glide to their new places. */
    const val MorphMs = 420
    /** The overlay arriving: pill grows and rises, cards follow. */
    const val EnterMs = FranklinMotion.Duration.Slow
    /** The overlay leaving: quick, so whatever it opened isn't kept waiting. */
    const val ExitMs = FranklinMotion.Duration.Quick
}

/** The scopes a shared element needs: the [SharedTransitionScope] and the expand/collapse content. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal class AssistantShared(val transition: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

internal val LocalAssistantShared = compositionLocalOf<AssistantShared?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val MorphBounds = BoundsTransform { _, _ -> tween(AssistantMotion.MorphMs, easing = FranklinMotion.Ease.Standard) }

/**
 * Marks something that is in both the half-screen and the full-screen layout ([key] the same in
 * both): it moves and resizes between them instead of fading out in one place and in at another.
 * [remeasure]: lay the content out at every in-between size (the pill, whose contents reflow);
 * otherwise it is scaled (cheaper: tiles, text).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.assistantShared(key: String, remeasure: Boolean = false): Modifier {
    val shared = LocalAssistantShared.current ?: return this
    return with(shared.transition) {
        this@assistantShared.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = shared.visibility,
            enter = fadeIn(tween(FranklinMotion.Duration.Base, easing = FranklinMotion.Ease.Standard)),
            exit = fadeOut(tween(FranklinMotion.Duration.Instant, easing = FranklinMotion.Ease.Standard)),
            boundsTransform = MorphBounds,
            resizeMode = if (remeasure) SharedTransitionScope.ResizeMode.RemeasureToBounds
            else SharedTransitionScope.ResizeMode.scaleToBounds(),
        )
    }
}

/**
 * A soft highlight that sweeps across loading placeholders. One transition drives every
 * placeholder on screen, so they shimmer together; drawn per frame from a cached brush.
 */
@Composable
internal fun rememberShimmerProgress(): Float {
    val t = rememberInfiniteTransition(label = "shimmer")
    val p by t.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer",
    )
    return p
}

/** A placeholder block with the shared shimmer sweeping over it. */
internal fun Modifier.shimmer(progress: () -> Float, base: Color, highlight: Color): Modifier = drawWithCache {
    val band = size.width.coerceAtLeast(1f) * 0.9f
    onDrawBehind {
        drawRect(base)
        val x = -band + (size.width + 2 * band) * progress()
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, highlight, Color.Transparent),
                start = Offset(x - band / 2, 0f), end = Offset(x + band / 2, size.height),
            ),
        )
    }
}

/**
 * A result tile while the answer is on its way: the same size and shape as the [ResultTile] that
 * replaces it (art, then two lines), so nothing jumps when the results arrive.
 */
@Composable
internal fun ResultTileSkeleton(progress: () -> Float, large: Boolean, modifier: Modifier = Modifier) {
    val c = FranklinTheme.colors
    val base = c.surfaceContainerHigh
    val hi = Color.White.copy(alpha = 0.06f)
    val artHeight: Dp = if (large) 168.dp else 150.dp
    Column(modifier.width(PosterTileWidth).clip(RoundedCornerShape(Spec.TileRadius)).background(c.surfaceContainer)) {
        Box(Modifier.fillMaxWidth().height(artHeight).shimmer(progress, base, hi))
        Spacer(Modifier.height(10.dp))
        Box(Modifier.padding(start = 10.dp).fillMaxWidth(0.8f).height(10.dp).clip(RoundedCornerShape(5.dp)).shimmer(progress, base, hi))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.padding(start = 10.dp).fillMaxWidth(0.5f).height(8.dp).clip(RoundedCornerShape(4.dp)).shimmer(progress, base, hi))
        Spacer(Modifier.height(12.dp))
    }
}
