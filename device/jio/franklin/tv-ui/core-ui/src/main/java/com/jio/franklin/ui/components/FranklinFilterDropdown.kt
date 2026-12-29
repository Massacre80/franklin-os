package com.jio.franklin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme

/** One choice in a [FranklinFilterDropdown]; [trailing] is optional muted detail on the right. */
@Immutable
data class FranklinDropdownOption(
    val label: String,
    val value: String,
    val trailing: String? = null,
    val leadingIcon: ImageVector? = null,
)

/**
 * Sliding-highlight row for [FranklinFilterDropdown] pills (motion.dev `layoutId`-style spring
 * glide between adjacent filter pills on Discover, Library, Sports, and Live TV).
 */
@Composable
fun FranklinFilterRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp),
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
                .franklinSlideIndicatorHost(indicator),
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * Filter pill dropdown (Paper kit 08 "Filter Pill Dropdowns" + "Exposed Dropdown Menu").
 *
 * Closed: a pill as tall as the compact buttons beside it, "Label: Value" and a chevron; white
 * when focused. Open: a panel under the pill (surface container, 20dp corners, 8dp padding)
 * with 40dp rows; the focused row turns white and the chosen one carries a check. The panel
 * opens on the chosen option and grows down from the pill; Back closes it.
 *
 * [modifier] goes on the pill itself, so focus modifiers (requesters, focusProperties) work.
 * Only one dropdown on a screen should be [expanded] at a time; the caller owns that state.
 * [onOptionLongClick], when given, is holding OK on a row (e.g. that option's own menu): the
 * panel closes first, then it is called.
 */
@Composable
fun FranklinFilterDropdown(
    label: String?,
    value: String,
    options: List<FranklinDropdownOption>,
    selectedValue: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (FranklinDropdownOption) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = FranklinButtonSize.Compact.height,
    onOptionLongClick: ((FranklinDropdownOption) -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val anchorFocus = remember { FocusRequester() }
    val anchorWidthPx = remember { IntArray(1) }

    val group = LocalFranklinSlideIndicator.current
    val slideModifier = if (group != null) {
        Modifier.franklinSlideItem(
            state = group,
            selected = false,
            focused = focused,
            restingColor = colors.surfaceContainerHigh,
            focusColor = colors.primary,
            topStart = height / 2f,
        )
    } else {
        Modifier
    }
    val container = if (group != null) Color.Transparent else if (focused) colors.primary else colors.surfaceContainerHigh
    val content = if (focused) colors.onPrimary else colors.onSurface
    val chevronTurn = animateFloatAsState(
        if (expanded) 180f else 0f,
        FranklinMotion.fastSpatial(),
        label = "dropdownChevron",
    )

    // The panel animates out before its popup goes away.
    val menuState = remember { MutableTransitionState(false) }
    SideEffect { menuState.targetState = expanded }
    var wasExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        // Closing hands focus back to the pill (the popup's window takes it while open).
        if (wasExpanded && !expanded) runCatching { anchorFocus.requestFocus() }
        wasExpanded = expanded
    }

    Surface(
        onClick = { onExpandedChange(!expanded) },
        interactionSource = interactionSource,
        modifier = modifier
            .then(slideModifier)
            .focusRequester(anchorFocus)
            .height(height)
            .onSizeChanged { anchorWidthPx[0] = it.width }
            .tvPointerClick(shape = CircleShape) { onExpandedChange(!expanded) },
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            focusedContainerColor = container,
            pressedContainerColor = container,
            contentColor = content,
            focusedContentColor = content,
            pressedContentColor = content,
        ),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (label != null) {
                    Text(
                        text = "$label: ",
                        style = typography.buttonCompact.copy(fontWeight = FontWeight.Medium),
                        color = if (focused) colors.onPrimary.copy(alpha = 0.62f) else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Text(
                    text = value,
                    style = typography.buttonCompact,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 200.dp),
                )
            }
            Icon(
                imageVector = FranklinHugeIcons.ChevronDown,
                contentDescription = null,
                tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier
                    .size(13.dp)
                    .graphicsLayer { rotationZ = chevronTurn.value },
            )
        }

        if (expanded || !menuState.isIdle || menuState.currentState) {
            val density = LocalDensity.current
            val gap = with(density) { 6.dp.roundToPx() }
            val margin = with(density) { com.jio.franklin.ui.theme.FranklinLayout.ScreenMarginHorizontal.roundToPx() }
            // Under the pill, left edges lined up; a menu wider than the room to the right of the
            // pill slides left so it stays inside the screen margin (the View pill sits at the edge).
            val position = remember(gap, margin) {
                object : androidx.compose.ui.window.PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: androidx.compose.ui.unit.IntRect,
                        windowSize: androidx.compose.ui.unit.IntSize,
                        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                        popupContentSize: androidx.compose.ui.unit.IntSize,
                    ): IntOffset {
                        val maxX = windowSize.width - margin - popupContentSize.width
                        return IntOffset(anchorBounds.left.coerceAtMost(maxX).coerceAtLeast(margin.coerceAtMost(anchorBounds.left)), anchorBounds.bottom + gap)
                    }
                }
            }
            Popup(
                popupPositionProvider = position,
                onDismissRequest = { onExpandedChange(false) },
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = menuState,
                    // Layer properties only (alpha + a scale from the pill's edge), and the exit a
                    // step faster. Not expand/shrink: those change the content's measured size on
                    // every frame, and this content is a popup WINDOW, which the system would have
                    // to lay out and resize once per frame.
                    enter = fadeIn(FranklinMotion.fastEffects()) +
                        scaleIn(
                            FranklinMotion.tween(FranklinMotion.Duration.Quick, FranklinMotion.Ease.Entrance),
                            initialScale = 0.92f,
                            transformOrigin = TransformOrigin(0.5f, 0f),
                        ),
                    exit = fadeOut(FranklinMotion.tween(FranklinMotion.Duration.ExitFast)),
                ) {
                    DropdownPanel(
                        options = options,
                        selectedValue = selectedValue,
                        minWidth = with(density) { anchorWidthPx[0].toDp() },
                        onSelect = { option ->
                            onSelect(option)
                            onExpandedChange(false)
                        },
                        onLongSelect = onOptionLongClick?.let { longClick ->
                            { option: FranklinDropdownOption ->
                                onExpandedChange(false)
                                longClick(option)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DropdownPanel(
    options: List<FranklinDropdownOption>,
    selectedValue: String?,
    minWidth: Dp,
    onSelect: (FranklinDropdownOption) -> Unit,
    onLongSelect: ((FranklinDropdownOption) -> Unit)?,
) {
    val colors = FranklinTheme.colors
    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val selectedFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(requester = selectedFocus)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .width(maxOf(minWidth, 220.dp).coerceAtMost(320.dp))
            .heightIn(max = 320.dp)
            .background(colors.surfaceContainer, DropdownPanelShape)
            .border(BorderStroke(1.dp, colors.outline), DropdownPanelShape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(
            items = options,
            key = { _, option -> option.value },
            contentType = { _, _ -> "dropdown_option" },
        ) { index, option ->
            DropdownRow(
                option = option,
                selected = option.value == selectedValue,
                onClick = { onSelect(option) },
                onLongClick = onLongSelect?.let { longSelect -> { longSelect(option) } },
                modifier = if (index == selectedIndex) Modifier.focusRequester(selectedFocus) else Modifier,
            )
        }
    }
}

@Composable
private fun DropdownRow(
    option: FranklinDropdownOption,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val container = if (focused) colors.primary else Color.Transparent
    val content = if (focused) colors.onPrimary else colors.onSurface
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .tvPointerClick(shape = DropdownRowShape, onLongClick = onLongClick, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = DropdownRowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            focusedContainerColor = container,
            pressedContainerColor = container,
            contentColor = content,
            focusedContentColor = content,
            pressedContentColor = content,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 40.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (option.leadingIcon != null) {
                Box(
                    modifier = Modifier.size(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = option.leadingIcon,
                        contentDescription = null,
                        tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            // Label on its own line with the trailing detail stacked beneath it as muted subtext,
            // so a long label no longer competes with the trailing text for the row's width and
            // the two never truncate each other.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.label,
                    style = typography.sidebarLabel.copy(
                        fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                option.trailing?.let {
                    Text(
                        text = it,
                        style = typography.caption,
                        color = if (focused) colors.onPrimary.copy(alpha = 0.68f) else colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (selected) {
                Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = FranklinHugeIcons.Check,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

private val DropdownPanelShape = RoundedCornerShape(20.dp)
private val DropdownRowShape = RoundedCornerShape(12.dp)
