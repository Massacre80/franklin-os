package com.jio.franklin.ui.motion

import android.os.SystemClock
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * The Franklin motion scale: the same curves and durations as the web UI's `lib/motion.ts`
 * (krudo), named for what they are FOR so a call site picks a role, not a number.
 *
 * - Curves: [Ease.Standard] for things that move (sheets, panels, pages), [Ease.Entrance] for
 *   content arriving (rows, stagger), [Ease.Fold] for expand/collapse.
 * - Durations: [Duration.Instant] 160, [Duration.Quick] 200 (default), [Duration.Base] 250
 *   (sheets, panels), [Duration.Slow] 350 (full-screen movement only). Nothing routine is longer.
 * - Exits run a step faster than the matching entrance.
 * - Springs only for a pill sliding between options ([pillSpring]); everything else is a tween,
 *   so nothing overshoots.
 *
 * Every animated value here is read inside `graphicsLayer { }` / draw lambdas by the callers, so a
 * running animation only re-records layer properties (no recomposition, no layout) — what the
 * Mali-G31 needs. All tweens follow the system animator duration scale.
 */
object FranklinMotion {

    /** Curves (krudoEase). */
    object Ease {
        /** Chrome that moves: sheets, panels, pages, a highlight changing place. cubic-bezier(0.32, 0.72, 0, 1). */
        val Standard: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

        /** Content arriving: rows landing, staggered sections. Long settle. cubic-bezier(0.22, 1, 0.36, 1). */
        val Entrance: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

        /** Something folding open or shut (CSS ease-out). cubic-bezier(0, 0, 0.58, 1). */
        val Fold: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

        /** Looping pulses only (symmetric in-out); not for transitions. */
        val Pulse: Easing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)
    }

    /** Durations in milliseconds (krudoDuration). */
    object Duration {
        /** Toasts, colour/alpha under focus or the pointer, exits of small things. */
        const val Instant: Int = 160

        /** The default: most enter/exit and colour work. */
        const val Quick: Int = 200

        /** Larger surfaces: sheets, panels, a page stepping in. */
        const val Base: Int = 250

        /** The ceiling. Full-screen movement only. */
        const val Slow: Int = 350

        /** One half-cycle of a loading pulse (a loop, not a transition). */
        const val Pulse: Int = 900
    }

    /** Staggered entrance: small steps, few items, then everything else is simply there. */
    object Stagger {
        /** Delay between consecutive items. */
        const val StepMs: Int = 25

        /** Items past this index arrive together with it (8 items at most are staggered). */
        const val MaxIndex: Int = 7

        /** Only items composed this soon after their page appeared animate (not on scroll). */
        const val WindowMs: Long = 350L

        /** How far an arriving item rises. */
        val Rise: Dp = 10.dp
    }

    /** A tween on the scale; defaults to the standard curve. */
    fun <T> tween(durationMillis: Int, easing: Easing = Ease.Standard, delayMillis: Int = 0): TweenSpec<T> =
        androidx.compose.animation.core.tween(durationMillis = durationMillis, delayMillis = delayMillis, easing = easing)

    fun <T> instant(): TweenSpec<T> = tween(Duration.Instant)
    fun <T> quick(): TweenSpec<T> = tween(Duration.Quick)
    fun <T> base(): TweenSpec<T> = tween(Duration.Base)
    fun <T> slow(): TweenSpec<T> = tween(Duration.Slow)

    /** Content arriving (entrance curve), [Duration.Base] by default so the settle has room. */
    fun <T> entrance(durationMillis: Int = Duration.Base, delayMillis: Int = 0): TweenSpec<T> =
        tween(durationMillis, Ease.Entrance, delayMillis)

    /** Expand / collapse. */
    fun <T> fold(): TweenSpec<T> = tween(Duration.Quick, Ease.Fold)

    /** The one spring: a pill / highlight travelling between options (stiffness 380, damping 32). */
    fun <T> pillSpring(): SpringSpec<T> = spring(dampingRatio = 0.82f, stiffness = 380f)

    // region Role names used across the apps, now on the scale (no springs, no overshoot)

    /** Colour / alpha that follows focus or the pointer. */
    fun <T> fastEffects(): TweenSpec<T> = instant()

    /** Fades of content and small surfaces. */
    fun <T> defaultEffects(): TweenSpec<T> = quick()

    /** Small movement (a toast, a highlight). */
    fun <T> fastSpatial(): TweenSpec<T> = quick()

    /** Panel-sized movement. */
    fun <T> defaultSpatial(): TweenSpec<T> = base()

    /** Full-screen movement. */
    fun <T> gentleSpatial(): TweenSpec<T> = slow()

    /** A sheet or panel arriving from a screen edge. */
    fun <T> surfaceEnter(): TweenSpec<T> = base()

    /** The same surface leaving along the same path (a step faster). */
    fun <T> surfaceExit(): TweenSpec<T> = quick()

    // endregion

    /** How long the outgoing page has faded before the incoming one starts to show. */
    private const val PageOverlapMs = 60

    /**
     * The one page step, shared by the setup wizard, Settings sub-pages and the Quick Settings
     * sheet. Forward: the new page comes in from the end side by [distancePx] while the old one
     * drifts half that towards the start; back mirrors it. Only translation and alpha (layer
     * properties), no scale, and the exit is shorter than the entrance. The host must draw an
     * opaque background behind the pages so the cross-fade never shows the window through.
     */
    fun pageStep(forward: Boolean, distancePx: Int): ContentTransform {
        val dir = if (forward) 1 else -1
        val enter = fadeIn(tween(Duration.Quick, Ease.Entrance, delayMillis = PageOverlapMs)) +
            slideInHorizontally(tween(Duration.Base, Ease.Standard)) { distancePx * dir }
        val exit = fadeOut(tween(Duration.Instant - PageOverlapMs, Ease.Standard)) +
            slideOutHorizontally(tween(Duration.Instant, Ease.Standard)) { -distancePx * dir / 2 }
        return enter togetherWith exit
    }

    /** Same as [pageStep] (kept for the Quick Settings sheet's call site). */
    fun sharedAxisX(forward: Boolean, distancePx: Int): ContentTransform = pageStep(forward, distancePx)

    /**
     * Swapping one pane for another in place (Settings categories): a quick cross-fade only; the
     * new pane's sections supply the movement with their staggered entrance.
     */
    fun paneTransition(): ContentTransform =
        fadeIn(tween(Duration.Quick, Ease.Entrance)) togetherWith fadeOut(tween(Duration.Instant - PageOverlapMs))
}

/**
 * Hands out stagger slots to the items of one page, in composition order. Created by
 * [FranklinStaggerHost] when the page appears; items composed after [FranklinMotion.Stagger.WindowMs]
 * (scrolled in later, or loaded late) get no slot and are simply drawn.
 */
@Stable
class FranklinStaggerScope internal constructor(private val startedAt: Long) {
    private var next = 0

    internal fun claim(): Int? {
        if (SystemClock.uptimeMillis() - startedAt > FranklinMotion.Stagger.WindowMs) return null
        return next++
    }
}

/** The stagger scope of the page being composed; null where nothing should stagger. */
val LocalFranklinStagger = staticCompositionLocalOf<FranklinStaggerScope?> { null }

/** Starts a staggered entrance for the [franklinEnter] items of the page inside it. */
@Composable
fun FranklinStaggerHost(content: @Composable () -> Unit) {
    val scope = remember { FranklinStaggerScope(SystemClock.uptimeMillis()) }
    CompositionLocalProvider(LocalFranklinStagger provides scope, content = content)
}

/** Children of this (e.g. the rows of a section that arrives as one block) do not stagger. */
@Composable
fun FranklinNoStagger(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFranklinStagger provides null, content = content)
}

/**
 * Staggered arrival of one item inside a [FranklinStaggerHost]: it rises [rise] and fades in on
 * the entrance curve ([FranklinMotion.Duration.Base]), [FranklinMotion.Stagger.StepMs] after the
 * item before it, capped at [FranklinMotion.Stagger.MaxIndex]. Outside a host, or once the page's
 * entrance window has passed, this is a no-op. Only layer properties animate; alpha is modulated
 * per draw (no offscreen buffer).
 */
@Composable
fun Modifier.franklinEnter(rise: Dp = FranklinMotion.Stagger.Rise): Modifier {
    val scope = LocalFranklinStagger.current ?: return this
    val index = remember(scope) { scope.claim() } ?: return this
    val progress = remember(scope) { Animatable(0f) }
    LaunchedEffect(scope) {
        progress.animateTo(
            1f,
            FranklinMotion.entrance(delayMillis = min(index, FranklinMotion.Stagger.MaxIndex) * FranklinMotion.Stagger.StepMs),
        )
    }
    val risePx = with(LocalDensity.current) { rise.toPx() }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * risePx
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/**
 * Staggered entrance with an explicit [index], re-run whenever [key] changes (a setup step
 * header, say). Same curve, timing and cap as [franklinEnter].
 */
fun Modifier.franklinStaggerEntrance(
    index: Int,
    key: Any = Unit,
    slideDp: Dp = FranklinMotion.Stagger.Rise,
    stepDelayMs: Int = FranklinMotion.Stagger.StepMs,
): Modifier = composed {
    val risePx = with(LocalDensity.current) { slideDp.toPx() }
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.animateTo(
            1f,
            FranklinMotion.entrance(delayMillis = index.coerceIn(0, FranklinMotion.Stagger.MaxIndex) * stepDelayMs),
        )
    }
    graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * risePx
        compositingStrategy = CompositingStrategy.ModulateAlpha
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
