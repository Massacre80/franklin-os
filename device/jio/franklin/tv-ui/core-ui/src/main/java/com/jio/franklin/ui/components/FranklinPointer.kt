package com.jio.franklin.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.FranklinMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Pointer and keyboard support for a TV clickable (androidx.tv.material3.Surface's own tvClickable
 * only answers D-pad centre / Enter):
 * - Click / tap with a USB or air mouse, or touch. The press moves focus to the item first, so
 *   D-pad and keyboard carry on from where the pointer clicked. Never fires on D-pad Enter, so no
 *   double firing.
 * - Hover: a light veil in [shape] (lighter than the focus fill) fades in while a mouse pointer is
 *   over the item and it is not focused; the pointer turns into a hand.
 * - Keyboard: Space activates it like Enter (Enter, arrows and Tab already work).
 * - Press and hold: [onLongClick] (the options menu a long OK press opens), when given.
 *
 * Callers usually pass a fresh lambda on every recomposition. Keying the gesture detector on
 * it (`pointerInput(onClick)`) restarted the detector each time, so on a screen that
 * recomposes often (the remote-pairing scan) a press and its release never met and clicks
 * were lost. The node keeps one detector running and only swaps the callback.
 */
fun Modifier.tvPointerClick(
    enabled: Boolean = true,
    shape: Shape = FranklinHoverDefaultShape,
    /** False for click-to-dismiss areas (a scrim): no veil, no hand pointer, no focus move. */
    hoverHighlight: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = when {
    !enabled -> this
    !hoverHighlight -> this then TvPointerClickElement(onClick, onLongClick, shape, highlight = false)
    else -> this.pointerHoverIcon(PointerIcon.Hand) then TvPointerClickElement(onClick, onLongClick, shape, highlight = true)
}

/** Shape of the hover veil when a caller does not give its item's shape. */
val FranklinHoverDefaultShape: Shape = RoundedCornerShape(14.dp)

/** The hover veil: white at low alpha over the resting colours (focus is a full white fill). */
private val HoverFill = Color(0x14FFFFFF)
private val HoverStroke = Color(0x38FFFFFF)

private class TvPointerClickElement(
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
    val shape: Shape,
    val highlight: Boolean,
) : ModifierNodeElement<TvPointerClickNode>() {
    override fun create() = TvPointerClickNode(onClick, onLongClick, shape, highlight)

    override fun update(node: TvPointerClickNode) {
        node.onClick = onClick
        node.onLongClick = onLongClick
        node.highlight = highlight
        if (node.shape != shape) {
            node.shape = shape
            node.outlineSize = Size.Unspecified
            node.invalidateDraw()
        }
    }

    override fun equals(other: Any?) =
        other is TvPointerClickElement &&
            other.onClick === onClick &&
            other.onLongClick === onLongClick &&
            other.shape == shape &&
            other.highlight == highlight

    override fun hashCode(): Int {
        var result = System.identityHashCode(onClick)
        result = 31 * result + System.identityHashCode(onLongClick)
        result = 31 * result + shape.hashCode()
        result = 31 * result + highlight.hashCode()
        return result
    }
}

private class TvPointerClickNode(
    var onClick: () -> Unit,
    var onLongClick: (() -> Unit)?,
    var shape: Shape,
    var highlight: Boolean,
) : DelegatingNode(), DrawModifierNode, FocusEventModifierNode, KeyInputModifierNode, FocusRequesterModifierNode {
    private var hovered = false
    private var focused = false
    private val veil = Animatable(0f)
    private var outline: Outline? = null
    var outlineSize: Size = Size.Unspecified

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                coroutineScope {
                    launch {
                        // Primary button only: right-click is Back (the activity handles it).
                        detectTapGestures(
                            onTap = {
                                if (highlight) runCatching { this@TvPointerClickNode.requestFocus() }
                                onClick()
                            },
                            // Read at press time, so a node created without a long-press can
                            // still get one later (update()) without restarting the detector.
                            onLongPress = {
                                val long = onLongClick
                                if (highlight) runCatching { this@TvPointerClickNode.requestFocus() }
                                if (long != null) long() else onClick()
                            },
                        )
                    }
                    launch {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val now = when (event.type) {
                                    PointerEventType.Enter -> true
                                    PointerEventType.Exit -> false
                                    else -> continue
                                }
                                if (now != hovered) {
                                    hovered = now
                                    updateVeil()
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    private fun updateVeil() {
        if (!isAttached) return
        val target = if (highlight && hovered && !focused) 1f else 0f
        if (veil.targetValue == target) return
        coroutineScope.launch { veil.animateTo(target, FranklinMotion.instant()) }
    }

    override fun onFocusEvent(focusState: FocusState) {
        focused = focusState.hasFocus
        updateVeil()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!highlight || event.key != Key.Spacebar) return false
        if (event.type == KeyEventType.KeyUp) onClick()
        return true
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean = false

    override fun ContentDrawScope.draw() {
        drawContent()
        val a = veil.value
        if (a <= 0f) return
        if (outlineSize != size || outline == null) {
            outline = shape.createOutline(size, layoutDirection, this)
            outlineSize = size
        }
        val o = outline ?: return
        drawOutline(o, HoverFill, alpha = a)
        drawOutline(o, HoverStroke, alpha = a, style = Stroke(width = 1.dp.toPx()))
    }
}

/**
 * Hands D-pad LEFT/RIGHT on this element to a host instead of spatial focus search, e.g. the
 * outer buttons of a carousel's action group paging the carousel. A handler returns true to
 * consume the press (focus stays put) or false to let focus move as usual.
 */
fun Modifier.onDpadHorizontal(
    left: (() -> Boolean)? = null,
    right: (() -> Boolean)? = null,
): Modifier = if (left == null && right == null) this else onPreviewKeyEvent { event ->
    val handler = when (event.key) {
        Key.DirectionLeft -> left
        Key.DirectionRight -> right
        else -> null
    } ?: return@onPreviewKeyEvent false
    // Decide on KeyDown; the matching KeyUp is swallowed so nothing else reacts to it.
    if (event.type == KeyEventType.KeyDown) handler() else true
}
