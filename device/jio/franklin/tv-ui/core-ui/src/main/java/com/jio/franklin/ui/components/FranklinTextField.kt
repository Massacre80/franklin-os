package com.jio.franklin.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Single-line text field (Paper `System · 04 TV Keyboard`: 50dp field, `radius-md` corners,
 * optional label above it).
 *
 * Resting it is a `surfaceContainerLow` well; focused it takes the shared filled focus (white
 * `primary` fill, `onPrimary` text and cursor), like every other focusable on the TV.
 *
 * Remote behaviour follows the Android TV text-input guidance and is left to the platform text
 * field, so it needs no key handling of its own: moving focus onto the field opens the on-screen
 * keyboard, Back closes the keyboard and keeps focus on the field, then the D-pad moves focus to
 * the neighbouring controls and a second Back is ordinary back navigation. OK on the field
 * reopens the keyboard. [modifier] goes on the field itself (the focus target), so a
 * `focusRequester` passed in focuses the field; the field fills the available width.
 *
 * [compact] makes it a pill as tall as [FranklinButtonSize.Compact] buttons, for a field that sits
 * in a header row beside compact buttons and filter pills (Paper `Live TV v2 · Guide header`).
 * [leadingIcon] (e.g. [com.jio.franklin.ui.icons.FranklinHugeIcons.Search]) sits before the text.
 */
@Composable
fun FranklinTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    interactionSource: MutableInteractionSource? = null,
    leadingIcon: ImageVector? = null,
    compact: Boolean = false,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val textStyle = if (compact) typography.buttonCompact else typography.rowTitle
    val container by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.surfaceContainerLow,
        animationSpec = FranklinMotion.fastEffects(),
        label = "textFieldContainer",
    )
    val content by animateColorAsState(
        targetValue = when {
            !enabled -> colors.onSurfaceMuted
            focused -> colors.onPrimary
            else -> colors.onSurface
        },
        animationSpec = FranklinMotion.fastEffects(),
        label = "textFieldContent",
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) {
            Text(
                text = label,
                style = typography.sectionTitle,
                color = colors.focusSurface,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true,
            textStyle = textStyle.copy(color = content, textDirection = TextDirection.Content),
            cursorBrush = SolidColor(content),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = source,
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) FranklinButtonSize.Compact.height else FieldHeight)
                        .clip(if (compact) CircleShape else FranklinShapes.Field)
                        .background(container)
                        .padding(horizontal = if (compact) FranklinButtonSize.Compact.horizontalPadding else 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = if (focused || value.isNotEmpty()) content else colors.onSurfaceMuted,
                            modifier = Modifier.size(if (compact) 14.dp else 18.dp),
                        )
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                style = textStyle,
                                color = if (focused) colors.onPrimary.copy(alpha = 0.58f) else colors.onSurfaceMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                }
            },
        )
    }
}

/** Height of [FranklinTextField] (Paper TV keyboard field). */
private val FieldHeight = 50.dp
