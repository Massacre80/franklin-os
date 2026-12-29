package com.jio.franklin.ui.components

import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.launch

/**
 * Turns off the platform dim behind the enclosing `Dialog` window. Call it first inside the
 * dialog's content when that content draws its own scrim: otherwise the window manager's dim
 * (on at the theme's amount for every dialog window) is stacked under the content's scrim, at
 * full strength from the window's first frame while the scrim is still fading in.
 *
 * Applied in a [SideEffect] (after the composition that created the window is applied, before
 * its first frame), never during composition, and only when the flag is actually set, so a
 * recomposition does not request a window relayout.
 */
@Composable
internal fun FranklinClearDialogWindowDim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        if (window != null && window.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
        }
    }
}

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
 * (`focusRestorer().focusGroup()`); Back dismisses.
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
    val scrimColor = colors.scrim
    val scrimAlpha = remember { Animatable(0f) }
    val cardAlpha = remember { Animatable(0f) }
    val cardOffsetY = remember { Animatable(startOffsetPx) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp.dp - 32.dp).coerceAtLeast(240.dp)

    LaunchedEffect(Unit) {
        launch { scrimAlpha.animateTo(1f, FranklinMotion.quick()) }
        launch { cardAlpha.animateTo(1f, FranklinMotion.entrance(FranklinMotion.Duration.Quick)) }
        launch { cardOffsetY.animateTo(0f, FranklinMotion.base()) }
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
        FranklinClearDialogWindowDim() // the Box below is the scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The scrim's fade is read while drawing: no layer around the card, so no
                // full-screen offscreen buffer during the fade. The card has its own entrance.
                .drawBehind { drawRect(scrimColor, alpha = scrimAlpha.value) }
                .tvPointerClick(hoverHighlight = false, onClick = onDismiss)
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
                        translationY = cardOffsetY.value
                    }
                    .clip(FranklinShapes.Dialog)
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineStrong, FranklinShapes.Dialog)
                    .pointerInput(Unit) { detectTapGestures { /* keep clicks inside card */ } }
                    .suppressSelectKeyUp(enabled = suppressFirstKeyUp)
                    .focusRestorer()
                    .focusGroup()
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
    val restingShape = remember(position) { franklinDialogRowShape(position, focused = false) }
    val focusedShape = remember(position) { franklinDialogRowShape(position, focused = true) }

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
            .tvPointerClick(enabled = enabled, shape = restingShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(
            shape = restingShape,
            focusedShape = focusedShape,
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
                            CheckboxUncheckedShape,
                        ),
                )
                else -> Box(modifier = Modifier.size(16.dp))
            }
        }
    }
}

private val CheckboxUncheckedShape = RoundedCornerShape(5.dp)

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
    /** Ignores the opening OK press's key-up so it cannot immediately click a dialog button. */
    suppressFirstKeyUp: Boolean = true,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val density = LocalDensity.current
    val startOffsetPx = with(density) { 18.dp.toPx() }
    val scrimColor = colors.scrim
    val scrimAlpha = remember { Animatable(0f) }
    val cardAlpha = remember { Animatable(0f) }
    val cardOffsetY = remember { Animatable(startOffsetPx) }
    val cancelFocus = remember { FocusRequester() }
    val primaryFocus = remember { FocusRequester() }
    val maxHeight = (LocalConfiguration.current.screenHeightDp.dp - 32.dp).coerceAtLeast(240.dp)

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
        FranklinClearDialogWindowDim() // the Box below is the scrim
        val buttonTarget = if ((focusPrimary || (extraContent != null && !destructive)) && primaryLabel != null) {
            primaryFocus
        } else {
            cancelFocus
        }
        FranklinInitialFocusEffect(
            requester = buttonTarget,
            enabled = extraContent == null || !extraContentFocusable,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The scrim's fade is read while drawing: no layer around the card, so no
                // full-screen offscreen buffer during the fade. The card has its own entrance.
                .drawBehind { drawRect(scrimColor, alpha = scrimAlpha.value) }
                .tvPointerClick(hoverHighlight = false, onClick = onSecondary)
                .imePadding()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(FranklinDialogDefaults.Width)
                    .heightIn(max = maxHeight)
                    .suppressSelectKeyUp(enabled = suppressFirstKeyUp)
                    .focusGroup()
                    .graphicsLayer {
                        alpha = cardAlpha.value
                        translationY = cardOffsetY.value
                    }
                    .clip(FranklinShapes.Dialog)
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineStrong, FranklinShapes.Dialog)
                    .pointerInput(Unit) { detectTapGestures { /* keep clicks inside card */ } }
                    // The scroll container is itself a focus group and the direct focus parent of
                    // the dialog's controls, so the restorer goes right before it.
                    .focusRestorer()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = FranklinDialogDefaults.TitleStyle,
                        color = colors.onSurface,
                    )
                    if (body.isNotBlank()) {
                        Text(
                            text = body,
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                if (extraContent != null) {
                    extraContent()
                }
                FranklinButtonGroup(
                    modifier = Modifier.fillMaxWidth(),
                    fallbackFocus = buttonTarget,
                ) {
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
 * `focusRestorer().focusGroup()`, and smooth vertical slide-in).
 */
@Composable
fun FranklinBottomSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    suppressFirstKeyUp: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val density = LocalDensity.current
    val startOffsetPx = with(density) { 48.dp.toPx() }
    val scrimColor = colors.scrim
    val scrimAlpha = remember { Animatable(0f) }
    val sheetAlpha = remember { Animatable(0f) }
    val sheetOffsetY = remember { Animatable(startOffsetPx) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp.dp - 44.dp).coerceAtLeast(240.dp)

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
        FranklinClearDialogWindowDim() // the Box below is the scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The scrim's fade is read while drawing: no layer around the card, so no
                // full-screen offscreen buffer during the fade. The card has its own entrance.
                .drawBehind { drawRect(scrimColor, alpha = scrimAlpha.value) }
                .tvPointerClick(hoverHighlight = false, onClick = onDismiss)
                .imePadding()
                .padding(horizontal = 48.dp, vertical = 22.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .width(560.dp)
                    .heightIn(max = maxHeight)
                    .suppressSelectKeyUp(enabled = suppressFirstKeyUp)
                    .focusRestorer()
                    .focusGroup()
                    .graphicsLayer {
                        alpha = sheetAlpha.value
                        translationY = sheetOffsetY.value
                    }
                    .clip(FranklinShapes.Dialog)
                    .background(colors.surface)
                    .border(1.dp, colors.outlineStrong, FranklinShapes.Dialog)
                    .pointerInput(Unit) { detectTapGestures { /* consume clicks inside sheet */ } }
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    content = content,
                )
            }
        }
    }
}

/** One selectable option in [FranklinSingleChoiceDialog] or [FranklinMultiChoiceDialog]. */
@Immutable
data class FranklinChoiceOption<T>(
    val value: T,
    val title: String,
    val subtitle: String? = null,
    val trailingText: String? = null,
    val enabled: Boolean = true,
)

/**
 * Canonical single-choice TV dialog (Paper `04 · TV Settings`, "Single-choice dialog").
 * Opens focused directly on the currently selected option (or the first option when none matches),
 * uses `LazyColumn` with `key` + `contentType` + `focusRestorer()`, and closes on selection.
 */
@Composable
fun <T> FranklinSingleChoiceDialog(
    title: String,
    options: List<FranklinChoiceOption<T>>,
    selectedValue: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    width: Dp = FranklinDialogDefaults.Width,
) {
    val initialIndex = remember(options, selectedValue) {
        options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val initialFocus = remember { FocusRequester() }

    FranklinDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        width = width,
        contentInset = 0.dp,
        modifier = modifier,
    ) {
        FranklinInitialFocusEffect(requester = initialFocus, enabled = options.isNotEmpty())
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .focusRestorer(initialFocus),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(
                items = options,
                key = { index, option -> "${index}_${option.value?.toString() ?: "null"}" },
                contentType = { _, _ -> "choice_option" },
            ) { index, option ->
                FranklinChoiceRow(
                    title = option.title,
                    subtitle = option.subtitle,
                    trailingText = option.trailingText,
                    selected = option.value == selectedValue,
                    enabled = option.enabled,
                    position = FranklinShapes.groupPosition(index, options.size),
                    onClick = {
                        onSelect(option.value)
                        onDismiss()
                    },
                    modifier = if (index == initialIndex) Modifier.focusRequester(initialFocus) else Modifier,
                )
            }
        }
    }
}

/**
 * Canonical multi-choice TV dialog with checkboxes and connected Cancel / Confirm action buttons.
 */
@Composable
fun <T> FranklinMultiChoiceDialog(
    title: String,
    options: List<FranklinChoiceOption<T>>,
    selectedValues: Set<T>,
    onConfirm: (Set<T>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    confirmLabel: String = "Done",
    cancelLabel: String = "Cancel",
    width: Dp = FranklinDialogDefaults.Width,
) {
    var draft by remember(selectedValues) { mutableStateOf(selectedValues) }
    val firstFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }

    FranklinDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        width = width,
        contentInset = 0.dp,
        modifier = modifier,
    ) {
        FranklinInitialFocusEffect(
            requester = if (options.isNotEmpty()) firstFocus else confirmFocus,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .focusRestorer(firstFocus),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(
                items = options,
                key = { index, option -> "${index}_${option.value?.toString() ?: "null"}" },
                contentType = { _, _ -> "multi_choice_option" },
            ) { index, option ->
                val checked = option.value in draft
                FranklinChoiceRow(
                    title = option.title,
                    subtitle = option.subtitle,
                    trailingText = option.trailingText,
                    selected = checked,
                    multiSelect = true,
                    enabled = option.enabled,
                    position = FranklinShapes.groupPosition(index, options.size),
                    onClick = {
                        draft = if (checked) draft - option.value else draft + option.value
                    },
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
        FranklinButtonGroup(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = FranklinDialogDefaults.ContentInset,
                    end = FranklinDialogDefaults.ContentInset,
                    bottom = FranklinDialogDefaults.ContentInset,
                ),
            fallbackFocus = confirmFocus,
        ) {
            FranklinConnectedButton(
                text = cancelLabel,
                position = FranklinShapes.GroupPosition.First,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            FranklinConnectedButton(
                text = confirmLabel,
                position = FranklinShapes.GroupPosition.Last,
                onClick = { onConfirm(draft) },
                selected = true,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(confirmFocus),
            )
        }
    }
}

/**
 * Canonical single-field / password TV input dialog (Wi-Fi passphrase, device rename, URL/PIN).
 *
 * Follows the official Compose 1.13 + Android TV text-input & focus guides:
 * - Requests focus **inside** the Dialog's own window once `LocalWindowInfo.current.isWindowFocused`
 *   becomes true, opening the on-screen keyboard cleanly without `delay(...)` hacks.
 * - Uses [FranklinTextField] backed by [TextFieldState] / [BasicSecureTextField] with proper
 *   [KeyboardType.Password] + `autoCorrectEnabled = false` when [isPassword] is true.
 * - Pressing Done (✓) on the IME or pressing the primary button both run [validate]: invalid input
 *   displays the inline error, keeps the dialog open, and clears the error automatically on edit.
 * - Pressing Back while the IME is open closes the IME while keeping focus on the input; a second
 *   Back dismisses the dialog cleanly.
 * - D-pad Down from the input lands cleanly on the primary action button (`fallbackFocus`), while
 *   Left moves to Cancel.
 */
@Composable
fun FranklinTextInputDialog(
    title: String,
    body: String,
    primaryLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String = "Cancel",
    initialValue: String = "",
    /** Key to reset default input state, validation state, and re-focus (e.g. SSID or device address). */
    resetKey: Any? = title,
    state: TextFieldState = remember(resetKey) { TextFieldState(initialText = initialValue) },
    placeholder: String? = null,
    prefixText: String? = null,
    isPassword: Boolean = false,
    showPasswordToggle: Boolean = isPassword,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = if (isPassword) {
        KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        )
    } else {
        KeyboardOptions(imeAction = ImeAction.Done)
    },
    /** Return a user-facing error message to block submit, or null when valid. */
    validate: (String) -> String? = { null },
    destructive: Boolean = false,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val fieldFocus = remember { FocusRequester() }
    var error by remember(resetKey) { mutableStateOf<String?>(null) }
    var failedText by remember(resetKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(state, resetKey) {
        snapshotFlow { state.text.toString() }
            .collect { current ->
                if (error != null && current != failedText) {
                    error = null
                    failedText = null
                }
            }
    }

    fun submit() {
        val text = state.text.toString()
        val problem = validate(text)
        if (problem != null) {
            failedText = state.text.toString()
            error = problem
            runCatching { fieldFocus.requestFocus() }
            return
        }
        keyboardController?.hide()
        onConfirm(text)
    }

    FranklinDialogOverlay(
        title = title,
        body = body,
        primaryLabel = primaryLabel,
        onPrimary = ::submit,
        secondaryLabel = secondaryLabel,
        onSecondary = {
            keyboardController?.hide()
            onDismiss()
        },
        destructive = destructive,
        extraContent = {
            FranklinInitialFocusEffect(
                requester = fieldFocus,
                key = resetKey,
                onFocused = { keyboardController?.show() },
            )
            FranklinTextField(
                state = state,
                placeholder = placeholder,
                prefixText = prefixText,
                error = error,
                isPassword = isPassword,
                showPasswordToggle = showPasswordToggle,
                inputTransformation = inputTransformation,
                keyboardOptions = keyboardOptions,
                onKeyboardAction = KeyboardActionHandler { submit() },
                modifier = modifier
                    .fillMaxWidth()
                    .focusRequester(fieldFocus),
            )
        },
    )
}
