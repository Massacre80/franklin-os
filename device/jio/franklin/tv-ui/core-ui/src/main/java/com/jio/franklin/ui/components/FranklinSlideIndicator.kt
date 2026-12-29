package com.jio.franklin.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.FranklinMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 2D sliding highlight (`layoutId`-style) shared by the items of one container: a vertical sidebar
 * (`LazyColumn` or scrolling `Column`), a horizontal row (top bar tabs, [FranklinButtonGroup],
 * [FranklinFilterRow], a `LazyRow` of app tiles) or a 2D grid (`LazyVerticalGrid`).
 *
 * Instead of each item fading or snapping its own background in and out, the host draws the
 * resting item surfaces and two highlights that glide in 2D (position, size, corners) from item
 * to item:
 * - the **selection** highlight, on the item that is selected (open tab, chosen filter);
 * - the **focus** highlight, on the item that has D-pad focus. It appears in place when focus
 *   enters the host, glides between siblings with [FranklinMotion.pillSpring] (keeping its speed
 *   when the next key press arrives mid-glide), and fades when focus leaves.
 *
 * ### One pattern for every container
 * ```
 * val indicator = rememberFranklinSlideIndicator(selectedColor = colors.surfaceContainerHigh)
 * CompositionLocalProvider(LocalFranklinSlideIndicator provides indicator) {
 *     LazyColumn(                                  // or LazyRow / LazyVerticalGrid / Row / Column
 *         modifier = Modifier
 *             .clipToBounds()                      // only if items can be partly scrolled out
 *             .franklinSlideIndicatorHost(indicator),
 *     ) {
 *         items(rows, key = { it.id }) { row ->
 *             Surface(                             // the item draws NO container of its own
 *                 modifier = Modifier.franklinSlideItem(
 *                     selected = row.id == selectedId,
 *                     focused = focused,
 *                     restingColor = Color.Transparent,
 *                     focusColor = colors.primary,
 *                     topStart = 13.dp,
 *                 ),
 *                 ...
 *             )
 *         }
 *     }
 * }
 * ```
 * - Lazy lists and grids: put the host on the list's own `modifier` (as above).
 * - `Modifier.verticalScroll` / `horizontalScroll`: either side of the scroll modifier works; put
 *   the host AFTER it (`.horizontalScroll(s).franklinSlideIndicatorHost(i)`) so the highlights are
 *   clipped and scrolled with the content for free.
 * - The highlight is anchored to its item's live position, so it stays glued to the item while
 *   the container scrolls (also mid-glide and while fading out).
 *
 * ### Cost
 * Nothing here is read in composition: item geometry is plain (non-snapshot) data written from
 * layout callbacks, and every animated value is read only while the host draws. A glide or a
 * scroll therefore costs no recomposition and no relayout, and drawing allocates nothing.
 */
@Stable
class FranklinSlideIndicatorState internal constructor(
    internal val selectedColor: Color,
    internal val selectedBorder: Color?,
    internal val focusScale: Float = 1.0f,
) {
    private var hostCoords: LayoutCoordinates? = null

    /** Registered items in registration order. Plain list: iterated by index while drawing. */
    private val entries = ArrayList<SlideEntry>()

    /** The item that has focus. Read only by the driver coroutine ([run]). */
    private var focusedEntry by mutableStateOf<SlideEntry?>(null)

    /**
     * Bumped when a highlight may need a new target: an item was added or removed, changed what
     * it is (selected, corners, focus colour), or got its first measured bounds. Read only by the
     * driver coroutine, never in composition.
     */
    private val targetsVersion = mutableIntStateOf(0)

    /** Bumped when the host must redraw without an animation running. Read only while drawing. */
    private val drawTick = mutableIntStateOf(0)

    // The bumps below are write-only (plain counters feed the states): they run inside layout
    // callbacks, where reading a state would subscribe that layout pass to it.
    private var targetsCount = 0
    private var drawCount = 0

    private fun retarget() {
        targetsVersion.intValue = ++targetsCount
    }

    private fun redraw() {
        drawTick.intValue = ++drawCount
    }

    private val invalidate: () -> Unit = { redraw() }
    private val selection = SlideLayer(invalidate)
    private val focus = SlideLayer(invalidate)

    private val path = Path()
    private val radii = FloatArray(8)
    private var strokePx = -1f
    private var stroke = Stroke(width = 1f)

    // region registration (composition apply phase)

    internal fun update(entry: SlideEntry, item: SlideItem, focused: Boolean) {
        if (!entry.registered) {
            entry.registered = true
            entries.add(entry)
            retarget()
            redraw()
        }
        if (entry.item != item) {
            entry.item = item
            retarget()
            redraw()
        }
        if (focused) {
            focusedEntry = entry
        } else if (focusedEntry === entry) {
            focusedEntry = null
        }
    }

    internal fun remove(entry: SlideEntry) {
        if (!entry.registered) return
        entry.registered = false
        entry.coords = null
        entries.remove(entry)
        // Its last bounds stay in the entry: a highlight still fading on it keeps its place.
        if (focusedEntry === entry) focusedEntry = null
        retarget()
        redraw()
    }

    // endregion

    // region geometry (layout phase; plain writes plus one draw invalidation)

    internal fun onHostPlaced(coords: LayoutCoordinates) {
        hostCoords = coords
        for (i in entries.indices) measure(entries[i])
    }

    internal fun onHostDetached() {
        hostCoords = null
    }

    internal fun onItemPositioned(entry: SlideEntry, coords: LayoutCoordinates) {
        entry.coords = coords
        measure(entry)
    }

    private fun measure(entry: SlideEntry) {
        val host = hostCoords ?: return
        val coords = entry.coords ?: return
        if (!host.isAttached || !coords.isAttached) return
        val position = try {
            host.localPositionOf(coords, Offset.Zero)
        } catch (_: IllegalStateException) {
            return
        } catch (_: IllegalArgumentException) {
            return // not in the host's hierarchy (e.g. an item shown in another window)
        }
        val width = coords.size.width.toFloat()
        val height = coords.size.height.toFloat()
        val first = !entry.hasRect
        if (!first && position.x == entry.left && position.y == entry.top &&
            width == entry.width && height == entry.height
        ) {
            return
        }
        entry.left = position.x
        entry.top = position.y
        entry.width = width
        entry.height = height
        entry.hasRect = true
        redraw()
        if (first) retarget()
    }

    // endregion

    // region driver (one coroutine per state, started by rememberFranklinSlideIndicator)

    private fun selectionTarget(): SlideTarget? {
        targetsVersion.intValue // subscribe
        var found: SlideEntry? = null
        for (i in entries.indices) {
            val entry = entries[i]
            if (entry.item?.selected == true) {
                if (found != null) return null // several selected: each is drawn in place
                found = entry
            }
        }
        val item = found?.item ?: return null
        if (!found.hasRect) return null
        return SlideTarget(found, item.corners, Color.Unspecified)
    }

    private fun focusTarget(): SlideTarget? {
        targetsVersion.intValue // subscribe
        val entry = focusedEntry ?: return null
        val item = entry.item ?: return null
        if (!entry.hasRect) return null
        return SlideTarget(entry, item.corners, item.focusColor)
    }

    /**
     * Follows the selected and the focused item for as long as the state is in composition. The
     * targets are observed with [snapshotFlow] (outside composition), so retargeting a highlight
     * never recomposes the screen that owns the host.
     */
    internal suspend fun run() = coroutineScope {
        launch {
            snapshotFlow { selectionTarget() }.collect { target ->
                if (target == null) {
                    selection.hide(this, delayMillis = 0L)
                } else {
                    // The selection is part of the resting screen: the first time it is simply
                    // there (the host draws it in place until then), afterwards it glides.
                    selection.moveTo(this, target, appearAtOnce = true)
                }
            }
        }
        launch {
            snapshotFlow { focusTarget() }.collect { target ->
                if (target == null) {
                    // Focus hopping between two siblings can pass through "nothing focused" for a
                    // frame or two (the next item reports its focus one composition later, or is
                    // only composed then in a lazy list). Wait before fading so that hop glides.
                    focus.hide(this, delayMillis = UnfocusDebounceMillis)
                } else {
                    focus.moveTo(this, target, appearAtOnce = false)
                }
            }
        }
    }

    // endregion

    // region drawing (draw phase only; allocation-free)

    internal fun draw(scope: DrawScope) = with(scope) {
        drawTick.intValue // subscribe: geometry and item changes that no animation announces
        val px = 1.dp.toPx()
        if (px != strokePx) {
            strokePx = px
            stroke = Stroke(width = px)
        }
        var selectedCount = 0
        for (i in entries.indices) {
            if (entries[i].item?.selected == true) selectedCount++
        }
        // Until the selection highlight has been placed once (the frames before its coroutine
        // runs), while several items are selected, and while the highlight is still on an item
        // that has left the host (the selected item scrolled out of a lazy list and is back,
        // before the coroutine has moved the highlight onto it), selected items are drawn in place.
        val selectedInPlace = selectedCount > 1 || !selection.placed || selection.anchor?.registered == false
        val selectedBorder = selectedBorder
        for (i in entries.indices) {
            val entry = entries[i]
            val item = entry.item ?: continue
            if (!entry.hasRect) continue
            val c = item.corners
            val gradientEnd = item.restingGradientEnd
            if (gradientEnd != null) {
                val brush = entry.restingBrush(item.resting, gradientEnd)
                shape(entry.left, entry.top, entry.width, entry.height, c.topStart, c.topEnd, c.bottomEnd, c.bottomStart, Color.Unspecified, brush, 1f, Fill)
            } else if (item.resting.alpha > 0f) {
                shape(entry.left, entry.top, entry.width, entry.height, c.topStart, c.topEnd, c.bottomEnd, c.bottomStart, item.resting, null, 1f, Fill)
            }
            val border = item.restingBorder
            if (border != null && border.alpha > 0f) {
                outline(entry.left, entry.top, entry.width, entry.height, c, border, 1f)
            }
            if (selectedInPlace && item.selected) {
                shape(entry.left, entry.top, entry.width, entry.height, c.topStart, c.topEnd, c.bottomEnd, c.bottomStart, selectedColor, null, 1f, Fill)
                if (selectedBorder != null) outline(entry.left, entry.top, entry.width, entry.height, c, selectedBorder, 1f)
            }
        }
        if (selection.resolve(scale = 1f)) {
            val l = selection
            shape(l.outLeft, l.outTop, l.outWidth, l.outHeight, l.outC0, l.outC1, l.outC2, l.outC3, selectedColor, null, l.outAlpha, Fill)
            if (selectedBorder != null) {
                val inset = stroke.width / 2f
                shape(
                    l.outLeft + inset, l.outTop + inset, l.outWidth - 2 * inset, l.outHeight - 2 * inset,
                    l.outC0 - inset, l.outC1 - inset, l.outC2 - inset, l.outC3 - inset,
                    selectedBorder, null, l.outAlpha, stroke,
                )
            }
        }
        if (focus.resolve(scale = focusScale)) {
            val l = focus
            shape(l.outLeft, l.outTop, l.outWidth, l.outHeight, l.outC0, l.outC1, l.outC2, l.outC3, l.tint, null, l.outAlpha, Fill)
        }
    }

    private fun DrawScope.outline(left: Float, top: Float, width: Float, height: Float, c: SlideCorners, color: Color, alpha: Float) {
        val inset = stroke.width / 2f
        shape(
            left + inset, top + inset, width - 2 * inset, height - 2 * inset,
            c.topStart - inset, c.topEnd - inset, c.bottomEnd - inset, c.bottomStart - inset,
            color, null, alpha, stroke,
        )
    }

    /**
     * One rounded rectangle, filled with [color] or (when given) [brush], whose coordinates run
     * from the shape's own top-left. Equal corners take the `drawRoundRect` fast path; unequal
     * ones (connected-button ends) go through one reused [Path]. No allocation either way.
     */
    private fun DrawScope.shape(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        color: Color,
        brush: Brush?,
        alpha: Float,
        style: DrawStyle,
    ) {
        if (width <= 0f || height <= 0f || alpha <= 0f) return
        val c0 = topStart.coerceAtLeast(0f)
        val c1 = topEnd.coerceAtLeast(0f)
        val c2 = bottomEnd.coerceAtLeast(0f)
        val c3 = bottomStart.coerceAtLeast(0f)
        if (c0 == c1 && c1 == c2 && c2 == c3) {
            if (brush != null) {
                translate(left, top) {
                    drawRoundRect(brush, Offset.Zero, Size(width, height), CornerRadius(c0), alpha, style)
                }
            } else {
                drawRoundRect(color, Offset(left, top), Size(width, height), CornerRadius(c0), style, alpha)
            }
            return
        }
        radii[0] = c0; radii[1] = c0
        radii[2] = c1; radii[3] = c1
        radii[4] = c2; radii[5] = c2
        radii[6] = c3; radii[7] = c3
        path.rewind()
        if (brush != null) {
            path.asAndroidPath().addRoundRect(0f, 0f, width, height, radii, android.graphics.Path.Direction.CW)
            translate(left, top) { drawPath(path, brush, alpha, style) }
        } else {
            path.asAndroidPath().addRoundRect(left, top, left + width, top + height, radii, android.graphics.Path.Direction.CW)
            drawPath(path, color, alpha, style)
        }
    }

    // endregion

    private companion object {
        /** About two 60 Hz frames: longer than a sibling focus hop, too short to notice on exit. */
        const val UnfocusDebounceMillis = 36L
    }
}

/** Corner radii of an item (px), so the highlight takes the shape of the item it sits on. */
@Immutable
internal data class SlideCorners(
    val topStart: Float,
    val topEnd: Float,
    val bottomEnd: Float,
    val bottomStart: Float,
)

@Immutable
internal data class SlideItem(
    val selected: Boolean,
    val corners: SlideCorners,
    val resting: Color,
    val focusColor: Color,
    val restingGradientEnd: Color? = null,
    val restingBorder: Color? = null,
)

/** Where a highlight should be: on [entry], with its [corners] and (focus only) its [tint]. */
internal data class SlideTarget(val entry: SlideEntry, val corners: SlideCorners, val tint: Color)

/**
 * One registered item: what it is ([item]) and where it was last laid out, relative to the host.
 * Plain fields on purpose: they are written during layout and read during draw, and must never
 * invalidate composition.
 */
internal class SlideEntry {
    var registered = false
    var item: SlideItem? = null
    var coords: LayoutCoordinates? = null
    var hasRect = false
    var left = 0f
    var top = 0f
    var width = 0f
    var height = 0f

    private var brush: Brush? = null
    private var brushWidth = 0f
    private var brushHeight = 0f
    private var brushStart = Color.Unspecified
    private var brushEnd = Color.Unspecified

    /**
     * The 135° resting gradient, in the item's own coordinates (so scrolling never rebuilds it):
     * created again only when the item's size or colours change.
     */
    fun restingBrush(start: Color, end: Color): Brush {
        val cached = brush
        if (cached != null && brushWidth == width && brushHeight == height && brushStart == start && brushEnd == end) {
            return cached
        }
        val created = Brush.linearGradient(
            colors = listOf(start, end),
            start = Offset.Zero,
            end = Offset(width, height),
        )
        brush = created
        brushWidth = width
        brushHeight = height
        brushStart = start
        brushEnd = end
        return created
    }
}

/**
 * One highlight. It is drawn at its [anchor] item's live bounds plus an animated offset that
 * springs to zero, so:
 * - at rest it is exactly the item's bounds, also while the container scrolls or the item resizes;
 * - retargeting swaps the anchor and re-expresses the current on-screen bounds as an offset from
 *   the new item in the same call, so nothing jumps, whatever was scrolled in between;
 * - a fade-out stays on the item it is leaving.
 *
 * Retargeting never suspends: the offsets are fresh [Animatable]s (swapped, not snapped), started
 * with the speed the old ones had, which is what keeps a glide continuous when the next key press
 * arrives mid-flight.
 */
internal class SlideLayer(private val invalidate: () -> Unit) {
    var anchor: SlideEntry? = null
        private set

    /** True once the layer has been put on an item (see `selectedInPlace` in the state's draw). */
    var placed = false
        private set

    private var dx = Animatable(0f)
    private var dy = Animatable(0f)
    private var dw = Animatable(0f)
    private var dh = Animatable(0f)
    private var cornerProgress = Animatable(1f)
    private val fromCorners = FloatArray(4)
    private val toCorners = FloatArray(4)
    private val alpha = Animatable(0f)
    private val color = androidx.compose.animation.Animatable(Color.Transparent)
    private var glideJob: Job? = null
    private var fadeJob: Job? = null
    private var colorJob: Job? = null

    // Output of [resolve], read by the state's draw (fields instead of a result object).
    var outLeft = 0f; private set
    var outTop = 0f; private set
    var outWidth = 0f; private set
    var outHeight = 0f; private set
    var outC0 = 0f; private set
    var outC1 = 0f; private set
    var outC2 = 0f; private set
    var outC3 = 0f; private set
    var outAlpha = 0f; private set
    val tint: Color get() = color.value

    private fun corner(index: Int, progress: Float): Float =
        fromCorners[index] + (toCorners[index] - fromCorners[index]) * progress

    fun moveTo(scope: CoroutineScope, target: SlideTarget, appearAtOnce: Boolean) {
        val entry = target.entry
        val old = anchor
        // The item this resting highlight was on has left the host (scrolled out of a lazy list):
        // it is put back on the item that is there now, with no glide from the stale bounds and
        // no fade. A selection that moves between items still on screen glides as before.
        val returning = appearAtOnce && old != null && !old.registered
        val visible = old != null && !returning && alpha.value > HiddenAlpha
        val shape = target.corners

        if (!visible) {
            // Entering the host: appear on the item, don't fly in from where it was last.
            glideJob?.cancel()
            anchor = entry
            dx = Animatable(0f)
            dy = Animatable(0f)
            dw = Animatable(0f)
            dh = Animatable(0f)
            cornerProgress = Animatable(1f)
            setCorners(toCorners, shape)
            invalidate()
        } else if (old !== entry) {
            // Glide: keep the bounds and speed it has on screen right now, relative to the new item.
            val startX = Animatable(old.left + dx.value - entry.left)
            val startY = Animatable(old.top + dy.value - entry.top)
            val startW = Animatable(old.width + dw.value - entry.width)
            val startH = Animatable(old.height + dh.value - entry.height)
            val vx = dx.velocity
            val vy = dy.velocity
            val vw = dw.velocity
            val vh = dh.velocity
            val progress = cornerProgress.value
            for (i in 0 until 4) fromCorners[i] = corner(i, progress)
            setCorners(toCorners, shape)
            val corners = Animatable(0f)
            glideJob?.cancel()
            anchor = entry
            dx = startX
            dy = startY
            dw = startW
            dh = startH
            cornerProgress = corners
            invalidate()
            // Undispatched: each spring registers for the very next frame, not the one after.
            glideJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                launch(start = CoroutineStart.UNDISPATCHED) { startX.animateTo(0f, FranklinMotion.pillSpring(), vx) }
                launch(start = CoroutineStart.UNDISPATCHED) { startY.animateTo(0f, FranklinMotion.pillSpring(), vy) }
                launch(start = CoroutineStart.UNDISPATCHED) { startW.animateTo(0f, FranklinMotion.pillSpring(), vw) }
                launch(start = CoroutineStart.UNDISPATCHED) { startH.animateTo(0f, FranklinMotion.pillSpring(), vh) }
                launch(start = CoroutineStart.UNDISPATCHED) { corners.animateTo(1f, FranklinMotion.pillSpring()) }
            }
        } else if (!sameCorners(shape)) {
            // Same item, new shape (e.g. its position in a connected group changed).
            val progress = cornerProgress.value
            for (i in 0 until 4) fromCorners[i] = corner(i, progress)
            setCorners(toCorners, shape)
            val corners = Animatable(0f)
            cornerProgress = corners
            invalidate()
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                corners.animateTo(1f, FranklinMotion.pillSpring())
            }
        }

        val tint = target.tint
        if (tint != Color.Unspecified && tint != color.targetValue) {
            colorJob?.cancel()
            colorJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                if (visible) color.animateTo(tint, FranklinMotion.fastEffects()) else color.snapTo(tint)
            }
        }

        val snapIn = appearAtOnce && (!placed || returning)
        placed = true
        fadeJob?.cancel()
        if (snapIn || alpha.targetValue != 1f || alpha.value != 1f) {
            fadeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                if (snapIn) alpha.snapTo(1f) else alpha.animateTo(1f, FranklinMotion.fastEffects())
            }
        }
    }

    fun hide(scope: CoroutineScope, delayMillis: Long) {
        if (anchor == null) return
        fadeJob?.cancel()
        fadeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (delayMillis > 0L) delay(delayMillis)
            alpha.animateTo(0f, FranklinMotion.fastEffects())
        }
    }

    private fun setCorners(into: FloatArray, shape: SlideCorners) {
        into[0] = shape.topStart
        into[1] = shape.topEnd
        into[2] = shape.bottomEnd
        into[3] = shape.bottomStart
    }

    private fun sameCorners(shape: SlideCorners): Boolean =
        toCorners[0] == shape.topStart && toCorners[1] == shape.topEnd &&
            toCorners[2] == shape.bottomEnd && toCorners[3] == shape.bottomStart

    /**
     * Reads the animated values (draw phase) into the `out*` fields. Returns false when there is
     * nothing to draw. [scale] grows the highlight from its centre as it fades in.
     */
    fun resolve(scale: Float): Boolean {
        val entry = anchor ?: return false
        val a = alpha.value.coerceIn(0f, 1f)
        if (a <= 0f || !entry.hasRect) return false
        var width = entry.width + dw.value
        var height = entry.height + dh.value
        if (width <= 0f || height <= 0f) return false
        var left = entry.left + dx.value
        var top = entry.top + dy.value
        if (scale != 1f) {
            val s = 1f + (scale - 1f) * a
            val growX = width * (s - 1f) * 0.5f
            val growY = height * (s - 1f) * 0.5f
            left -= growX
            top -= growY
            width += 2 * growX
            height += 2 * growY
        }
        val progress = cornerProgress.value
        outLeft = left
        outTop = top
        outWidth = width
        outHeight = height
        outC0 = corner(0, progress)
        outC1 = corner(1, progress)
        outC2 = corner(2, progress)
        outC3 = corner(3, progress)
        outAlpha = a
        return true
    }

    private companion object {
        /** At or under this the highlight counts as gone: the next target appears in place. */
        const val HiddenAlpha = 0.02f
    }
}

/**
 * State for one sliding-highlight container (see [FranklinSlideIndicatorState] for the pattern).
 * [selectedColor] (and optional [selectedBorder]) style the selection highlight; each item gives
 * its own focus colour. [focusScale] optionally grows the focus highlight from its centre (keep
 * the default 1.0 so the highlight sits flush on the item; anything larger draws under the
 * neighbouring items).
 *
 * Calling this does not subscribe the caller to anything: focus moves, glides and scrolling never
 * recompose the screen that owns the host.
 */
@Composable
fun rememberFranklinSlideIndicator(
    selectedColor: Color,
    selectedBorder: Color? = null,
    focusScale: Float = 1.0f,
): FranklinSlideIndicatorState {
    val state = remember(selectedColor, selectedBorder, focusScale) {
        FranklinSlideIndicatorState(selectedColor, selectedBorder, focusScale)
    }
    LaunchedEffect(state) { state.run() }
    return state
}

/**
 * Put on the container that holds the items (the lazy list / grid's own modifier, or a `Row` /
 * `Column`); the highlights are drawn behind its children. Add `Modifier.clipToBounds()` before it
 * when items can be partly scrolled out of the container.
 */
fun Modifier.franklinSlideIndicatorHost(state: FranklinSlideIndicatorState): Modifier =
    this then SlideHostElement(state)

private data class SlideHostElement(val state: FranklinSlideIndicatorState) : ModifierNodeElement<SlideHostNode>() {
    override fun create() = SlideHostNode(state)

    override fun update(node: SlideHostNode) {
        if (node.state !== state) {
            node.state.onHostDetached()
            node.state = state
            node.coords?.let(state::onHostPlaced)
            node.invalidateDraw()
        }
    }
}

private class SlideHostNode(var state: FranklinSlideIndicatorState) :
    Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode {
    var coords: LayoutCoordinates? = null

    override fun onPlaced(coordinates: LayoutCoordinates) {
        coords = coordinates
        state.onHostPlaced(coordinates)
    }

    override fun onDetach() {
        coords = null
        state.onHostDetached()
    }

    override fun ContentDrawScope.draw() {
        state.draw(this)
        drawContent()
    }
}

private data class SlideItemElement(
    val state: FranklinSlideIndicatorState,
    val entry: SlideEntry,
) : ModifierNodeElement<SlideItemNode>() {
    override fun create() = SlideItemNode(state, entry)

    override fun update(node: SlideItemNode) {
        node.state = state
        node.entry = entry
        // A new entry (the item moved to another container state) has no bounds yet and may not
        // be positioned again soon: hand it the ones this node already has.
        node.coords?.let { state.onItemPositioned(entry, it) }
    }
}

/**
 * Reports the item's bounds to the state. Global-position callbacks (not `onPlaced`) because a
 * `Modifier.verticalScroll` / `horizontalScroll` parent moves its content as one layer without
 * placing the items again, and the host may sit outside that scroll.
 */
private class SlideItemNode(
    var state: FranklinSlideIndicatorState,
    var entry: SlideEntry,
) : Modifier.Node(), GlobalPositionAwareModifierNode {
    var coords: LayoutCoordinates? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        coords = coordinates
        state.onItemPositioned(entry, coordinates)
    }

    override fun onDetach() {
        coords = null
    }
}

/**
 * Registers an item of a sliding-highlight container. The item must draw no container of its own:
 * the host draws [restingColor] (or a 135° gradient to [restingGradientEnd]) + optional
 * [restingBorder] behind it, the selection highlight when [selected], and the [focusColor]
 * highlight while [focused]. Corners are the item's own shape.
 */
@Composable
fun Modifier.franklinSlideItem(
    state: FranklinSlideIndicatorState,
    selected: Boolean,
    focused: Boolean,
    restingColor: Color,
    focusColor: Color,
    topStart: Dp,
    topEnd: Dp = topStart,
    bottomEnd: Dp = topEnd,
    bottomStart: Dp = topStart,
    restingGradientEnd: Color? = null,
    restingBorder: Color? = null,
): Modifier {
    val entry = remember(state) { SlideEntry() }
    val density = LocalDensity.current
    val item = with(density) {
        SlideItem(
            selected = selected,
            corners = SlideCorners(topStart.toPx(), topEnd.toPx(), bottomEnd.toPx(), bottomStart.toPx()),
            resting = restingColor,
            focusColor = focusColor,
            restingGradientEnd = restingGradientEnd,
            restingBorder = restingBorder,
        )
    }
    SideEffect { state.update(entry, item, focused) }
    DisposableEffect(state, entry) { onDispose { state.remove(entry) } }
    return this then SlideItemElement(state, entry)
}

/**
 * Same as the overload above for the container provided through [LocalFranklinSlideIndicator];
 * does nothing when the item is not inside one (the item then draws its own background).
 */
@Composable
fun Modifier.franklinSlideItem(
    selected: Boolean,
    focused: Boolean,
    restingColor: Color,
    focusColor: Color,
    topStart: Dp,
    topEnd: Dp = topStart,
    bottomEnd: Dp = topEnd,
    bottomStart: Dp = topStart,
    restingGradientEnd: Color? = null,
    restingBorder: Color? = null,
): Modifier {
    val state = LocalFranklinSlideIndicator.current ?: return this
    return franklinSlideItem(
        state = state,
        selected = selected,
        focused = focused,
        restingColor = restingColor,
        focusColor = focusColor,
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        restingGradientEnd = restingGradientEnd,
        restingBorder = restingBorder,
    )
}

/**
 * The sliding-highlight container an item sits in. Provided by [FranklinButtonGroup] /
 * [FranklinFilterRow], or by a screen around its own host (see [FranklinSlideIndicatorState]).
 */
val LocalFranklinSlideIndicator = staticCompositionLocalOf<FranklinSlideIndicatorState?> { null }
