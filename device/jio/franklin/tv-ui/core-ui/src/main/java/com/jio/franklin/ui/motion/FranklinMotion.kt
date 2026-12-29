package com.jio.franklin.ui.motion

import android.os.SystemClock
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * The Franklin motion scale: the same curves and durations as the web UI's `lib/motion.ts`
 * (krudo), named for what they are FOR so a call site picks a role, not a number.
 *
 * - Curves: [Ease.Standard] for things that move (sheets, panels, pages), [Ease.Entrance] for
 *   content arriving (rows, stagger), [Ease.Fold] for expand/collapse.
 * - Durations: [Duration.Instant] 160, [Duration.Quick] 200 (default), [Duration.Base] 250
 *   (sheets, panels), [Duration.Slow] 350 (full-screen movement only). Nothing routine is longer,
 *   with two deliberate exceptions taken from Google TV's browsing motion: a card settling back
 *   after losing focus ([Duration.FocusOut] 500) and one D-pad scroll step ([Duration.ScrollStep]
 *   500). Both are long decelerations that nothing waits for.
 * - Card focus: [Duration.FocusIn] 300 with [Ease.FocusIn], [Duration.FocusOut] 500 with
 *   [Ease.FocusOut], OK held [Duration.CardPress] 150 with [Ease.Press] (see [franklinFocusLift]).
 * - Exits run a step faster than the matching entrance.
 * - Springs only for a pill sliding between options ([pillSpring]); everything else is a tween,
 *   so nothing overshoots.
 *
 * Every animated value here is read inside `graphicsLayer { }` / draw lambdas by the callers, so a
 * running animation only re-records layer properties (no recomposition, no layout) — what the
 * Mali-G31 needs. All tweens follow the system animator duration scale.
 */
object FranklinMotion {

    /** Curves (krudoEase + verified TV decelerate). */
    object Ease {
        /** Front-loaded TV decelerate (~85% travel in first 2 frames): focus, press dip, tab swaps. */
        val Snappy: Easing = CubicBezierEasing(0.12f, 1f, 0.4f, 1f)

        /** Chrome that moves: sheets, panels, pages, a highlight changing place. cubic-bezier(0.32, 0.72, 0, 1). */
        val Standard: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

        /** Content arriving: rows landing, staggered sections. Long settle. cubic-bezier(0.22, 1, 0.36, 1). */
        val Entrance: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

        /** Something folding open or shut (CSS ease-out). cubic-bezier(0, 0, 0.58, 1). */
        val Fold: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

        /** Looping pulses only (symmetric in-out); not for transitions. */
        val Pulse: Easing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

        /** A card gaining focus (Google TV card focus-in). cubic-bezier(0.1, 1, 0.4, 1). */
        val FocusIn: Easing = CubicBezierEasing(0.1f, 1f, 0.4f, 1f)

        /** A card settling back after losing focus (Google TV). cubic-bezier(0.4, 1, 0.1, 1). */
        val FocusOut: Easing = CubicBezierEasing(0.4f, 1f, 0.1f, 1f)

        /** A focused card while OK is held down (Google TV). cubic-bezier(0.2, 0, 0, 1). */
        val Press: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

        /**
         * One D-pad scroll step (Google TV): quintic ease-out, `(t - 1)^5 + 1`. Decelerates from
         * the first frame. Lists get it through [FranklinScroll.StepGlide], which also carries
         * on correctly when the next key arrives mid-scroll; use this easing directly only for a
         * one-shot tween.
         */
        val ScrollStep: Easing = Easing { t ->
            val u = t - 1f
            u * u * u * u * u + 1f
        }
    }

    /** Durations in milliseconds (krudoDuration + TV micro-reaction scale). */
    object Duration {
        /** Tactile press-in dip on OK / click (100ms, GPU scale only). */
        const val Press: Int = 100

        /** Fast outgoing clear for peer tab swaps & closing tasks so Mali-G31 avoids dual-screen overlap. */
        const val ExitFast: Int = 110

        /** Toasts, colour/alpha under focus or the pointer, exits of small things. */
        const val Instant: Int = 160

        /** The default: most enter/exit and colour work. */
        const val Quick: Int = 200

        /** Larger surfaces: sheets, panels, a page stepping in. */
        const val Base: Int = 250

        /**
         * The ceiling for anything the user waits on. Full-screen movement only. (Only
         * [FocusOut] and [ScrollStep] are longer, and nothing waits for those.)
         */
        const val Slow: Int = 350

        /** A focused card while OK is held down: back to its resting size (Google TV, 150ms). */
        const val CardPress: Int = 150

        /** A card gaining focus, and returning to its focused size on OK release (Google TV, 300ms). */
        const val FocusIn: Int = 300

        /**
         * A card settling back after losing focus (Google TV, 500ms). Longer than [Slow] on
         * purpose: it is a tail behind the focus that has already moved on, never a wait.
         */
        const val FocusOut: Int = 500

        /** One D-pad scroll step of a row or page (Google TV, 500ms quintic ease-out). */
        const val ScrollStep: Int = 500

        /** One half-cycle of a loading pulse (a loop, not a transition). */
        const val Pulse: Int = 900
    }

    /**
     * Staggered entrance of a page's sections (the default [FranklinStaggerSpec]): small steps,
     * few items, then everything else is simply there. Dense lists and grids use
     * [FranklinStaggerSpec.Quick] instead.
     */
    object Stagger {
        /** Delay between consecutive items. */
        const val StepMs: Int = 36

        /** Items past this index arrive together with it (8 items at most are staggered). */
        const val MaxIndex: Int = 7

        /** Only items composed this soon after their page appeared animate (not on scroll). */
        const val WindowMs: Long = 350L

        /** How far an arriving item rises. */
        val Rise: Dp = 14.dp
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
     * Swapping one pane for another in place (Settings categories, a list beside its sidebar).
     *
     * The old pane clears fast ([Duration.ExitFast] at most) and the new one fades in over it
     * after a short hold, so the two full panes are blended together for only a few frames; the
     * new pane's sections then supply the visible movement with their staggered entrance
     * ([FranklinStaggerHost]).
     *
     * [direction] is the way the sidebar highlight travelled: `+1` when the new pane belongs to
     * an item further down (the pane glides up into place from [distancePx] below, the old one
     * drifts up and out), `-1` for an item further up (mirrored), `0` for no glide (fade only).
     * Translation and alpha only (layer properties). Use it with `using null`
     * (`paneTransition(dir) using null`) so the swap never animates the container's size.
     */
    fun paneTransition(direction: Int = 0, distancePx: Int = PaneGlidePx): ContentTransform {
        val dir = direction.coerceIn(-1, 1)
        val fadeIn = fadeIn(tween(PaneFadeInMs, Ease.Entrance, delayMillis = PaneFadeInDelayMs))
        val fadeOut = fadeOut(tween(PaneFadeOutMs, Ease.Standard))
        if (dir == 0) return fadeIn togetherWith fadeOut
        val enter = fadeIn + slideInVertically(tween(Duration.Base, Ease.Entrance)) { distancePx * dir }
        val exit = fadeOut + slideOutVertically(tween(Duration.ExitFast, Ease.Standard)) { -(distancePx * 2 / 3) * dir }
        return enter togetherWith exit
    }

    /** Default travel of [paneTransition] (9 dp on the 1080p / 320 dpi box). */
    const val PaneGlidePx: Int = 18
    private const val PaneFadeInMs = 120
    private const val PaneFadeInDelayMs = 30
    private const val PaneFadeOutMs = 90

    // region Compose Navigation transitions (GPU graphicsLayer-only, calibrated for 60Hz Mali-G31)

    /** Top-level peer tab switch enter: directional spatial glide + smooth crossfade (GPU layer only). */
    fun tabEnter(direction: Int = 0): EnterTransition {
        val fade = fadeIn(tween(Duration.Quick, Ease.Standard))
        return if (direction == 0) fade
        else fade + slideInHorizontally(tween(Duration.Base, Ease.Standard)) { (it / 28) * direction }
    }

    /**
     * Top-level peer tab switch exit: the outgoing screen clears in [Duration.ExitFast] (a step
     * faster than [tabEnter], like every exit on this scale), so two full screens are blended
     * for about half as many frames as with a symmetric cross-fade.
     */
    fun tabExit(direction: Int = 0): ExitTransition {
        val fade = fadeOut(tween(Duration.ExitFast, Ease.Standard))
        return if (direction == 0) fade
        else fade + slideOutHorizontally(tween(Duration.ExitFast, Ease.Standard)) { -(it / 36) * direction }
    }

    /** Hierarchical drill-in enter (Apple TV / Google TV style): 280ms zoom-in 0.92->1.0 + fade. */
    fun screenPushEnter(): EnterTransition =
        fadeIn(tween(Duration.Quick, Ease.Standard)) +
            scaleIn(tween(280, Ease.Entrance), initialScale = 0.92f)

    /**
     * Hierarchical drill-in exit: 140ms fast recess fade + scale so incoming detail composites
     * cleanly. Both end together, so the leaving screen is not kept composed while invisible.
     */
    fun screenPushExit(): ExitTransition =
        fadeOut(tween(140, Ease.Standard)) +
            scaleOut(tween(140, Ease.Standard), targetScale = 1.03f)

    /** Hierarchical pop-back enter: smooth 220ms settle back from 1.03->1.0. */
    fun screenPopEnter(): EnterTransition =
        fadeIn(tween(Duration.Quick, Ease.Standard, delayMillis = 20)) +
            scaleIn(tween(Duration.Base, Ease.Entrance), initialScale = 1.03f)

    /**
     * Hierarchical pop-back exit: 160ms shrink 1.0->0.93 + fade matching OS task close. Both end
     * together, so the leaving screen is not kept composed for frames in which it is invisible.
     */
    fun screenPopExit(): ExitTransition =
        fadeOut(tween(Duration.Instant, Ease.Standard)) +
            scaleOut(tween(Duration.Instant, Ease.Fold), targetScale = 0.93f)

    // endregion
}

/**
 * Timing of one staggered entrance ([FranklinStaggerHost] + [franklinEnter]).
 *
 * - [Default]: a page's sections (Settings panes, wizard steps): [FranklinMotion.Stagger] steps,
 *   [FranklinMotion.Duration.Base] each.
 * - [Quick]: dense lists and grids (file rows, tiles) that re-enter often (opening a folder,
 *   re-sorting, switching view): 20 ms steps, 170 ms each, an 8 dp rise, 12 items staggered. The
 *   whole cascade is over in under 400 ms.
 *
 * Items past [maxItems] arrive together with the last staggered one. Items composed later than
 * [windowMillis] after the host appeared (scrolled in, loaded late) do not animate at all.
 */
@Immutable
data class FranklinStaggerSpec(
    val stepMillis: Int = FranklinMotion.Stagger.StepMs,
    val durationMillis: Int = FranklinMotion.Duration.Base,
    val rise: Dp = FranklinMotion.Stagger.Rise,
    val maxItems: Int = FranklinMotion.Stagger.MaxIndex + 1,
    val windowMillis: Long = FranklinMotion.Stagger.WindowMs,
) {
    companion object {
        val Default = FranklinStaggerSpec()

        val Quick = FranklinStaggerSpec(stepMillis = 20, durationMillis = 170, rise = 8.dp, maxItems = 12)
    }
}

/**
 * Hands out stagger slots to the items of one page, in composition order. Created by
 * [FranklinStaggerHost] when the page appears; items composed after the spec's window
 * (scrolled in later, or loaded late) get no slot and are simply drawn.
 */
@Stable
class FranklinStaggerScope internal constructor(
    private val startedAt: Long,
    internal val spec: FranklinStaggerSpec = FranklinStaggerSpec.Default,
) {
    private var next = 0

    /** When the first item claimed its slot: the cascade's time zero. */
    private var cascadeStart = 0L

    /**
     * The delay in ms before the claiming item starts to arrive, or null once the window has
     * passed. Slots stop at the spec's `maxItems`, and the delay counts from the first item's
     * claim, not from when this item was composed: an item composed later in the window (or
     * past the cap) joins the cascade and arrives at the latest together with the last
     * staggered item, with no delay of its own on top.
     */
    internal fun claim(): Int? {
        val now = SystemClock.uptimeMillis()
        if (now - startedAt > spec.windowMillis) return null
        val last = (spec.maxItems - 1).coerceAtLeast(0)
        val slot = min(next, last)
        if (next == 0) cascadeStart = now
        if (next <= last) next++
        return (slot * spec.stepMillis - (now - cascadeStart)).coerceAtLeast(0L).toInt()
    }
}

/** The stagger scope of the page being composed; null where nothing should stagger. */
val LocalFranklinStagger = staticCompositionLocalOf<FranklinStaggerScope?> { null }

/**
 * Starts a staggered entrance for the [franklinEnter] items inside it.
 *
 * - [spec]: [FranklinStaggerSpec.Default] for a page's sections, [FranklinStaggerSpec.Quick] for
 *   dense lists and grids.
 * - [key]: when it changes, the entrance plays again for the items on screen, including items
 *   that stayed composed (same lazy keys after a re-sort). Pass what identifies the content, e.g.
 *   `path to sortKey to viewMode`. Leave it null for a page that enters once.
 *
 * ```
 * FranklinStaggerHost(spec = FranklinStaggerSpec.Quick, key = path to sort) {
 *     LazyColumn { items(files, key = { it.path }) { FileRow(it, Modifier.franklinEnter()) } }
 * }
 * ```
 */
@Composable
fun FranklinStaggerHost(
    spec: FranklinStaggerSpec = FranklinStaggerSpec.Default,
    key: Any? = null,
    content: @Composable () -> Unit,
) {
    val scope = remember(spec, key) { FranklinStaggerScope(SystemClock.uptimeMillis(), spec) }
    CompositionLocalProvider(LocalFranklinStagger provides scope, content = content)
}

/** Children of this (e.g. the rows of a section that arrives as one block) do not stagger. */
@Composable
fun FranklinNoStagger(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFranklinStagger provides null, content = content)
}

/**
 * Staggered arrival of one item inside a [FranklinStaggerHost]: it rises and fades in on the
 * entrance curve, one step after the item before it, with the host's [FranklinStaggerSpec]
 * (step, duration, rise, item cap). [rise] overrides the spec's rise for this item. Outside a
 * host, or once the host's entrance window has passed, this is a no-op.
 *
 * Implemented as a `Modifier.Node` whose [Animatable] is read inside `placeWithLayer` (Draw
 * phase only): zero recomposition and zero relayout per frame. The layer exists only while the
 * item is arriving; at rest the item is placed without one.
 */
fun Modifier.franklinEnter(rise: Dp = Dp.Unspecified): Modifier =
    this then FranklinEnterElement(rise)

private data class FranklinEnterElement(
    val rise: Dp,
) : ModifierNodeElement<FranklinEnterNode>() {
    override fun create() = FranklinEnterNode(rise)

    override fun update(node: FranklinEnterNode) {
        node.rise = rise
    }
}

private class FranklinEnterNode(
    var rise: Dp,
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    /** Non-null only while the item is arriving; null means "at rest, no layer". */
    private var progress: Animatable<Float, AnimationVector1D>? = null
    private var animationJob: Job? = null
    private var scope: FranklinStaggerScope? = null
    private var risePx = 0f

    override fun onAttach() {
        val current = currentValueOf(LocalFranklinStagger)
        scope = current
        start(current)
    }

    /** Claims a slot from [from] and plays the entrance; hidden from the very first placement. */
    private fun start(from: FranklinStaggerScope?) {
        stop()
        val delayMillis = from?.claim() ?: return
        val spec = from.spec
        val animatable = Animatable(0f)
        progress = animatable
        animationJob = coroutineScope.launch {
            animatable.animateTo(
                1f,
                FranklinMotion.entrance(
                    durationMillis = spec.durationMillis,
                    delayMillis = delayMillis,
                ),
            )
            if (progress === animatable) {
                // Back to a plain placement: the placement block reads `progress` and drops the layer.
                progress = null
                if (isAttached) invalidatePlacement()
            }
        }
    }

    /**
     * A detached or reused node must come back at rest: an entrance cut short (the item left the
     * screen, or its lazy slot was reused, mid-fade) would otherwise leave it translucent and
     * shifted for good, since no slot is handed out the second time.
     */
    private fun stop() {
        animationJob?.cancel()
        animationJob = null
        progress = null
    }

    override fun onDetach() {
        stop()
        scope = null
    }

    override fun onReset() {
        stop()
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        // A host whose key changed provides a new scope; the layout node's composition locals
        // changing invalidates this node's measurement, which is where the replay is picked up.
        val current = currentValueOf(LocalFranklinStagger)
        if (current !== scope) {
            scope = current
            start(current)
        }
        val placeable = measurable.measure(constraints)
        if (progress != null) {
            val ownRise = rise
            risePx = (if (ownRise.isSpecified) ownRise else (current?.spec?.rise ?: FranklinMotion.Stagger.Rise)).toPx()
        }
        return layout(placeable.width, placeable.height) {
            // Layer or not is decided here, in the placement block: the end of the entrance only
            // invalidates placement (no remeasure), and that must be enough to drop the layer.
            val animatable = progress
            if (animatable == null) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val p = animatable.value
                    alpha = p
                    translationY = (1f - p) * risePx
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            }
        }
    }
}

/**
 * Focus lift and press response for media cards and tiles, with Google TV's card timings.
 *
 * Executed strictly in `placeWithLayer` (GPU layer transform + shadow elevation + zIndex):
 * - Zero recompositions per frame, zero measure/layout invalidations while animating.
 * - Focus gain: [FranklinMotion.Duration.FocusIn] (300ms) with [FranklinMotion.Ease.FocusIn] up
 *   to [focusedScale] (+ shadow when [focusedElevation] is set).
 * - Focus loss: [FranklinMotion.Duration.FocusOut] (500ms) with [FranklinMotion.Ease.FocusOut]
 *   back to 1.0.
 * - OK / pointer held down: [FranklinMotion.Duration.CardPress] (150ms) with
 *   [FranklinMotion.Ease.Press] to [pressedScale] (1.0: the card sits back down); on release it
 *   returns to the focused size with the focus-gain timing.
 * - Tweens only, so nothing overshoots. Every card animates on its own and each change starts
 *   from the scale the card has at that moment, so while a direction is held the long settle of
 *   the cards left behind never delays the lift of the next one.
 * - At rest (not focused, not pressed, settled) the card is placed without a layer; the layer
 *   exists from the focus / press event until the settle back to 1.0 has finished. A card that
 *   is still settling stays above its resting neighbours and below the focused one.
 *
 * [pressedScale] is the absolute scale while pressed (it is not multiplied by [focusedScale]).
 */
fun Modifier.franklinFocusLift(
    interactionSource: InteractionSource,
    shape: Shape,
    focusedScale: Float = 1.055f,
    pressedScale: Float = 1f,
    focusedElevation: Dp = 0.dp,
): Modifier = this then FranklinFocusLiftElement(
    interactionSource = interactionSource,
    shape = shape,
    focusedScale = focusedScale,
    pressedScale = pressedScale,
    focusedElevation = focusedElevation,
)

private data class FranklinFocusLiftElement(
    val interactionSource: InteractionSource,
    val shape: Shape,
    val focusedScale: Float,
    val pressedScale: Float,
    val focusedElevation: Dp,
) : ModifierNodeElement<FranklinFocusLiftNode>() {
    override fun create() = FranklinFocusLiftNode(
        interactionSource = interactionSource,
        shape = shape,
        focusedScale = focusedScale,
        pressedScale = pressedScale,
        focusedElevation = focusedElevation,
    )

    override fun update(node: FranklinFocusLiftNode) {
        val sourceChanged = node.interactionSource != interactionSource
        node.interactionSource = interactionSource
        node.shape = shape
        node.focusedScale = focusedScale
        node.pressedScale = pressedScale
        node.focusedElevation = focusedElevation
        if (sourceChanged && node.isAttached) node.restartCollection()
    }
}

private class FranklinFocusLiftNode(
    var interactionSource: InteractionSource,
    var shape: Shape,
    var focusedScale: Float,
    var pressedScale: Float,
    var focusedElevation: Dp,
) : Modifier.Node(), LayoutModifierNode {
    private var scale = Animatable(1f)
    private var elevationProgress = Animatable(0f)
    private var collectJob: Job? = null
    private var animJob: Job? = null
    private var isFocused = false
    private var activePresses = 0

    /**
     * Whether the card is placed with a layer. A plain field read in the placement block (the
     * animated values are read only inside the layer block), flipped together with
     * [invalidatePlacement], so an animation frame never relayouts.
     */
    private var layered = false

    override fun onAttach() {
        restartCollection()
    }

    fun restartCollection() {
        collectJob?.cancel()
        // A new source starts unfocused and unpressed: the old one is sent its Unfocus by
        // `focusable` when the source is swapped, and the new one is not sent a Focus.
        isFocused = false
        activePresses = 0
        if (layered) animateToCurrentState()
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> {
                        isFocused = true
                        animateToCurrentState()
                    }
                    is FocusInteraction.Unfocus -> {
                        isFocused = false
                        animateToCurrentState()
                    }
                    is PressInteraction.Press -> {
                        activePresses++
                        animateToCurrentState()
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        activePresses = (activePresses - 1).coerceAtLeast(0)
                        animateToCurrentState()
                    }
                }
            }
        }
    }

    private fun animateToCurrentState() {
        val pressed = activePresses > 0
        val targetScale = when {
            pressed -> pressedScale
            isFocused -> focusedScale
            else -> 1f
        }
        val withElevation = focusedElevation > 0.dp
        val targetElevation = if (isFocused && withElevation) 1f else 0f
        val atRest = targetScale == 1f && targetElevation == 0f
        // Held down, then focused (which is also the release back up), then the settle to rest.
        val duration = when {
            pressed -> FranklinMotion.Duration.CardPress
            isFocused -> FranklinMotion.Duration.FocusIn
            else -> FranklinMotion.Duration.FocusOut
        }
        val easing = when {
            pressed -> FranklinMotion.Ease.Press
            isFocused -> FranklinMotion.Ease.FocusIn
            else -> FranklinMotion.Ease.FocusOut
        }
        animJob?.cancel()
        if (atRest && !layered) {
            invalidatePlacement() // zIndex only (e.g. a 1.0-scale card losing focus)
            return
        }
        // The layer (and the focused zIndex) goes on before the first animated frame.
        layered = true
        invalidatePlacement()
        val scale = scale
        val elevationProgress = elevationProgress
        animJob = coroutineScope.launch {
            val shadow = if (withElevation || elevationProgress.value != 0f) {
                launch { elevationProgress.animateTo(targetElevation, FranklinMotion.tween(duration, easing)) }
            } else {
                null
            }
            scale.animateTo(targetScale, FranklinMotion.tween(duration, easing))
            shadow?.join()
            if (atRest) {
                // Settled back at 1.0 with no shadow: place without a layer again.
                layered = false
                if (isAttached) invalidatePlacement()
            }
        }
    }

    /** Back to rest without animating: a detached or reused card must not come back lifted. */
    private fun resetToRest() {
        collectJob?.cancel()
        animJob?.cancel()
        collectJob = null
        animJob = null
        isFocused = false
        activePresses = 0
        layered = false
        scale = Animatable(1f)
        elevationProgress = Animatable(0f)
    }

    override fun onDetach() {
        resetToRest()
    }

    override fun onReset() {
        resetToRest()
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val elevationPx = focusedElevation.toPx()
        return layout(placeable.width, placeable.height) {
            // Focused on top; a card still settling stays above the ones at rest beside it.
            val zIndex = if (isFocused) 1f else if (layered) 0.5f else 0f
            if (!layered) {
                placeable.place(0, 0, zIndex)
            } else {
                val scale = scale
                val elevationProgress = elevationProgress
                placeable.placeWithLayer(0, 0, zIndex = zIndex) {
                    val s = scale.value
                    val e = elevationProgress.value
                    scaleX = s
                    scaleY = s
                    if (elevationPx > 0f && e > 0.005f) {
                        shadowElevation = e * elevationPx
                        shape = this@FranklinFocusLiftNode.shape
                        ambientShadowColor = Color.Black
                        spotShadowColor = Color.Black
                    } else {
                        shadowElevation = 0f
                    }
                }
            }
        }
    }
}

/**
 * Tactile 100ms press-in dip on D-pad OK / pointer press, executed strictly in `placeWithLayer`
 * (zero recomposition, zero relayout per frame). The layer exists only from the press until the
 * release has settled back to 1.0; at rest the content is placed without one.
 */
fun Modifier.franklinPressDip(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f,
): Modifier = this then FranklinPressDipElement(interactionSource, pressedScale)

private data class FranklinPressDipElement(
    val interactionSource: InteractionSource,
    val pressedScale: Float,
) : ModifierNodeElement<FranklinPressDipNode>() {
    override fun create() = FranklinPressDipNode(interactionSource, pressedScale)

    override fun update(node: FranklinPressDipNode) {
        val sourceChanged = node.interactionSource != interactionSource
        node.interactionSource = interactionSource
        node.pressedScale = pressedScale
        if (sourceChanged && node.isAttached) node.restartCollection()
    }
}

private class FranklinPressDipNode(
    var interactionSource: InteractionSource,
    var pressedScale: Float,
) : Modifier.Node(), LayoutModifierNode {
    private var scale = Animatable(1f)
    private var collectJob: Job? = null
    private var animJob: Job? = null
    private var activePresses = 0

    /** Plain field read in the placement block; see [FranklinFocusLiftNode]. */
    private var layered = false

    override fun onAttach() {
        restartCollection()
    }

    fun restartCollection() {
        collectJob?.cancel()
        activePresses = 0
        if (layered) animateScale(1f)
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        activePresses++
                        animateScale(pressedScale)
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        activePresses = (activePresses - 1).coerceAtLeast(0)
                        if (activePresses == 0) animateScale(1f)
                    }
                }
            }
        }
    }

    private fun animateScale(target: Float) {
        animJob?.cancel()
        if (target == 1f && !layered) return
        layered = true
        invalidatePlacement()
        val scale = scale
        animJob = coroutineScope.launch {
            scale.animateTo(
                targetValue = target,
                animationSpec = FranklinMotion.tween(
                    durationMillis = FranklinMotion.Duration.Press,
                    easing = FranklinMotion.Ease.Snappy,
                ),
            )
            if (target == 1f) {
                layered = false
                if (isAttached) invalidatePlacement()
            }
        }
    }

    private fun resetToRest() {
        collectJob?.cancel()
        animJob?.cancel()
        collectJob = null
        animJob = null
        activePresses = 0
        layered = false
        scale = Animatable(1f)
    }

    override fun onDetach() {
        resetToRest()
    }

    override fun onReset() {
        resetToRest()
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (!layered) {
                placeable.place(0, 0)
            } else {
                val scale = scale
                // scale.value is read strictly inside the layer block, so pressing never
                // invalidates composition or measure/layout: only the layer transform updates.
                placeable.placeWithLayer(0, 0) {
                    val s = scale.value
                    scaleX = s
                    scaleY = s
                }
            }
        }
    }
}

/**
 * False while the system says not to animate (developer option "Animator duration scale" off,
 * or "Remove animations"). Follows the setting live synchronously via snapshot state (no
 * `produceState` / `snapshotFlow` coroutine overhead). Use it to hold looping animations still:
 * one-shot tweens already finish at once by themselves.
 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    return remember(scale) {
        derivedStateOf { (scale?.scaleFactor ?: 1f) > 0f }
    }.value
}
