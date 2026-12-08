package com.jio.franklin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * The one empty / nothing-yet state for every Franklin surface: optional icon in a tonal circle,
 * a short title, one or two lines of guidance and at most one action. Centered in whatever space
 * the caller gives it; the caller keeps it inside the screen's safe area.
 *
 * Pass [actionFocusRequester] when the screen should be able to move focus onto the action
 * (for example D-pad Down from the top bar).
 */
@Composable
fun FranklinEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionFocusRequester: FocusRequester? = null,
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(title, style = type.headline, color = colors.onSurface, textAlign = TextAlign.Center)
            if (message != null) {
                Text(message, style = type.body, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(8.dp))
                FranklinConnectedButton(
                    text = actionLabel,
                    position = FranklinShapes.GroupPosition.Single,
                    onClick = onAction,
                    emphasis = FranklinButtonEmphasis.High,
                    size = FranklinButtonSize.Compact,
                    modifier = if (actionFocusRequester != null) Modifier.focusRequester(actionFocusRequester) else Modifier,
                )
            }
        }
    }
}
