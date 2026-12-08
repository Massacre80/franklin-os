package com.jio.franklin.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.launch

/** Dialog container metrics (Paper `04 · TV Settings`, "Single-choice dialog"). */
object FranklinDialogDefaults {
    /** Card corner radius ([FranklinShapes.Dialog]). */
    val CornerRadius = 26.dp

    /** Gap between the card edge and full-width content such as option rows. */
    val Inset = 8.dp

    /** Inset of text content (title, body, fields, buttons): [Inset] + 16 = 24 from the edge. */
    val ContentInset = 16.dp

    /** Corner radius of a row that sits [Inset] inside the card (concentric: 26 - 8). */
    val RowCornerRadius = FranklinShapes.concentric(CornerRadius, Inset)

    val Width = 440.dp

    /** Dialog title: [FranklinTheme] screen title at dialog size. */
    val TitleStyle: TextStyle
        @Composable get() = FranklinTheme.typography.screenTitle.copy(fontSize = 22.sp, lineHeight = 28.sp)
}

/**
 * General TV dialog container: scrim, a [FranklinShapes.Dialog] card in `surfaceContainer` with
 * an `outlineStrong` hairline, a title and optional subtitle, then [content].
 *
 * Use it for every dialog that is more than a two-button confirmation ([FranklinDialogOverlay]):
 * choice lists ([FranklinChoiceRow]), forms, QR codes. Focus stays inside the card
 * (`focusGroup` + `focusRestorer`); Back dismisses.
 *
 * - [contentInset] is the side and bottom inset of [content] inside the card's own
 *   [FranklinDialogDefaults.Inset]. Text and buttons use the default
 *   ([FranklinDialogDefaults.ContentInset], 24 from the edge in all); full-width option rows use
 *   0, so they sit 8 from the edge with concentric corners.
 * - The card never grows past the screen; give long content its own scroll or lazy list with
 *   `Modifier.weight(1f, fill = false)`.
 * - [suppressFirstKeyUp]: ignores OK/Enter until a fresh key-down is seen inside the dialog, so
 *   the key-up of the press that opened it cannot also pick the first option.
 */
@Composable
fun FranklinDialog(
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    width: Dp = FranklinDialogDefaults.Width,
    contentInset: Dp = FranklinDialogDefaults.ContentInset,
    suppressFirstKeyUp: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val density = LocalDensity.current
    val startOffsetPx = with(density) { 18.dp.toPx() }
    val scrimAlpha = remember { Animatable(0f) }
    val cardAlpha = remember { Animatable(0f) }
    val cardScale = remember { Animatable(0.94f) }
    val cardOffsetY = remember { Animatable(startOffsetPx) }
    var keysReady by remember { mutableStateOf(!suppressFirstKeyUp) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp.dp - 32.dp).coerceAtLeast(240.dp)

    LaunchedEffect(Unit) {
        launch { scrimAlpha.animateTo(1f, FranklinMotion.defaultEffects()) }
        launch { cardAlpha.animateTo(1f, FranklinMotion.defaultEffects()) }
        launch { cardScale.animateTo(1f, FranklinMotion.defaultSpatial()) }
        launch { cardOffsetY.animateTo(0f, FranklinMotion.defaultSpatial()) }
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
                .background(colors.scrim)
                .imePadding()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = modifier
                    .width(width)
                    .heightIn(max = maxHeight)
                    .graphicsLayer {
                        alpha = cardAlpha.value
                        scaleX = cardScale.value
                        scaleY = cardScale.value
                        translationY = cardOffsetY.value
                    }
                    .clip(FranklinShapes.Dialog)
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineStrong, FranklinShapes.Dialog)
                    .onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.keyCode.isSelectKey()) {
                            if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                                keysReady = true
                            }
                            !keysReady
                        } else {
                            false
                        }
                    }
                    .focusGroup()
                    .focusRestorer()
                    .padding(FranklinDialogDefaults.Inset),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (title.isNotBlank() || !subtitle.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = FranklinDialogDefaults.ContentInset,
                                end = FranklinDialogDefaults.ContentInset,
                                top = FranklinDialogDefaults.ContentInset,
                            ),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (title.isNotBlank()) {
                            Text(
                                text = title,
                                style = FranklinDialogDefaults.TitleStyle,
                                color = colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = FranklinTheme.typography.body,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(
                            start = contentInset,
                            end = contentInset,
                            bottom = contentInset,
                            top = if (title.isBlank() && subtitle.isNullOrBlank()) contentInset else 0.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    content = content,
                )
            }
        }
    }
}

/** Shape of a row stacked in a dialog list: concentric outer corners, 4/6dp inner corners. */
fun franklinDialogRowShape(position: FranklinShapes.GroupPosition, focused: Boolean): Shape {
    val outer = FranklinDialogDefaults.RowCornerRadius
    val inner = if (focused) FranklinShapes.GroupInnerCorner else FranklinShapes.NestedMinCorner
    return when (position) {
        FranklinShapes.GroupPosition.Single -> RoundedCornerShape(outer)
        FranklinShapes.GroupPosition.First -> RoundedCornerShape(outer, outer, inner, inner)
        FranklinShapes.GroupPosition.Middle -> RoundedCornerShape(inner)
        FranklinShapes.GroupPosition.Last -> RoundedCornerShape(inner, inner, outer, outer)
    }
}

/**
 * One option of a dialog choice list (single or multiple choice). Rows stack 2dp apart as one
 * grouped list; [position] gives its corners ([FranklinShapes.groupPosition]).
 *
 * The selected option shows a check and a semibold title; focus fills the row white. With
 * [multiSelect] the row is a checkbox (a check when on, an empty box when off), otherwise a
 * radio option.
 */
@Composable
fun FranklinChoiceRow(
    title: String,
    selected: Boolean,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    multiSelect: Boolean = false,
    enabled: Boolean = true,
    titleStyle: TextStyle? = null,
    leadingContent: (@Composable (focused: Boolean) -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (subtitle.isNullOrBlank()) 46.dp else 58.dp)
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                if (multiSelect) {
                    role = Role.Checkbox
                    toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                } else {
                    role = Role.RadioButton
                    this.selected = selected
                }
            }
            .tvPointerClick(enabled = enabled, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(
            shape = franklinDialogRowShape(position, focused = false),
            focusedShape = franklinDialogRowShape(position, focused = true),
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leadingContent != null) leadingContent(focused)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val base = titleStyle ?: typography.rowTitle
                Text(
                    text = title,
                    style = base.copy(fontWeight = if (selected || focused) FontWeight.SemiBold else base.fontWeight),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = typography.body,
                        color = if (focused) colors.onPrimary.copy(alpha = 0.74f) else colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    style = typography.body,
                    color = if (focused) colors.onPrimary.copy(alpha = 0.74f) else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            val markColor = if (focused) colors.onPrimary else colors.onSurface
            when {
                selected -> Icon(
                    imageVector = FranklinIcons.Check,
                    contentDescription = null,
                    tint = markColor,
                    modifier = Modifier.size(16.dp),
                )
                multiSelect -> Box(
                    modifier = Modifier
                        .size(16.dp)
                        .border(
                            1.5.dp,
                            if (focused) colors.onPrimary.copy(alpha = 0.5f) else colors.outlineStrong,
                            RoundedCornerShape(5.dp),
                        ),
                )
                else -> Box(modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** A colour dot for a [FranklinChoiceRow] leading slot (accent colours, profile colours). */
@Composable
fun FranklinChoiceSwatch(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(color),
    )
}

private fun Int.isSelectKey(): Boolean =
    this == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        this == AndroidKeyEvent.KEYCODE_ENTER ||
        this == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
