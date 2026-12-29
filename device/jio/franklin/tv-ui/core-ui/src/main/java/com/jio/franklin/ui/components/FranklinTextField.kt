package com.jio.franklin.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/**
 * Canonical single-line TV text field built on Compose 1.13 state-based [BasicTextField] /
 * [BasicSecureTextField] (Paper `System · 04 TV Keyboard`: 50dp field, `radius-md` corners,
 * optional label above, optional error line below).
 *
 * Visual contract (preserved across all Franklin apps):
 * - Resting: `surfaceContainerLow` well (`outline`/error border when [error] is shown).
 * - Focused: filled `primary` (white) surface with `onPrimary` text & cursor, matching every
 *   other focusable control on the TV.
 * - Password mode ([isPassword]): uses [BasicSecureTextField] with [TextObfuscationMode.RevealLastTyped]
 *   (or [TextObfuscationMode.Visible] when revealed), explicitly enforces [KeyboardType.Password]
 *   and `autoCorrectEnabled = false` so the TV IME switches to password layout, and optionally
 *   places a compact [FranklinIconButton] eye toggle right beside the field (reachable via D-pad
 *   Right from the end of the text, keeping vertical height minimal above the on-screen keyboard).
 * - TV form mode ([requireOkToEdit]): wraps the field in a focusable TV [Surface] so scrolling
 *   past form fields with D-pad Up/Down never pops open the keyboard until the user presses OK;
 *   pressing Back/Escape exits edit mode and returns focus to the field wrapper without leaving
 *   the screen.
 */
@Composable
fun FranklinTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    prefixText: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    showPasswordToggle: Boolean = isPassword,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = if (isPassword) {
        PasswordKeyboardOptions
    } else {
        DefaultKeyboardOptions
    },
    onKeyboardAction: KeyboardActionHandler? = null,
    interactionSource: MutableInteractionSource? = null,
    leadingIcon: ImageVector? = null,
    trailingText: String? = null,
    compact: Boolean = false,
    pill: Boolean = false,
    requireOkToEdit: Boolean = false,
    onEditingChanged: ((Boolean) -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val keyboardController = LocalSoftwareKeyboardController.current
    val fieldShape = if (compact || pill) CircleShape else FranklinShapes.Field
    val fieldHeight = when {
        compact -> FranklinButtonSize.Compact.height
        pill -> SearchPillHeight
        else -> FieldHeight
    }
    val horizontalPad = when {
        compact -> FranklinButtonSize.Compact.horizontalPadding
        pill -> 16.dp
        else -> 18.dp
    }
    val textStyle = when {
        compact -> typography.buttonCompact
        pill -> typography.body
        else -> typography.rowTitle
    }

    val effectiveKeyboardOptions = remember(isPassword, keyboardOptions) {
        if (isPassword) {
            keyboardOptions.copy(
                keyboardType = if (keyboardOptions.keyboardType == KeyboardType.Text ||
                    keyboardOptions.keyboardType == KeyboardType.Unspecified
                ) {
                    KeyboardType.Password
                } else {
                    keyboardOptions.keyboardType
                },
                autoCorrectEnabled = false,
            )
        } else {
            keyboardOptions
        }
    }

    var passwordVisible by remember(isPassword) { mutableStateOf(false) }

    // TV form mode: outer surface holds focus while browsing; OK activates the inner text field.
    var isEditing by remember(requireOkToEdit) { mutableStateOf(!requireOkToEdit) }
    val latestOnEditingChanged by rememberUpdatedState(onEditingChanged)
    fun setEditing(next: Boolean) {
        if (isEditing != next) {
            isEditing = next
            latestOnEditingChanged?.invoke(next)
        }
    }
    val innerFocus = remember { FocusRequester() }
    val wrapperFocus = remember { FocusRequester() }
    var restoreWrapperFocusNonce by remember { mutableIntStateOf(0) }
    val fieldInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val fieldFocused by fieldInteraction.collectIsFocusedAsState()
    val wrapperInteraction = remember { MutableInteractionSource() }
    val wrapperFocused by wrapperInteraction.collectIsFocusedAsState()
    val visuallyFocused = if (requireOkToEdit) (wrapperFocused || fieldFocused) else fieldFocused

    if (requireOkToEdit && isEditing) {
        FranklinInitialFocusEffect(
            requester = innerFocus,
            key = isEditing,
            onFocused = { keyboardController?.show() },
        )
    }
    LaunchedEffect(restoreWrapperFocusNonce) {
        if (restoreWrapperFocusNonce > 0 && requireOkToEdit && !isEditing) {
            withFrameNanos {}
            runCatching { wrapperFocus.requestFocus() }
        }
    }

    val containerColor = if (visuallyFocused) colors.primary else colors.surfaceContainerLow
    val contentColor = when {
        !enabled -> colors.onSurfaceMuted
        visuallyFocused -> colors.onPrimary
        else -> colors.onSurface
    }

    val resolvedTextStyle = textStyle.copy(
        color = contentColor,
        textDirection = if (prefixText == null) TextDirection.Content else TextDirection.Ltr,
    )
    val decorator = TextFieldDecorator { innerTextField ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(fieldHeight)
                .clip(fieldShape)
                .background(containerColor)
                .then(
                    if (error != null && !visuallyFocused) {
                        Modifier.border(1.dp, colors.error, fieldShape)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = horizontalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (visuallyFocused || state.text.isNotEmpty()) contentColor else colors.onSurfaceMuted,
                    modifier = Modifier.size(if (compact) 14.dp else if (pill) 16.dp else 18.dp),
                )
            }
            if (prefixText != null) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (prefixText.isNotEmpty()) {
                            Text(
                                text = prefixText,
                                style = textStyle,
                                color = if (visuallyFocused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.text.isEmpty() && placeholder != null) {
                                Text(
                                    text = placeholder,
                                    style = textStyle,
                                    color = if (visuallyFocused) colors.onPrimary.copy(alpha = 0.58f) else colors.onSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = textStyle,
                            color = if (visuallyFocused) colors.onPrimary.copy(alpha = 0.58f) else colors.onSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            }
            if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    style = typography.monoValue,
                    color = if (visuallyFocused) colors.onPrimary.copy(alpha = 0.56f) else colors.onSurfaceMuted,
                    maxLines = 1,
                )
            }
        }
    }

    val exitEditMode = {
        setEditing(false)
        keyboardController?.hide()
        restoreWrapperFocusNonce++
        Unit
    }

    val effectiveActionHandler = KeyboardActionHandler { performDefaultAction ->
        val wasEditing = requireOkToEdit && isEditing
        if (wasEditing) {
            setEditing(false)
            keyboardController?.hide()
        }
        if (onKeyboardAction != null) {
            onKeyboardAction.onKeyboardAction(performDefaultAction)
        } else {
            performDefaultAction()
            if (wasEditing) restoreWrapperFocusNonce++
        }
    }

    val fieldModifier = if (requireOkToEdit) {
        Modifier
            .fillMaxWidth()
            .focusProperties { canFocus = isEditing }
            .focusRequester(innerFocus)
            .onFocusChanged {
                if (!it.isFocused && isEditing) {
                    setEditing(false)
                    keyboardController?.hide()
                }
            }
            .onPreviewKeyEvent { event ->
                if (isEditing && (event.key == Key.Back || event.key == Key.Escape)) {
                    if (event.type == KeyEventType.KeyUp) exitEditMode()
                    true
                } else {
                    false
                }
            }
    } else {
        Modifier.fillMaxWidth()
    }

    // The caller's modifier goes on the root and nowhere else, so size modifiers (`width`,
    // `weight`, `fillMaxWidth`) size the whole field in the caller's layout. A focus requester or
    // key handler in it still reaches the field: the field is the first focus target under the
    // root. Without a width from the caller the field fills the width it is offered, as before.
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) {
            Text(
                text = label,
                style = typography.sectionTitle,
                color = colors.focusSurface,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val fieldContent: @Composable () -> Unit = {
                if (isPassword) {
                    BasicSecureTextField(
                        state = state,
                        modifier = fieldModifier,
                        enabled = enabled,
                        inputTransformation = inputTransformation,
                        textStyle = resolvedTextStyle,
                        keyboardOptions = effectiveKeyboardOptions,
                        onKeyboardAction = effectiveActionHandler,
                        interactionSource = fieldInteraction,
                        cursorBrush = SolidColor(contentColor),
                        decorator = decorator,
                        textObfuscationMode = if (passwordVisible) {
                            TextObfuscationMode.Visible
                        } else {
                            TextObfuscationMode.RevealLastTyped
                        },
                    )
                } else {
                    BasicTextField(
                        state = state,
                        modifier = fieldModifier,
                        enabled = enabled,
                        inputTransformation = inputTransformation,
                        textStyle = resolvedTextStyle,
                        keyboardOptions = effectiveKeyboardOptions,
                        onKeyboardAction = effectiveActionHandler,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        interactionSource = fieldInteraction,
                        cursorBrush = SolidColor(contentColor),
                        decorator = decorator,
                    )
                }
            }

            if (requireOkToEdit) {
                Surface(
                    onClick = { setEditing(true) },
                    enabled = enabled,
                    interactionSource = wrapperInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(wrapperFocus)
                        .tvPointerClick(
                            enabled = enabled && !isEditing,
                            shape = fieldShape,
                            onClick = { setEditing(true) },
                        ),
                    shape = ClickableSurfaceDefaults.shape(fieldShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        pressedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        contentColor = contentColor,
                        focusedContentColor = contentColor,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border.None,
                        focusedBorder = Border.None,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                ) {
                    fieldContent()
                }
            } else {
                Box(modifier = Modifier.weight(1f)) {
                    fieldContent()
                }
            }

            if (isPassword && showPasswordToggle) {
                FranklinIconButton(
                    icon = if (passwordVisible) FranklinIcons.Eye else FranklinIcons.EyeOff,
                    contentDescription = if (passwordVisible) "Hide password" else "Show password",
                    onClick = { passwordVisible = !passwordVisible },
                    size = if (compact) FranklinButtonSize.Compact else FranklinButtonSize.Regular,
                    enabled = enabled,
                )
            }
        }
        if (!error.isNullOrBlank()) {
            Text(
                text = error,
                style = typography.caption,
                color = colors.error,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

/**
 * Conforming value-based overload backed by [rememberTextFieldState] (per official Compose 1.13
 * migration guide) so existing `value`/`onValueChange` call sites work with zero deprecation
 * warnings while adopting state-based text fields incrementally.
 */
@Composable
fun FranklinTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    prefixText: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    showPasswordToggle: Boolean = isPassword,
    keyboardOptions: KeyboardOptions = if (isPassword) {
        PasswordKeyboardOptions
    } else {
        DefaultKeyboardOptions
    },
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    interactionSource: MutableInteractionSource? = null,
    leadingIcon: ImageVector? = null,
    trailingText: String? = null,
    compact: Boolean = false,
    pill: Boolean = false,
    requireOkToEdit: Boolean = false,
    onEditingChanged: ((Boolean) -> Unit)? = null,
) {
    val state = rememberTextFieldState(initialText = value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestActions by rememberUpdatedState(keyboardActions)
    val lastEmitted = remember { arrayOf<String?>(null) }

    LaunchedEffect(value) {
        if (value != lastEmitted[0] && state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { text ->
                lastEmitted[0] = text
                latestOnValueChange(text)
            }
    }

    val actionHandler = remember(keyboardOptions.imeAction) {
        KeyboardActionHandler { performDefaultAction ->
            val actions = latestActions
            val scope = object : androidx.compose.foundation.text.KeyboardActionScope {
                override fun defaultKeyboardAction(imeAction: ImeAction) = performDefaultAction()
            }
            val callback = when (keyboardOptions.imeAction) {
                ImeAction.Done -> actions.onDone
                ImeAction.Go -> actions.onGo
                ImeAction.Next -> actions.onNext
                ImeAction.Previous -> actions.onPrevious
                ImeAction.Search -> actions.onSearch
                ImeAction.Send -> actions.onSend
                else -> actions.onDone
            }
            if (callback != null) {
                scope.callback()
            } else {
                performDefaultAction()
            }
        }
    }

    FranklinTextField(
        state = state,
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        prefixText = prefixText,
        error = error,
        enabled = enabled,
        isPassword = isPassword,
        showPasswordToggle = showPasswordToggle,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = actionHandler,
        interactionSource = interactionSource,
        leadingIcon = leadingIcon,
        trailingText = trailingText,
        compact = compact,
        pill = pill,
        requireOkToEdit = requireOkToEdit,
        onEditingChanged = onEditingChanged,
    )
}

/** Height of [FranklinTextField] (Paper TV keyboard field). */
private val FieldHeight = 50.dp

/** Height of [FranklinTextField] when `pill = true` (Paper `16 · Search` 40dp search pill). */
private val SearchPillHeight = 40.dp

private val DefaultKeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
private val PasswordKeyboardOptions = KeyboardOptions(
    keyboardType = KeyboardType.Password,
    autoCorrectEnabled = false,
    imeAction = ImeAction.Done,
)
