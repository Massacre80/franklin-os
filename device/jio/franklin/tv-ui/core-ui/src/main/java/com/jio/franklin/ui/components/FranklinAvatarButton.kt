package com.jio.franklin.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme

object FranklinAvatarButtonDefaults {
    /** Ring of focus fill around the picture: 6dp on a 96dp avatar, 4dp on a 64dp one. */
    fun inset(size: Dp): Dp = size / 16

    /** [FranklinAvatarBadge] size for an avatar of [size]: 24dp on large avatars, 20dp in pickers. */
    fun badgeSize(size: Dp): Dp = if (size >= 80.dp) 24.dp else 20.dp

    /** Gap between the badge and the avatar's bottom-end edge. */
    fun badgeOffset(size: Dp): Dp = if (size >= 80.dp) 4.dp else 0.dp
}

/**
 * Round, focusable picture (a profile avatar): the house focus for round items (Paper
 * `07 · Profiles`). The picture sits [inset] inside a circle that is transparent at rest and
 * fills with `primary` when focused, so focus reads as a white ring of fill around the picture.
 * No scale, no outline.
 *
 * [selected] marks the current choice in a picker with a check [FranklinAvatarBadge]; [badge]
 * puts another mark (e.g. a lock) at the same bottom-end spot when not selected. [content] is
 * the picture, already clipped to the inner circle. [label] (the profile's name) goes under the
 * circle inside the same focus target, so the name is part of the button; it gets the focus
 * state to switch its own weight and colour.
 */
@Composable
fun FranklinAvatarButton(
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    inset: Dp = FranklinAvatarButtonDefaults.inset(size),
    selected: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    badge: (@Composable () -> Unit)? = null,
    label: (@Composable (focused: Boolean) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val ring = animateColorAsState(
        targetValue = if (focused && enabled) colors.primary else colors.primary.copy(alpha = 0f),
        animationSpec = FranklinMotion.fastEffects(),
        label = "avatarRing",
    )
    val clear = ClickableSurfaceDefaults.colors(
        containerColor = Color.Transparent,
        contentColor = colors.onSurface,
        focusedContainerColor = Color.Transparent,
        focusedContentColor = colors.onSurface,
        pressedContainerColor = Color.Transparent,
        pressedContentColor = colors.onSurface,
        disabledContainerColor = Color.Transparent,
        disabledContentColor = colors.onSurfaceMuted,
    )
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        interactionSource = source,
        modifier = modifier.tvPointerClick(enabled = enabled, shape = if (label == null) CircleShape else LabelledShape, onLongClick = onLongClick, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(if (label == null) CircleShape else LabelledShape),
        colors = clear,
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        glow = ClickableSurfaceDefaults.glow(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.size(size)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .drawBehind { drawRect(ring.value) }
                        .padding(inset)
                        .clip(CircleShape),
                    contentAlignment = Alignment.Center,
                    content = content,
                )
                val mark: (@Composable () -> Unit)? = if (selected) {
                    {
                        FranklinAvatarBadge(
                            icon = FranklinIcons.Check,
                            emphasized = true,
                            size = FranklinAvatarButtonDefaults.badgeSize(size),
                        )
                    }
                } else {
                    badge
                }
                if (mark != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(FranklinAvatarButtonDefaults.badgeOffset(size)),
                    ) { mark() }
                }
            }
            label?.invoke(focused)
        }
    }
}

/**
 * Small round mark on the bottom-end of an avatar (Paper `07 · Profiles`): a lock on a
 * PIN-protected profile, a check on the chosen picture ([emphasized]: white fill). A 2dp ring of
 * the page surface separates it from the picture.
 */
@Composable
fun FranklinAvatarBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    size: Dp = 24.dp,
    contentDescription: String? = null,
) {
    val colors = FranklinTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (emphasized) colors.primary else colors.surfaceContainerHighest)
            .border(2.dp, colors.surface, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(size / 2),
            tint = if (emphasized) colors.onPrimary else colors.onSurface,
        )
    }
}

/** Touch/press shape of a labelled avatar (never drawn: the button is transparent). */
private val LabelledShape = RoundedCornerShape(20.dp)
