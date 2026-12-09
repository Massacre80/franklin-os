package com.jio.franklin.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.jio.franklin.ui.motion.FranklinMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Sliding highlight shared by a row of items: the top bar's tabs and every [FranklinButtonGroup].
 *
 * Instead of each item fading its own background in and out, the host draws two highlights
 * that glide from item to item (the web build's shared indicator):
 * - the **selection** highlight, on the item that is selected (the open tab, the chosen filter);
 * - the **focus** highlight (white), on the item that has D-pad focus. It appears in place when
 *   focus enters the row, slides while focus moves along it, and fades when focus leaves.
 *
 * Position, width and corners are [Animatable]s read only inside the host's draw block, so a
 * slide is draw-phase work: no recomposition and no relayout per frame (Compose animation
 * performance guide: defer animated reads to draw). The glide is [FranklinMotion.pillSpring]
 * (the motion scale's one spring: a pill travelling between options), so a new target mid-slide
 * carries on from the current velocity instead of restarting; colour and alpha are tweens.
 *
 * Use: [rememberFranklinSlideIndicator] + [franklinSlideIndicatorHost] on the row, and
 * [franklinSlideItem] on each item, which then draws no container of its own.
 */
@Stable
class FranklinSlideIndicatorState internal constructor(
    internal val selectedColor: Color,
    internal val selectedBorder: Color?,
) {
    internal var hostCoords: LayoutCoordinates? = null
    internal val itemCoords = HashMap<Any, LayoutCoordinates>()
    internal val rects = mutableStateMapOf<Any, Rect>()
    internal val items = mutableStateMapOf<Any, SlideItem>()
    internal var focusedKey by mutableStateOf<Any?>(null)
    internal val selection = SlideLayer()
    internal val focus = SlideLayer()
    private val path = Path()

    internal fun measure(key: Any) {
        val host = hostCoords ?: return
        val coords = itemCoords[key] ?: return
        if (!host.isAttached || !coords.isAttached) return
        val rect = runCatching { Rect(host.localPositionOf(coords, Offset.Zero), coords.size.toSize()) }
            .getOrNull() ?: return
        if (rects[key] != rect) rects[key] = rect
    }

    internal fun measureAll() = itemCoords.keys.toList().forEach(::measure)

    internal fun remove(key: Any) {
        itemCoords.remove(key)
        rects.remove(key)
        items.remove(key)
        if (focusedKey == key) focusedKey = null
    }

    internal fun draw(scope: DrawScope) = with(scope) {
        val selectedCount = items.values.count { it.selected }
        val stroke = Stroke(width = 1.dp.toPx())
        items.forEach { (key, item) ->
            val rect = rects[key] ?: return@forEach
            if (item.resting.alpha > 0f) fill(rect, item.corners, item.resting)
            // Several selected at once (multi-select filters): no single highlight to slide,
            // so each selected item is drawn in place.
            if (selectedCount > 1 && item.selected) {
                fill(rect, item.corners, selectedColor)
                selectedBorder?.let { outline(rect, item.corners, it, stroke) }
            }
        }
        selection.drawIfVisible { rect, corners, _, alpha ->
            fill(rect, corners, selectedColor.copy(alpha = selectedColor.alpha * alpha))
            selectedBorder?.let { outline(rect, corners, it.copy(alpha = it.alpha * alpha), stroke) }
        }
        focus.drawIfVisible { rect, corners, color, alpha ->
            fill(rect, corners, color.copy(alpha = color.alpha * alpha))
        }
    }

    private fun DrawScope.fill(rect: Rect, corners: SlideCorners, color: Color) {
        path.reset()
        path.addRoundRect(corners.roundRect(rect))
        drawPath(path, color)
    }

    private fun DrawScope.outline(rect: Rect, corners: SlideCorners, color: Color, stroke: Stroke) {
        val inset = stroke.width / 2f
        path.reset()
        path.addRoundRect(corners.roundRect(rect.deflate(inset)))
        drawPath(path, color, style = stroke)
    }
}

/** Corner radii of an item (px), so the highlight takes the shape of the item it sits on. */
@Immutable
internal data class SlideCorners(
    val topStart: Float,
    val topEnd: Float,
    val bottomEnd: Float,
    val bottomStart: Float,
) {
    fun roundRect(rect: Rect) = RoundRect(
        left = rect.left,
        top = rect.top,
        right = rect.right,
        bottom = rect.bottom,
        topLeftCornerRadius = CornerRadius(topStart.coerceAtLeast(0f)),
        topRightCornerRadius = CornerRadius(topEnd.coerceAtLeast(0f)),
        bottomRightCornerRadius = CornerRadius(bottomEnd.coerceAtLeast(0f)),
        bottomLeftCornerRadius = CornerRadius(bottomStart.coerceAtLeast(0f)),
    )
}

@Immutable
internal data class SlideItem(
    val selected: Boolean,
    val corners: SlideCorners,
    val resting: Color,
    val focusColor: Color,
)

/** One highlight: where it is, its corners, colour and visibility (all animated). */
internal class SlideLayer {
    private val left = Animatable(0f)
    private val width = Animatable(0f)
    private val corners = List(4) { Animatable(0f) }
    private var top by mutableFloatStateOf(0f)
    private var height by mutableFloatStateOf(0f)
    private val alpha = Animatable(0f)
    private val color = androidx.compose.animation.Animatable(Color.Transparent)

    /** Glides to [rect] (appears there if hidden), or fades out when [rect] is null. */
    suspend fun moveTo(rect: Rect?, shape: SlideCorners?, target: Color) = coroutineScope {
        if (rect == null || shape == null) {
            alpha.animateTo(0f, FranklinMotion.fastEffects())
            return@coroutineScope
        }
        top = rect.top
        height = rect.height
        val radii = listOf(shape.topStart, shape.topEnd, shape.bottomEnd, shape.bottomStart)
        if (alpha.targetValue == 0f) {
            // Entering the row: appear on the item, don't fly in from where it was last.
            left.snapTo(rect.left)
            width.snapTo(rect.width)
            corners.forEachIndexed { i, c -> c.snapTo(radii[i]) }
            color.snapTo(target)
        } else {
            launch { left.animateTo(rect.left, FranklinMotion.pillSpring()) }
            launch { width.animateTo(rect.width, FranklinMotion.pillSpring()) }
            corners.forEachIndexed { i, c -> launch { c.animateTo(radii[i], FranklinMotion.pillSpring()) } }
            launch { color.animateTo(target, FranklinMotion.fastEffects()) }
        }
        alpha.animateTo(1f, FranklinMotion.fastEffects())
    }

    fun drawIfVisible(block: (Rect, SlideCorners, Color, Float) -> Unit) {
        val a = alpha.value
        if (a <= 0f || width.value <= 0f) return
        block(
            Rect(left.value, top, left.value + width.value, top + height),
            SlideCorners(corners[0].value, corners[1].value, corners[2].value, corners[3].value),
            color.value,
            a.coerceIn(0f, 1f),
        )
    }
}

/**
 * State for one sliding-highlight row. [selectedColor] (and optional [selectedBorder]) style the
 * selection highlight; each item gives its own focus colour.
 */
@Composable
fun rememberFranklinSlideIndicator(
    selectedColor: Color,
    selectedBorder: Color? = null,
): FranklinSlideIndicatorState {
    val state = remember(selectedColor, selectedBorder) { FranklinSlideIndicatorState(selectedColor, selectedBorder) }

    val selectedKey = state.items.entries.singleOrNull { it.value.selected }?.key
    val selectedRect = selectedKey?.let { state.rects[it] }
    val selectedShape = selectedKey?.let { state.items[it]?.corners }
    LaunchedEffect(state, selectedKey, selectedRect, selectedShape) {
        state.selection.moveTo(selectedRect, selectedShape, Color.Unspecified)
    }

    val focusedKey = state.focusedKey
    val focusedRect = focusedKey?.let { state.rects[it] }
    val focusedItem = focusedKey?.let { state.items[it] }
    LaunchedEffect(state, focusedKey, focusedRect, focusedItem) {
        state.focus.moveTo(focusedRect, focusedItem?.corners, focusedItem?.focusColor ?: Color.Transparent)
    }
    return state
}

/** Put on the row that holds the items; the highlights are drawn behind its children. */
fun Modifier.franklinSlideIndicatorHost(state: FranklinSlideIndicatorState): Modifier = this
    .onPlaced { state.hostCoords = it }
    .onGloballyPositioned {
        state.hostCoords = it
        state.measureAll()
    }
    .drawBehind { state.draw(this) }

/**
 * Registers an item of a sliding-highlight row. The item must draw no container of its own:
 * the host draws [restingColor] behind it, the selection highlight when [selected], and the
 * [focusColor] highlight while [focused]. Corners are the item's own shape.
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
): Modifier {
    val key = remember { Any() }
    val density = LocalDensity.current
    val item = with(density) {
        SlideItem(
            selected = selected,
            corners = SlideCorners(topStart.toPx(), topEnd.toPx(), bottomEnd.toPx(), bottomStart.toPx()),
            resting = restingColor,
            focusColor = focusColor,
        )
    }
    SideEffect {
        if (state.items[key] != item) state.items[key] = item
        if (focused) state.focusedKey = key else if (state.focusedKey == key) state.focusedKey = null
    }
    DisposableEffect(state, key) { onDispose { state.remove(key) } }
    return this.onGloballyPositioned {
        state.itemCoords[key] = it
        state.measure(key)
    }
}

/** The sliding-highlight row an item sits in, provided by [FranklinButtonGroup]. */
val LocalFranklinSlideIndicator = staticCompositionLocalOf<FranklinSlideIndicatorState?> { null }
