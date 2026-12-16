package com.jio.franklin.ui.components

import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import com.jio.franklin.ui.motion.franklinEnter
import com.jio.franklin.ui.motion.FranklinNoStagger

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
        other is TvPointerClickElement && other.onClick === onClick && other.onLongClick === onLongClick &&
            other.shape == shape && other.highlight == highlight
    override fun hashCode() = (31 * System.identityHashCode(onClick) + shape.hashCode()) * 31 + highlight.hashCode()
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
                kotlinx.coroutines.coroutineScope {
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
        if (event.key != Key.Spacebar) return false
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

/**
 * Resting label colour of a connected button. Every button in one group should use the same
 * emphasis so the group reads as one control; focus always turns a button white (Paper kit:
 * "Filled Focused").
 * - [High]: `onSurface` label (Paper kit "Tonal Resting"; hero actions).
 * - [Default]: `onSurfaceVariant` label (settings and setup groups).
 */
enum class FranklinButtonEmphasis { High, Default }

/** Connected button metrics. Regular = settings/dialog groups, Compact = hero actions. */
enum class FranklinButtonSize(
    val height: Dp,
    val horizontalPadding: Dp,
    val iconSize: Dp,
    val iconGap: Dp,
) {
    Regular(height = 44.dp, horizontalPadding = 16.dp, iconSize = 15.dp, iconGap = 7.dp),
    Compact(height = 34.dp, horizontalPadding = 14.dp, iconSize = 13.dp, iconGap = 6.dp),
}

/**
 * M3E Pill Action Button (standalone CTA / Skip / Continue).
 */
@Composable
fun FranklinPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    height: Dp = 44.dp,
    enabled: Boolean = true,
) {
    val colors = FranklinTheme.colors
    val pillShape = remember(height) { RoundedCornerShape(height / 2f) }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(height)
            .tvPointerClick(enabled = enabled, shape = pillShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = pillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (emphasized) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceContainerLow,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        border = ClickableSurfaceDefaults.border(
            border = if (!emphasized) Border(BorderStroke(1.dp, colors.outline)) else Border.None,
            focusedBorder = Border.None,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                style = FranklinTheme.typography.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * M3E Continuous Connected Button Group (exact half-height outer pill + 6.dp inner + 3.dp gap).
 *
 * The group draws its buttons' backgrounds itself, with a sliding highlight for the selected
 * button and another for the focused one ([FranklinSlideIndicatorState]): moving focus or
 * changing the selection glides the fill from button to button instead of cross-fading.
 */
@Composable
fun FranklinButtonGroup(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val indicator = rememberFranklinSlideIndicator(
        selectedColor = colors.surfaceContainerHighest,
        selectedBorder = colors.outlineStrong,
    )
    CompositionLocalProvider(LocalFranklinSlideIndicator provides indicator) {
        Row(
            modifier = modifier
                .focusGroup()
                .focusRestorer()
                .franklinSlideIndicatorHost(indicator),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun FranklinConnectedButton(
    text: String,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    destructive: Boolean = false,
    leadingIcon: ImageVector? = null,
    /** Short mono value after the label, e.g. a category count (Paper: Apps Hub tabs). */
    trailingText: String? = null,
    emphasis: FranklinButtonEmphasis = FranklinButtonEmphasis.Default,
    size: FranklinButtonSize = FranklinButtonSize.Regular,
    height: Dp = size.height,
    enabled: Boolean = true,
    /** Shows a spinner in the icon slot (e.g. "Scanning…"); the label keeps its place. */
    loading: Boolean = false,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val buttonShape = remember(position, height) { FranklinShapes.connectedButton(position, height) }
    val baseContainer = when {
        destructive -> colors.errorSurface
        selected -> colors.surfaceContainerHighest
        else -> colors.surfaceContainerHigh
    }
    val baseContent = when {
        destructive -> colors.error
        selected -> colors.onSurface
        emphasis == FranklinButtonEmphasis.High -> colors.onSurface
        else -> colors.onSurfaceVariant
    }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val textStyle = when (size) {
        FranklinButtonSize.Regular -> typography.button
        FranklinButtonSize.Compact -> typography.buttonCompact
    }
    val focusedContainer = if (destructive) colors.error else colors.primary
    val focusedContent = colors.onPrimary
    // Focus only recolours the button (animated); size, padding and type stay fixed, so moving
    // focus along a group never reflows it.
    val container by animateColorAsState(
        targetValue = if (focused) focusedContainer else baseContainer,
        animationSpec = FranklinMotion.fastEffects(),
        label = "connectedButtonContainer",
    )
    val content by animateColorAsState(
        targetValue = if (focused) focusedContent else baseContent,
        animationSpec = FranklinMotion.fastEffects(),
        label = "connectedButtonContent",
    )

    // Inside a FranklinButtonGroup the group draws this button's background (resting tile and
    // the sliding selected/focused highlights); on its own the button draws it itself.
    val group = LocalFranklinSlideIndicator.current
    val slideModifier = if (group != null) {
        val outer = height / 2f
        val inner = 6.dp
        val (topStart, topEnd) = when (position) {
            FranklinShapes.GroupPosition.Single -> outer to outer
            FranklinShapes.GroupPosition.First -> outer to inner
            FranklinShapes.GroupPosition.Middle -> inner to inner
            FranklinShapes.GroupPosition.Last -> inner to outer
        }
        Modifier.franklinSlideItem(
            state = group,
            selected = selected && !destructive,
            focused = focused && enabled,
            restingColor = when {
                !enabled -> colors.surfaceContainerLow
                destructive -> colors.errorSurface
                else -> colors.surfaceContainerHigh
            },
            focusColor = focusedContainer,
            topStart = topStart,
            topEnd = topEnd,
            bottomEnd = topEnd,
            bottomStart = topStart,
        )
    } else {
        Modifier
    }
    val surfaceContainer = if (group != null) Color.Transparent else container

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .then(slideModifier)
            .height(height)
            .tvPointerClick(enabled = enabled, shape = buttonShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = surfaceContainer,
            contentColor = content,
            focusedContainerColor = surfaceContainer,
            focusedContentColor = content,
            pressedContainerColor = surfaceContainer,
            pressedContentColor = content,
            disabledContainerColor = if (group != null) Color.Transparent else colors.surfaceContainerLow,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (group == null && selected && !destructive) {
                Border(BorderStroke(1.dp, colors.outlineStrong))
            } else {
                Border.None
            },
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        // The tv Surface wraps content in a Box that does not pass its min width on, so this
        // Row wraps its label; align() centres it when the button is stretched (weight(1f))
        // and changes nothing when the button wraps its label.
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxHeight()
                .padding(horizontal = size.horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(size.iconGap, Alignment.CenterHorizontally),
        ) {
            if (loading) {
                FranklinSpinner(size = size.iconSize, color = content)
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(size.iconSize),
                )
            }
            Text(
                text = text,
                style = textStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingText != null) {
                Text(
                    text = trailingText,
                    style = typography.caption,
                    color = if (focused) colors.onPrimary.copy(alpha = 0.58f) else colors.onSurfaceMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * M3E Grouped Section Container (label + rows connected with [FranklinShapes.GroupGap]).
 */
@Composable
fun FranklinSection(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    /** Replaces [trailing] with content of its own (e.g. a status pill); keep it 20dp tall or less. */
    trailingContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    // The section arrives as one block of a page's staggered entrance; its rows don't stagger.
    Column(
        modifier = modifier.franklinEnter().fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (title.isNotEmpty() || !trailing.isNullOrEmpty() || trailingContent != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = FranklinTheme.typography.sectionTitle,
                    color = colors.focusSurface,
                )
                if (trailingContent != null) {
                    trailingContent()
                } else if (trailing != null) {
                    Text(
                        text = trailing,
                        style = FranklinTheme.typography.monoTag,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        }
        FranklinNoStagger {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
                content = content,
            )
        }
    }
}

/**
 * M3E Grouped Setting Row (supports subtitle, leading icon, mono value, chevron, or custom trailing).
 */
@Composable
fun FranklinSettingRow(
    title: String,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueMonospace: Boolean = false,
    leadingIcon: ImageVector? = null,
    leadingContent: (@Composable (focused: Boolean) -> Unit)? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    trailingContent: (@Composable (focused: Boolean) -> Unit)? = null,
    /** Error-coloured title at rest (e.g. Forget); focused it takes the normal fill. */
    destructive: Boolean = false,
) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    val rowHeight = if (subtitle != null) 58.dp else 50.dp
    val restingShape = remember(position) { FranklinShapes.groupedRow(position, focused = false) }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            // Rows directly in a page stagger in; inside a FranklinSection the section does.
            .franklinEnter()
            .fillMaxWidth()
            .heightIn(min = rowHeight)
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(enabled = enabled, shape = restingShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(
            shape = restingShape,
            focusedShape = FranklinShapes.groupedRow(position, focused = true),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceContainerLow.copy(alpha = 0.55f),
            disabledContentColor = colors.onSurfaceMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = rowHeight)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (leadingContent != null) {
                    leadingContent(focused)
                } else if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = if (focused) FranklinTheme.typography.rowTitleFocused else FranklinTheme.typography.rowTitle,
                        color = if (destructive && !focused && enabled) colors.error else Color.Unspecified,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = FranklinTheme.typography.body,
                            color = if (focused) {
                                colors.onPrimary.copy(alpha = 0.74f)
                            } else {
                                colors.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (value != null) {
                    Text(
                        text = value,
                        style = if (valueMonospace) {
                            FranklinTheme.typography.monoValue
                        } else {
                            FranklinTheme.typography.body
                        },
                        color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 260.dp),
                    )
                }
                if (trailingContent != null) {
                    trailingContent(focused)
                } else if (showChevron) {
                    Icon(
                        imageVector = FranklinIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                    )
                }
            }
        }
    }
}

/**
 * M3E Expressive Pill Switch (matches Paper `m3eSwitch` with checkmark when ON and inverted state on focus).
 */
@Composable
fun FranklinM3eSwitch(
    checked: Boolean,
    inverted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val trackColor by animateColorAsState(
        targetValue = when {
            inverted && checked -> colors.onPrimary
            inverted && !checked -> colors.onPrimary.copy(alpha = 0.22f)
            checked -> colors.primary
            else -> colors.surfaceContainerHigh
        },
        animationSpec = FranklinMotion.instant(),
        label = "switchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            inverted && checked -> colors.primary
            inverted && !checked -> colors.onPrimary
            checked -> colors.onPrimary
            else -> colors.onSurfaceVariant
        },
        animationSpec = FranklinMotion.instant(),
        label = "switchThumb",
    )

    Box(
        modifier = modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(horizontal = 3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(if (checked) 18.dp else 16.dp)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = FranklinIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(11.dp),
                    tint = if (inverted) colors.onPrimary else colors.primary,
                )
            }
        }
    }
}

@Composable
fun FranklinToggleRow(
    title: String,
    checked: Boolean,
    position: FranklinShapes.GroupPosition,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
) {
    FranklinSettingRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = leadingIcon,
        position = position,
        onClick = { onToggle(!checked) },
        modifier = modifier,
        showChevron = false,
        trailingContent = { focused ->
            FranklinM3eSwitch(checked = checked, inverted = focused)
        },
    )
}

/**
 * Monochrome Graphite status badge / pill (e.g. `JIO JHSD200 · AOSP 17 TV`, `Connected`, `Pairing`).
 */
@Composable
fun FranklinStatusPill(
    text: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    leadingIcon: ImageVector? = null,
    iconTint: Color? = null,
    containerColor: Color = FranklinTheme.colors.surfaceContainerLow,
    contentColor: Color = FranklinTheme.colors.onSurfaceVariant,
    monospace: Boolean = true,
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, FranklinTheme.colors.outline, CircleShape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = iconTint ?: contentColor,
            )
        } else if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = text,
            style = if (monospace) FranklinTheme.typography.monoTag else FranklinTheme.typography.caption,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * Segmented Storage Bar matching Paper `Settings · 05 Apps` / `Storage`.
 */
@Composable
fun FranklinStorageBar(
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
    /** Free-space track; pick one that contrasts with the bar's container. */
    trackColor: Color = FranklinTheme.colors.surfaceContainerHigh,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        segments.forEachIndexed { idx, (fraction, segColor) ->
            val clamped = fraction.coerceIn(0.02f, 1f)
            val shape = when {
                segments.size == 1 -> CircleShape
                idx == 0 -> RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 2.dp, bottomEnd = 2.dp)
                idx == segments.lastIndex -> RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp)
                else -> RoundedCornerShape(2.dp)
            }
            Box(
                modifier = Modifier
                    .weight(clamped)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(segColor),
            )
        }
        val used = segments.sumOf { it.first.toDouble() }.toFloat()
        if (used < 0.98f) {
            Box(
                modifier = Modifier
                    .weight((1f - used).coerceAtLeast(0.02f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp))
                    .background(trackColor),
            )
        }
    }
}

/**
 * M3E Scrim Dialog matching Paper `System · 03 Dialogs & Popups`.
 */
@Composable
fun FranklinDialogOverlay(
    title: String,
    body: String,
    /** Null shows a single full-width [secondaryLabel] button (e.g. a code to type: only Cancel). */
    primaryLabel: String?,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    onSecondary: () -> Unit,
    destructive: Boolean = false,
    /** Gives the primary button the initial focus instead of Cancel (e.g. "Try again"). */
    focusPrimary: Boolean = false,
    /** False when [extraContent] holds no focusable control, so a button still takes focus. */
    extraContentFocusable: Boolean = true,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val density = LocalDensity.current
    val startOffsetPx = with(density) { 18.dp.toPx() }
    val scrimAlpha = remember { Animatable(0f) }
    val cardAlpha = remember { Animatable(0f) }
    val cardOffsetY = remember { Animatable(startOffsetPx) }
    val cancelFocus = remember { FocusRequester() }
    val primaryFocus = remember { FocusRequester() }

    // Scrim fades, the card rises into place on the standard curve: no scale, no overshoot.
    LaunchedEffect(Unit) {
        launch { scrimAlpha.animateTo(1f, FranklinMotion.quick()) }
        launch { cardAlpha.animateTo(1f, FranklinMotion.entrance(FranklinMotion.Duration.Quick)) }
        launch { cardOffsetY.animateTo(0f, FranklinMotion.base()) }
    }

    Dialog(
        onDismissRequest = onSecondary,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
    // Initial focus belongs to the dialog's own window, so ask from inside it and only once that
    // window has input focus. Keyed on window focus, the request repeats whenever the window
    // gets focus back, e.g. after an HDMI mode change re-lays it out; a one-shot request from
    // the host composition could run before the dialog existed and leave D-pad with no target.
    val dialogWindowFocused = LocalWindowInfo.current.isWindowFocused
    var cardHasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(dialogWindowFocused) {
        // Leave focus where the user put it (focusRestorer keeps it inside the card).
        if (dialogWindowFocused && !cardHasFocus && (extraContent == null || !extraContentFocusable)) {
            val target = if (focusPrimary && primaryLabel != null) primaryFocus else cancelFocus
            runCatching { target.requestFocus() }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = scrimAlpha.value }
            .background(colors.scrim)
            .imePadding()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .onFocusChanged { cardHasFocus = it.hasFocus }
                .focusGroup()
                .focusRestorer()
                .graphicsLayer {
                    alpha = cardAlpha.value
                    translationY = cardOffsetY.value
                }
                .clip(FranklinShapes.Dialog)
                .background(colors.surfaceContainer)
                .border(1.dp, colors.outlineStrong, FranklinShapes.Dialog)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = FranklinTheme.typography.screenTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
                    color = colors.onSurface,
                )
                Text(
                    text = body,
                    style = FranklinTheme.typography.body,
                    color = colors.onSurfaceVariant,
                )
            }
            if (extraContent != null) {
                extraContent()
            }
            FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                FranklinConnectedButton(
                    text = secondaryLabel,
                    position = if (primaryLabel == null) {
                        FranklinShapes.GroupPosition.Single
                    } else {
                        FranklinShapes.GroupPosition.First
                    },
                    onClick = onSecondary,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cancelFocus),
                )
                if (primaryLabel != null) {
                    FranklinConnectedButton(
                        text = primaryLabel,
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = onPrimary,
                        selected = !destructive,
                        destructive = destructive,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(primaryFocus),
                    )
                }
            }
        }
    }
    }
}

/**
 * M3E Monochrome Graphite Bottom Sheet Overlay for TV pickers (Default Apps, options, etc.).
 * Uses exact Paper tokens (`#191A1E` surface, `26.dp` dock radius, `outlineStrong` border,
 * `focusGroup().focusRestorer()`, and smooth vertical slide-in).
 */
@Composable
fun FranklinBottomSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val density = LocalDensity.current
    val startOffsetPx = with(density) { 48.dp.toPx() }
    val scrimAlpha = remember { Animatable(0f) }
    val sheetAlpha = remember { Animatable(0f) }
    val sheetOffsetY = remember { Animatable(startOffsetPx) }

    // A sheet is a surface that moves: standard curve, base duration.
    LaunchedEffect(Unit) {
        launch { scrimAlpha.animateTo(1f, FranklinMotion.quick()) }
        launch { sheetAlpha.animateTo(1f, FranklinMotion.quick()) }
        launch { sheetOffsetY.animateTo(0f, FranklinMotion.surfaceEnter()) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = scrimAlpha.value }
            .background(Color(0xA608090C))
            .tvPointerClick(hoverHighlight = false, onClick = onDismiss)
            .padding(horizontal = 48.dp, vertical = 22.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .focusGroup()
                .focusRestorer()
                .graphicsLayer {
                    alpha = sheetAlpha.value
                    translationY = sheetOffsetY.value
                }
                .clip(RoundedCornerShape(26.dp))
                .background(colors.surface)
                .border(1.dp, colors.outlineStrong, RoundedCornerShape(26.dp))
                .pointerInput(Unit) { detectTapGestures { /* consume clicks inside sheet */ } }
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Subtle M3E drag handle pill
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.outlineStrong),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = FranklinTheme.typography.screenTitle.copy(fontSize = 20.sp, lineHeight = 26.sp),
                    color = colors.onSurface,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = FranklinTheme.typography.body,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content,
            )
        }
    }
    }
}
