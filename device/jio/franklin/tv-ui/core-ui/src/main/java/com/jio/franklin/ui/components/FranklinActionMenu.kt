package com.jio.franklin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * One interactive row inside a [FranklinActionMenu].
 *
 * @param label Primary action label, rendered in Inter Medium (SemiBold when focused).
 * @param icon Optional leading icon, centered inside a fixed 20dp optical slot (16dp glyph) so
 *   every row aligns on one vertical axis regardless of icon geometry or detail lines.
 * @param detail Optional secondary line under [label] (e.g. remembered stream source).
 * @param opensMore Shows a trailing chevron indicating a submenu or detail screen.
 * @param destructive Renders the resting label and icon in `colors.error`.
 * @param keepsMenuOpen Keeps the popup open after [onClick] (e.g. when launching a child dialog).
 * @param onClick Callback invoked when the user activates this row via D-pad OK or air-mouse.
 */
@Immutable
data class FranklinMenuAction(
    val label: String,
    val icon: ImageVector? = null,
    val detail: String? = null,
    val opensMore: Boolean = false,
    val destructive: Boolean = false,
    val keepsMenuOpen: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Canonical anchored hold-OK / context dropdown menu for Franklin OS TV surfaces.
 *
 * Matches the Franklin design system tokens:
 * - Concentric geometry: `R20` outer panel (`surfaceContainer`, `1dp outline`) with `8dp` section
 *   padding and `R12` inner rows (`20 - 8 = 12dp`), `4dp` row gap.
 * - Optical alignment: every row enforces `defaultMinSize` inside `Surface` (40dp single-line,
 *   52dp two-line) with a fixed `20dp` leading icon box (`16dp` icon) centered vertically against
 *   the text block.
 * - Typography: Inter Medium (`sidebarLabel` 13.5sp) at rest, SemiBold on pure-white focus fill.
 * - Long-press safety: ignores the repeated key-downs and key-up of the held OK press that opened
 *   the menu until a fresh press arrives.
 * - Air-mouse support: every row includes [tvPointerClick].
 *
 * Place inside the same `Box` as its anchor tile; opens to the anchor's right (or left when near
 * the screen edge) while respecting [FranklinLayout.ScreenMarginHorizontal].
 */
@Composable
fun FranklinActionMenu(
    sections: List<List<FranklinMenuAction>>,
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    width: Dp = 248.dp,
) {
    val nonEmptySections = sections.filter { it.isNotEmpty() }
    if (nonEmptySections.isEmpty()) return

    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.roundToPx() }
    val marginX = with(density) { FranklinLayout.ScreenMarginHorizontal.roundToPx() }
    val marginY = with(density) { 16.dp.roundToPx() }
    var opensLeft by remember { mutableStateOf(false) }

    val positionProvider = remember(gapPx, marginX, marginY) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val right = anchorBounds.right + gapPx
                val left = anchorBounds.left - gapPx - popupContentSize.width
                val x = if (right + popupContentSize.width <= windowSize.width - marginX || left < marginX) right else left
                opensLeft = x == left
                val y = anchorBounds.top
                    .coerceAtMost(windowSize.height - marginY - popupContentSize.height)
                    .coerceAtLeast(marginY)
                return IntOffset(
                    x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                    y,
                )
            }
        }
    }

    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(6) {
            withFrameNanos {}
            if (runCatching { firstFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }

    // Ignore the held OK press / release that opened this menu so releasing OK never clicks row 0.
    var armed by remember { mutableStateOf(false) }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = shown,
            enter = fadeIn(FranklinMotion.fastEffects()) + scaleIn(
                FranklinMotion.fastSpatial(),
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(if (opensLeft) 1f else 0f, 0f),
            ),
            exit = fadeOut(FranklinMotion.fastEffects()) + scaleOut(targetScale = 0.92f),
        ) {
            val colors = FranklinTheme.colors
            val typography = FranklinTheme.typography
            val hasAnyIcon = remember(nonEmptySections) {
                nonEmptySections.any { sec -> sec.any { it.icon != null } }
            }
            Column(
                modifier = Modifier
                    .width(width)
                    .background(colors.surfaceContainer, ActionMenuPanelShape)
                    .border(BorderStroke(1.dp, colors.outline), ActionMenuPanelShape)
                    .onPreviewKeyEvent { e ->
                        if (!armed) {
                            val native = e.nativeKeyEvent
                            if (e.type == KeyEventType.KeyDown && native.repeatCount == 0) armed = true
                            else return@onPreviewKeyEvent true
                        }
                        false
                    },
            ) {
                if (title != null) {
                    Column(
                        // 8dp outer + 12dp inner row pad = 20dp optical alignment with row content.
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = title,
                            style = typography.rowTitle,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = typography.caption,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    ActionMenuDivider()
                }
                nonEmptySections.forEachIndexed { sectionIdx, section ->
                    if (sectionIdx > 0) ActionMenuDivider()
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        section.forEachIndexed { rowIdx, action ->
                            FranklinActionMenuRow(
                                action = action,
                                reserveIconSlot = hasAnyIcon,
                                modifier = if (sectionIdx == 0 && rowIdx == 0) {
                                    Modifier.focusRequester(firstFocus)
                                } else {
                                    Modifier
                                },
                                onClick = {
                                    if (!action.keepsMenuOpen) onDismiss()
                                    action.onClick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionMenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(FranklinTheme.colors.outline),
    )
}

/**
 * Single row inside [FranklinActionMenu]. Can also be reused by custom menu panels that need
 * identical row height, icon alignment, typography, and focus fill.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FranklinActionMenuRow(
    action: FranklinMenuAction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    reserveIconSlot: Boolean = action.icon != null,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val container by animateColorAsState(
        targetValue = if (focused) colors.primary else Color.Transparent,
        animationSpec = FranklinMotion.fastEffects(),
        label = "actionMenuRowBg",
    )
    val restInk = if (action.destructive) colors.error else colors.onSurface
    val contentInk = if (focused) colors.onPrimary else restInk
    val detailInk = if (focused) colors.onPrimary.copy(alpha = 0.68f) else colors.onSurfaceVariant
    val iconTint = when {
        focused -> colors.onPrimary
        action.destructive -> colors.error
        else -> colors.onSurfaceVariant
    }
    val rowMinHeight = if (action.detail != null) 52.dp else 40.dp

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .fillMaxWidth()
            .tvPointerClick(shape = ActionMenuRowShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(ActionMenuRowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            focusedContainerColor = container,
            pressedContainerColor = container,
            contentColor = contentInk,
            focusedContentColor = contentInk,
            pressedContentColor = contentInk,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        // Enforce minHeight on Row itself so tv.material3.Surface's TopStart box never pins content to top.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = rowMinHeight)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (reserveIconSlot) {
                Box(
                    modifier = Modifier.size(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (action.icon != null) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = action.label,
                    style = typography.sidebarLabel.copy(
                        fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = contentInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!action.detail.isNullOrBlank()) {
                    Text(
                        text = action.detail,
                        style = typography.caption,
                        color = detailInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (action.opensMore) {
                Box(
                    modifier = Modifier.size(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = FranklinIcons.ChevronRight,
                        contentDescription = null,
                        tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

private val ActionMenuPanelShape = RoundedCornerShape(20.dp)
private val ActionMenuRowShape = RoundedCornerShape(12.dp)
