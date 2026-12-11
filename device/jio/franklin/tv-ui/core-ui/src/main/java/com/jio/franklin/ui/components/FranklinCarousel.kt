package com.jio.franklin.ui.components

import androidx.compose.runtime.remember
import kotlin.math.abs
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.animation.Crossfade
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.delay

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

    internal var requestedPage by mutableIntStateOf(initialPage)
        private set

    /** Current page, always valid for [pageCount] (0 when empty). */
    val activePage: Int
        get() = if (pageCount == 0) 0 else requestedPage.coerceIn(0, pageCount - 1)

    /** Shows the next page. Returns false when there is nothing to page to. */
    fun next(): Boolean = step(+1)

    /** Shows the previous page. Returns false when there is nothing to page to. */
    fun previous(): Boolean = step(-1)

    private fun step(delta: Int): Boolean {
        if (pageCount <= 1) return false
        requestedPage = (activePage + delta + pageCount) % pageCount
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
}

/**
 * Hero carousel (Paper: Home · 01 Main Dashboard hero).
 *
 * Layout (Paper): full-bleed [background]; a bottom-anchored block of [content] over [actions],
 * [FranklinCarouselDefaults.ContentMaxWidth] wide; the page indicator bottom-right. The block grows
 * upward, so a page with more or less text never moves the actions. [contentPadding] is the safe
 * area (use [com.jio.franklin.ui.theme.FranklinLayout] values so nothing sits under the top bar).
 *
 * - [background] and [content] are paged and crossfade on page change.
 * - [actions] and the page indicator are not paged: they stay composed across pages, which keeps
 *   D-pad focus steady. Put the actions in a [FranklinButtonGroup] and give its outer buttons
 *   `Modifier.onDpadHorizontal(left = state::previous)` / `(right = state::next)`.
 * - Auto-advance restarts on every page change, so it never flips right after a key press.
 *   Pass `autoAdvanceMillis = null` to pause it (e.g. while the hero is scrolled away).
 */
@Composable
fun FranklinHeroCarousel(
    state: FranklinCarouselState,
    pageCount: Int,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    autoAdvanceMillis: Long? = FranklinCarouselDefaults.AutoAdvanceMillis,
    background: @Composable (page: Int) -> Unit,
    content: @Composable (page: Int) -> Unit,
    actions: @Composable () -> Unit,
) {
    SideEffect { state.pageCount = pageCount }
    // Clamp with this call's pageCount: state.pageCount only catches up after composition.
    val page = if (pageCount == 0) 0 else state.requestedPage.coerceIn(0, pageCount - 1)

    LaunchedEffect(state, page, pageCount, autoAdvanceMillis) {
        if (autoAdvanceMillis != null && pageCount > 1) {
            delay(autoAdvanceMillis)
            state.next()
        }
    }

    Box(modifier = modifier) {
        HeroBackgroundCrossfade(page = page, background = background)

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
                Crossfade(
                    targetState = page,
                    animationSpec = FranklinMotion.defaultEffects(),
                    label = "FranklinHeroCarouselContent",
                ) { content(it) }
                actions()
            }
            if (pageCount > 1) {
                FranklinPageIndicator(pageCount = pageCount, activePage = page)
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
    val colors = FranklinTheme.colors
    // One animated page position drives every dot (motion.dev-style shared indicator): dot i is
    // "active" by 1 - |position - i|, so as the position travels the old dot shrinks exactly as
    // the new one grows and the row never changes width. The spring keeps the motion's
    // velocity when a new page arrives mid-move, and the position is read only while drawing,
    // so a move costs no recomposition or relayout.
    val position = remember { Animatable(activePage.toFloat()) }
    LaunchedEffect(activePage) {
        position.animateTo(activePage.toFloat(), FranklinMotion.defaultSpatial())
    }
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
        Canvas(
            modifier = Modifier.size(
                width = PageDot * (count - 1) + PageDotActive + PageDotGap * (count - 1),
                height = PageDot,
            )
        ) {
            val dot = PageDot.toPx()
            val active = PageDotActive.toPx()
            val gap = PageDotGap.toPx()
            val pos = position.value
            var x = 0f
            for (i in 0 until count) {
                val t = (1f - abs(pos - i)).coerceIn(0f, 1f)
                val w = dot + (active - dot) * t
                drawRoundRect(
                    color = lerp(dotColor, activeColor, t),
                    topLeft = Offset(x, 0f),
                    size = Size(w, dot),
                    cornerRadius = CornerRadius(dot / 2f),
                )
                x += w + gap
            }
        }
    }
}

private val PageDot = 4.dp
private val PageDotActive = 18.dp
private val PageDotGap = 5.dp

/**
 * Cross-fade between hero backgrounds that may draw beyond the hero's bounds (a full-screen
 * backdrop running on behind the next row).
 *
 * [Crossfade] fades through an offscreen layer the size of its content box, which cuts off
 * anything drawn outside it for the length of the fade (the art below the actions blinks
 * out, then pops back). Here each page's alpha is applied with
 * [CompositingStrategy.ModulateAlpha], i.e. to each draw call with no offscreen buffer, so the
 * whole backdrop fades as one, and the alpha is read in the draw phase only.
 */
@Composable
private fun HeroBackgroundCrossfade(
    page: Int,
    background: @Composable (page: Int) -> Unit,
) {
    val transition = updateTransition(targetState = page, label = "FranklinHeroCarouselBackground")
    val pages = remember { mutableStateListOf(page) }
    // The page arriving is always drawn last (on top), also when it comes back mid-fade.
    if (pages.lastOrNull() != page) {
        pages.remove(page)
        pages.add(page)
    }
    LaunchedEffect(transition.currentState, transition.isRunning) {
        if (!transition.isRunning) pages.retainAll { it == transition.currentState }
    }
    Box {
        pages.forEach { p ->
            key(p) {
                // Only the arriving page fades (in, over the one leaving, which stays fully drawn
                // underneath until it is covered): the two never fade at once, so the page colour
                // never shows through between them, which read as a flash.
                val alpha = transition.animateFloat(
                    transitionSpec = { tween(HeroFadeMillis, easing = FranklinMotion.Ease.Standard) },
                    label = "heroPageAlpha",
                ) { if (it == p) 1f else 0f }
                // A slight settle as it arrives (2 %, on the entrance curve): a layer transform
                // only, no relayout and no re-decode of the artwork.
                val settle = transition.animateFloat(
                    transitionSpec = { tween(HeroSettleMillis, easing = FranklinMotion.Ease.Entrance) },
                    label = "heroPageSettle",
                ) { if (it == p) 1f else HeroSettleFrom }
                Box(
                    modifier = Modifier.graphicsLayer {
                        val arriving = p == transition.targetState
                        this.alpha = if (arriving) alpha.value else 1f
                        val s = if (arriving) settle.value else 1f
                        scaleX = s
                        scaleY = s
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                ) { background(p) }
            }
        }
    }
}

private const val HeroFadeMillis = 450
private const val HeroSettleMillis = 700
private const val HeroSettleFrom = 1.02f
