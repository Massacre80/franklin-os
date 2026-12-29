package com.jio.franklin.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Page state of a [FranklinHeroCarousel].
 *
 * It owns no focus. The host keeps its focusable actions outside the paged content, so a page
 * change never moves or rebuilds the focused node (androidx.tv Carousel re-routes focus into
 * every new slide, which is what made D-pad focus jump). Paging wraps in both directions.
 */
@Stable
class FranklinCarouselState(initialPage: Int = 0) {
    var pageCount by mutableIntStateOf(0)
        internal set

    /**
     * The slot the carousel is on or heading to. Slots are unbounded (…, -1, 0, 1, …) and map to
     * pages modulo [pageCount], so stepping past the last page keeps travelling the same way
     * instead of rewinding across every page.
     */
    internal var targetSlot by mutableIntStateOf(initialPage)
        private set

    /**
     * Where the carousel is, in slots (2.5 = half way from slot 2 to 3). Driven towards
     * [targetSlot] by the carousel; read only in draw / layer blocks (and through derived state
     * that changes when a whole slot is crossed), never per frame in composition.
     */
    internal val position = Animatable(initialPage.toFloat())

    internal fun pageOf(slot: Int, count: Int = pageCount): Int =
        if (count <= 0) 0 else Math.floorMod(slot, count)

    /** Current page, always valid for [pageCount] (0 when empty). */
    val activePage: Int
        get() = pageOf(targetSlot)

    /** Shows the next page. Returns false when there is nothing to page to. */
    fun next(): Boolean = step(+1)

    /** Shows the previous page. Returns false when there is nothing to page to. */
    fun previous(): Boolean = step(-1)

    private fun step(delta: Int): Boolean {
        if (pageCount <= 1) return false
        targetSlot += delta
        return true
    }

    companion object {
        val Saver: Saver<FranklinCarouselState, Int> = Saver(
            save = { it.activePage },
            restore = { FranklinCarouselState(it) },
        )
    }
}

@Composable
fun rememberFranklinCarouselState(): FranklinCarouselState =
    rememberSaveable(saver = FranklinCarouselState.Saver) { FranklinCarouselState() }

object FranklinCarouselDefaults {
    /** Time a page stays up before auto-advancing; restarts on every page change. */
    const val AutoAdvanceMillis = 8_000L

    /** Width of the hero text + actions block (Paper hero block: 440dp). */
    val ContentMaxWidth = 440.dp

    /** Gap between the hero text and the actions (Paper: 10dp column gap). */
    val ContentSpacing = 10.dp

    /** Space under the actions and indicator, inside the hero (Paper hero section: 14dp). */
    val ContentBottomPadding = 14.dp

    /**
     * Stiffness of the page slide. With no bounce this is a critically damped glide: quick off
     * the mark, long soft landing, and a second key press mid-slide carries the speed on.
     */
    const val SlideStiffness = 200f

    /**
     * How much slower than its page a background travels (0.5 = half speed): the art is revealed
     * by its page's edge sweeping across it rather than pushed in as a flat card.
     */
    const val BackgroundParallax = 0.5f

    /**
     * How far the background lags when the hero scrolls away vertically, as a share of the
     * distance scrolled (Apple TV: 1 / 1.5): the art leaves at a third of the page's speed.
     */
    const val ScrollParallax = 1f / 1.5f
}

/**
 * Hero carousel (Paper: Home · 01 Main Dashboard hero).
 *
 * Layout (Paper): full-bleed [background]; a bottom-anchored block of [content] over [actions],
 * [FranklinCarouselDefaults.ContentMaxWidth] wide; the page indicator bottom-right. The block grows
 * upward, so a page with more or less text never moves the actions. [contentPadding] is the safe
 * area (use [com.jio.franklin.ui.theme.FranklinLayout] values so nothing sits under the top bar).
 *
 * Motion (one page position drives everything, read in the draw phase only):
 * - [background] pages slide horizontally on a critically damped spring
 *   ([FranklinCarouselDefaults.SlideStiffness]); each background travels at
 *   [FranklinCarouselDefaults.BackgroundParallax] of its page's speed and is clipped to its page
 *   horizontally, so the two pictures never overlap (no blended full-screen layers). Vertically a
 *   background may still draw past the hero (a backdrop running on behind the next row).
 * - [content] dissolves with the slide: the leaving text is gone by half way, the arriving text
 *   comes in over the second half, each with a small drift along the slide. No size animation.
 * - The page indicator follows the same position and, while auto-advancing, its active capsule
 *   fills as the page's time runs out.
 * - [actions] and the page indicator are not paged: they stay composed across pages, which keeps
 *   D-pad focus steady. Put the actions in a [FranklinButtonGroup] and give its outer buttons
 *   `Modifier.onDpadHorizontal(left = state::previous)` / `(right = state::next)`.
 * - [scrolledAway] (0 = hero fully in view, 1 = scrolled out of its list; read in the layer phase
 *   only) makes the background lag behind the page by [FranklinCarouselDefaults.ScrollParallax]
 *   of the scroll and fade out, so it is gone by the time the hero leaves the viewport. Text and
 *   actions scroll with the page as usual.
 * - Auto-advance restarts on every page change, so it never flips right after a key press.
 *   Pass `autoAdvanceMillis = null` to pause it (e.g. while the hero is scrolled away).
 *
 * Only the pages on screen are composed: one at rest, two during a slide.
 */
@Composable
fun FranklinHeroCarousel(
    state: FranklinCarouselState,
    pageCount: Int,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    autoAdvanceMillis: Long? = FranklinCarouselDefaults.AutoAdvanceMillis,
    scrolledAway: (() -> Float)? = null,
    background: @Composable (page: Int) -> Unit,
    content: @Composable (page: Int) -> Unit,
    actions: @Composable () -> Unit,
) {
    SideEffect { state.pageCount = pageCount }
    // Mapped with this call's pageCount: state.pageCount only catches up after composition.
    val page = state.pageOf(state.targetSlot, pageCount)

    // One long-lived driver: each new target starts from the slide's current speed (read while
    // the previous animation is still running), so repeated presses glide instead of restarting.
    LaunchedEffect(state) {
        snapshotFlow { state.targetSlot }.collect { slot ->
            val velocity = state.position.velocity
            launch(start = CoroutineStart.UNDISPATCHED) {
                state.position.animateTo(slot.toFloat(), HeroSlideSpring, velocity)
            }
        }
    }

    // Auto-advance, and how far through its time the page is (drawn by the indicator). The
    // progress is stepped once a second, not per frame and not per pixel of the fill. Every step
    // repaints the whole screen: a Compose redraw re-records the host view, so the renderer's
    // damage is always 1920x1080 however small the change (measured on franklin: giving the
    // capsule its own layer changed nothing). At one step per pixel Home redrew 3.5 times a
    // second while idle, about 15% of a core; the fill now moves 3-4 px at a time instead.
    val timer = remember { HeroAutoAdvance() }
    LaunchedEffect(state, page, pageCount, autoAdvanceMillis) {
        timer.restart(page)
        if (autoAdvanceMillis != null && pageCount > 1) {
            val stepMillis = HeroFillStepMillis
            val start = SystemClock.uptimeMillis()
            while (true) {
                val elapsed = SystemClock.uptimeMillis() - start
                if (elapsed >= autoAdvanceMillis) break
                timer.progress = elapsed.toFloat() / autoAdvanceMillis
                delay(minOf(stepMillis, autoAdvanceMillis - elapsed))
            }
            timer.progress = 1f
            state.next()
        }
    }

    Box(modifier = modifier) {
        HeroBackgrounds(state = state, pageCount = pageCount, scrolledAway = scrolledAway, background = background)

        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(contentPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                modifier = Modifier.widthIn(max = FranklinCarouselDefaults.ContentMaxWidth),
                verticalArrangement = Arrangement.spacedBy(FranklinCarouselDefaults.ContentSpacing),
            ) {
                HeroContents(state = state, pageCount = pageCount, content = content)
                actions()
            }
            if (pageCount > 1) {
                PageIndicatorPill(
                    pageCount = pageCount,
                    activePage = page,
                    position = { state.position.value },
                    timer = if (autoAdvanceMillis != null) timer else null,
                )
            }
        }
    }
}

/** Critically damped; the threshold is in pages (about half a pixel on a 1080p-wide hero). */
private val HeroSlideSpring = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = FranklinCarouselDefaults.SlideStiffness,
    visibilityThreshold = 0.00025f,
)

/** Auto-advance progress of the active page, and of the page it replaced (for the indicator). */
@Stable
private class HeroAutoAdvance {
    /** 0..1 through the active page's time. Read only while the indicator draws. */
    var progress by mutableFloatStateOf(0f)

    /** The page that was active before, and how full its capsule was when it was left. */
    var previousPage by mutableIntStateOf(-1)
        private set
    var previousProgress by mutableFloatStateOf(0f)
        private set

    private var page = -1

    fun restart(newPage: Int) {
        if (newPage != page) {
            previousPage = page
            previousProgress = progress
            page = newPage
        }
        progress = 0f
    }
}

/**
 * The first and last slot on screen. They change only when the slide crosses a whole slot, so
 * reading them recomposes the caller at the start and end of a slide, not per frame.
 */
@Composable
private fun rememberVisibleSlots(state: FranklinCarouselState): Pair<Int, Int> {
    val first by remember(state) { derivedStateOf { floor(state.position.value).toInt() } }
    val last by remember(state) { derivedStateOf { ceil(state.position.value).toInt() } }
    return first to last
}

/**
 * The paged backgrounds. Each is drawn inside its page's horizontal window (the window moves at
 * the slide's speed, the picture at [FranklinCarouselDefaults.BackgroundParallax] of it). The
 * position is read in the draw phase only: a slide re-records two clip + translate operations per
 * frame into the backgrounds' own layer, with no recomposition, no relayout and no alpha
 * blending. At rest the single page is drawn untouched.
 */
@Composable
private fun HeroBackgrounds(
    state: FranklinCarouselState,
    pageCount: Int,
    scrolledAway: (() -> Float)?,
    background: @Composable (page: Int) -> Unit,
) {
    val (first, last) = rememberVisibleSlots(state)
    Box(
        // Always a layer (identity without [scrolledAway]): a slide then re-records this layer
        // only, not whatever layer encloses the hero (the whole Home page otherwise).
        modifier = Modifier.graphicsLayer {
            if (scrolledAway != null) {
                val away = scrolledAway().coerceIn(0f, 1f)
                translationY = away * size.height * FranklinCarouselDefaults.ScrollParallax
                // Stays bright for the first half of the way out, gone at the end. Modulated, not
                // composited offscreen: an offscreen buffer would cut the art that runs on below.
                alpha = 1f - away * away
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
        },
    ) {
        for (slot in first..last) {
            key(slot) {
                Box(
                    modifier = Modifier.drawWithContent {
                        val offset = slot - state.position.value
                        if (offset == 0f) {
                            drawContent()
                        } else if (abs(offset) < 1f) {
                            val window = offset * size.width
                            // Clipped to the page horizontally only: a backdrop taller than the
                            // hero keeps running on below it.
                            clipRect(
                                left = window,
                                top = -HeroVerticalBleedPx,
                                right = window + size.width,
                                bottom = size.height + HeroVerticalBleedPx,
                            ) {
                                translate(left = window * FranklinCarouselDefaults.BackgroundParallax) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                        }
                    },
                ) { background(state.pageOf(slot, pageCount)) }
            }
        }
    }
}

/**
 * The paged text. Both pages of a slide share the block (bottom-aligned, so the taller one
 * decides its height and the actions underneath never move); the one leaving is gone by the
 * slide's half-way point and the one arriving comes in after it, so the two are never read
 * through each other. The fade layers exist only during a slide.
 */
@Composable
private fun HeroContents(
    state: FranklinCarouselState,
    pageCount: Int,
    content: @Composable (page: Int) -> Unit,
) {
    val (first, last) = rememberVisibleSlots(state)
    val sliding = first != last
    val driftPx = with(LocalDensity.current) { HeroTextDrift.toPx() }
    Box(contentAlignment = Alignment.BottomStart) {
        for (slot in first..last) {
            key(slot) {
                Box(
                    modifier = if (sliding) {
                        Modifier.graphicsLayer {
                            val offset = slot - state.position.value
                            alpha = (1f - abs(offset) * 2f).coerceIn(0f, 1f)
                            translationX = offset * driftPx
                            // Per-draw alpha: no offscreen buffer for a block of text.
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                    } else {
                        Modifier
                    },
                ) { content(state.pageOf(slot, pageCount)) }
            }
        }
    }
}

/**
 * Carousel page indicator: dots on a pill. The pill is the opaque surface with an outline edge,
 * so it reads the same over any artwork; only the dots change. Display-only, never focusable.
 */
@Composable
fun FranklinPageIndicator(
    pageCount: Int,
    activePage: Int,
    modifier: Modifier = Modifier,
) {
    // One animated page position drives every dot. It is read only while drawing, so a move
    // costs no recomposition or relayout.
    val position = remember { Animatable(activePage.toFloat()) }
    LaunchedEffect(activePage) {
        position.animateTo(activePage.toFloat(), FranklinMotion.defaultSpatial())
    }
    PageIndicatorPill(
        pageCount = pageCount,
        activePage = activePage,
        position = { position.value },
        timer = null,
        modifier = modifier,
    )
}

/**
 * The indicator itself. [position] is the page position (any real number; it is wrapped to the
 * dots, so stepping past the last page grows the first dot as the last one shrinks). Dot i is
 * "active" by 1 - (its distance from the position), so the old dot shrinks exactly as the new
 * one grows and the row never changes width.
 *
 * With a [timer] the active capsule is a track that fills as the page's time runs out; the page
 * just left keeps the fill it had while it shrinks back to a dot, so nothing jumps on a page
 * change. Everything is read in the draw phase.
 */
@Composable
private fun PageIndicatorPill(
    pageCount: Int,
    activePage: Int,
    position: () -> Float,
    timer: HeroAutoAdvance?,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val dotColor = colors.onSurfaceMuted
    val activeColor = colors.primary
    val count = pageCount.coerceAtLeast(1)
    Box(
        modifier = modifier
            .semantics { contentDescription = "Page ${activePage + 1} of $pageCount" }
            .clip(CircleShape)
            .background(colors.surface)
            .border(1.dp, colors.outline, CircleShape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Spacer(
            modifier = Modifier
                .size(
                    width = PageDot * (count - 1) + PageDotActive + PageDotGap * (count - 1),
                    height = PageDot,
                )
                .drawWithCache {
                    val dot = PageDot.toPx()
                    val active = PageDotActive.toPx()
                    val gap = PageDotGap.toPx()
                    val cornerRadius = CornerRadius(dot / 2f)
                    onDrawBehind {
                        val pos = position()
                        val wrapped = pos - floor(pos / count) * count // 0 <= wrapped < count
                        var x = 0f
                        for (i in 0 until count) {
                            val around = abs(wrapped - i)
                            val distance = if (count > 1) minOf(around, count - around) else around
                            val t = (1f - distance).coerceIn(0f, 1f)
                            val w = dot + (active - dot) * t
                            val fill = when {
                                timer == null -> 1f
                                i == activePage -> timer.progress
                                i == timer.previousPage -> timer.previousProgress
                                else -> 1f
                            }
                            if (fill < 1f && t > 0f) {
                                // Track, then the elapsed part (never narrower than a dot).
                                drawRoundRect(
                                    color = lerp(dotColor, activeColor, t),
                                    topLeft = Offset(x, 0f),
                                    size = Size(w, dot),
                                    cornerRadius = cornerRadius,
                                    alpha = 1f - PageTrackDim * t,
                                )
                                drawRoundRect(
                                    color = lerp(dotColor, activeColor, t),
                                    topLeft = Offset(x, 0f),
                                    size = Size(dot + (w - dot) * fill.coerceIn(0f, 1f), dot),
                                    cornerRadius = cornerRadius,
                                )
                            } else {
                                drawRoundRect(
                                    color = lerp(dotColor, activeColor, t),
                                    topLeft = Offset(x, 0f),
                                    size = Size(w, dot),
                                    cornerRadius = cornerRadius,
                                )
                            }
                            x += w + gap
                        }
                    }
                },
        )
    }
}

/** How often the active capsule's fill advances while a page waits its turn. */
private const val HeroFillStepMillis = 1_000L

private val PageDot = 4.dp
private val PageDotActive = 18.dp
private val PageDotGap = 5.dp

/** How much the unfilled part of the active capsule is dimmed (it stays a visible track). */
private const val PageTrackDim = 0.62f

/** How far the hero text drifts along the slide while it dissolves. */
private val HeroTextDrift = 24.dp

/** Room above and below the hero in which a background may still draw during a slide. */
private const val HeroVerticalBleedPx = 100_000f
