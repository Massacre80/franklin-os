package com.jio.franklin.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme

/** Metrics of the launcher's top bar pills (Paper `03 · Home Launcher` / `04 · TV Settings`). */
object FranklinNavPillDefaults {
    /** Inset between the pill's edge and its items. */
    val Inset = 4.dp

    /** Height of one item: [FranklinLayout.TopBarHeight] minus the inset and border. */
    val ItemHeight = 28.dp
    val ItemHorizontalPadding = 12.dp
    val IconSize = 14.dp

    /** Container of a top bar pill: `surfaceContainerLow` over the page, a faint hairline. */
    val ContainerColor: Color
        @Composable get() = FranklinTheme.colors.surfaceContainerLow.copy(alpha = 0.88f)
    val BorderColor: Color
        @Composable get() = FranklinTheme.colors.onSurface.copy(alpha = 0.05f)
}

/** One destination of a [FranklinNavPill]. */
@Immutable
data class FranklinNavPillItem(val label: String, val icon: ImageVector? = null)

/** Draws a top bar pill: the container colour and hairline of [FranklinNavPill]. */
@Composable
fun Modifier.franklinBarSurface(): Modifier = this
    .height(FranklinLayout.TopBarHeight)
    .clip(CircleShape)
    .background(FranklinNavPillDefaults.ContainerColor)
    .border(1.dp, FranklinNavPillDefaults.BorderColor, CircleShape)

/**
 * Page-level navigation tabs in a top bar pill (Android TV tabs guide: "Use a pill indicator for
 * tabs that navigate between pages"). Same look as the launcher's top bar: the selected item has a
 * `surfaceContainerHigh` pill and a `primary` label; focus fills the item white. Both highlights
 * glide between items ([FranklinSlideIndicatorState]).
 *
 * - [onSelect] runs when an item takes focus (TV tab rows switch on focus) and when it is clicked.
 * - Entering the pill lands on the selected item ([selectedItemFocusRequester] is attached to it
 *   for code that moves focus back here, e.g. Back from the page content).
 * - The pill scrolls horizontally when it is wider than the space it is given.
 */
@Composable
fun FranklinNavPill(
    items: List<FranklinNavPillItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedItemFocusRequester: FocusRequester? = null,
) {
    val colors = FranklinTheme.colors
    val requesters = remember(items.size) { List(items.size) { FocusRequester() } }
    val safeSelected = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val currentOnSelect by rememberUpdatedState(onSelect)
    val indicator = rememberFranklinSlideIndicator(selectedColor = colors.surfaceContainerHigh)

    Row(
        modifier = modifier
            .franklinBarSurface()
            .focusProperties { onEnter = { requesters.getOrNull(safeSelected)?.requestFocus() } }
            .focusGroup()
            .padding(FranklinNavPillDefaults.Inset)
            .clip(CircleShape)
            .horizontalScroll(rememberScrollState())
            .franklinSlideIndicatorHost(indicator),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == safeSelected
            var focused by remember { mutableStateOf(false) }
            val content by animateColorAsState(
                targetValue = when {
                    focused -> colors.onPrimary
                    selected -> colors.primary
                    else -> colors.onSurfaceVariant
                },
                animationSpec = FranklinMotion.fastEffects(),
                label = "navPillContent",
            )
            Surface(
                onClick = { currentOnSelect(index) },
                modifier = Modifier
                    .height(FranklinNavPillDefaults.ItemHeight)
                    .franklinSlideItem(
                        state = indicator,
                        selected = selected,
                        focused = focused,
                        restingColor = Color.Transparent,
                        focusColor = colors.primary,
                        topStart = FranklinNavPillDefaults.ItemHeight / 2,
                    )
                    .focusRequester(requesters[index])
                    .then(
                        if (selected && selectedItemFocusRequester != null) {
                            Modifier.focusRequester(selectedItemFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .onFocusChanged { state ->
                        focused = state.isFocused
                        if (state.isFocused && index != safeSelected) currentOnSelect(index)
                    }
                    .semantics {
                        role = Role.Tab
                        this.selected = selected
                    }
                    .tvPointerClick(shape = CircleShape, onClick = { currentOnSelect(index) }),
                shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    pressedContainerColor = Color.Transparent,
                    contentColor = content,
                    focusedContentColor = content,
                    pressedContentColor = content,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            ) {
                NavPillItemContent(item, emphasized = selected || focused)
            }
        }
    }
}

@Composable
private fun NavPillItemContent(item: FranklinNavPillItem, emphasized: Boolean) {
    Row(
        modifier = Modifier
            .height(FranklinNavPillDefaults.ItemHeight)
            .padding(horizontal = FranklinNavPillDefaults.ItemHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (item.icon != null) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier.size(FranklinNavPillDefaults.IconSize),
            )
        }
        Text(
            text = item.label,
            style = FranklinTheme.typography.buttonCompact.copy(
                fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A top bar button in its own pill, e.g. the way out of a full-screen page ("‹ Settings").
 * Focus fills it white like every Franklin control.
 */
@Composable
fun FranklinBarButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(FranklinLayout.TopBarHeight)
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(shape = CircleShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = FranklinNavPillDefaults.ContainerColor,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(
                androidx.compose.foundation.BorderStroke(1.dp, FranklinNavPillDefaults.BorderColor),
            ),
            focusedBorder = androidx.tv.material3.Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .height(FranklinLayout.TopBarHeight)
                .padding(start = if (leadingIcon != null) 10.dp else 16.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                    modifier = Modifier.size(FranklinNavPillDefaults.IconSize),
                )
            }
            Text(
                text = text,
                style = FranklinTheme.typography.sidebarLabel.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
    }
}

/** A non-focusable top bar pill holding status content (e.g. whose settings these are). */
@Composable
fun FranklinBarChip(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .franklinBarSurface()
            .padding(start = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}
