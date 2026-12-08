package com.nuvio.tv.ui.screens.profile

import android.graphics.Rect
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.tv.material3.Text
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.ProfileAvatarCircle

internal const val ProfilePinLength = 4

/** What the PIN screen is asking for. */
internal sealed interface ProfilePinOverlayState {
    val profile: UserProfile

    data class Unlock(override val profile: UserProfile) : ProfilePinOverlayState
    data class Set(override val profile: UserProfile, val currentPin: String? = null) : ProfilePinOverlayState
    data class VerifyCurrentForChange(override val profile: UserProfile) : ProfilePinOverlayState
    data class VerifyCurrentForRemove(override val profile: UserProfile) : ProfilePinOverlayState
    data class VerifyCurrentForDelete(override val profile: UserProfile) : ProfilePinOverlayState
}

private enum class ProfilePinEntryStage { Create, Confirm }

private data class KeyboardVisibilityState(val isVisible: Boolean, val bottomPx: Int)

/** Paper `Profiles · PIN`: avatar, title, four boxes. */
private val PinAvatarSize = 72.dp
private val PinBoxWidth = 56.dp
private val PinBoxHeight = 64.dp
private val PinBoxGap = 10.dp
private val PinDotSize = 12.dp
private val PinCaretHeight = 24.dp
private val PinTextMaxWidth = 560.dp

/** The PIN screen on its own, over whatever is showing (Watch stats asks for a profile's PIN). */
@Composable
internal fun ProfileUnlockDialog(
    profile: UserProfile,
    isWorking: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(FranklinTheme.colors.surface)) {
            ProfilePinOverlay(
                state = ProfilePinOverlayState.Unlock(profile),
                avatarImageUrl = profile.avatarUrl?.takeIf { it.isNotBlank() },
                isWorking = isWorking,
                errorMessage = errorMessage,
                onClearError = onClearError,
                onDismiss = onDismiss,
                onSubmit = onSubmit,
            )
        }
    }
}

/**
 * Full-screen PIN entry (Paper `Profiles · PIN`). Digits come from the remote's number keys or
 * the on-screen number pad, through a hidden number field that is the screen's only focusable.
 * Setting a PIN asks for it twice; every other state submits the four digits once.
 */
@Composable
internal fun ProfilePinOverlay(
    state: ProfilePinOverlayState,
    avatarImageUrl: String?,
    isWorking: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val density = LocalDensity.current
    val keyboardState = rememberKeyboardVisibilityState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember(state) { FocusRequester() }
    val isSingleEntryMode = state !is ProfilePinOverlayState.Set
    var pin by remember(state) { mutableStateOf("") }
    var draftPin by remember(state) { mutableStateOf<String?>(null) }
    var entryStage by remember(state) { mutableStateOf(ProfilePinEntryStage.Create) }
    var internalErrorMessage by remember(state) { mutableStateOf<String?>(null) }
    var isInputFocused by remember(state) { mutableStateOf(false) }
    val shakeOffset = remember(state) { Animatable(0f) }
    val caretAlpha by rememberInfiniteTransition(label = "pinCaret").animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(520), repeatMode = RepeatMode.Reverse),
        label = "pinCaretAlpha"
    )
    val resolvedErrorMessage = if (isSingleEntryMode) errorMessage else internalErrorMessage ?: errorMessage
    val isErrorState = !resolvedErrorMessage.isNullOrEmpty()
    val mismatchMessage = stringResource(R.string.profile_pin_overlay_mismatch)
    // The number pad covers the lower half: the content moves up above it.
    val keyboardInset = if (keyboardState.isVisible) with(density) { keyboardState.bottomPx.toDp() } else 0.dp

    // The hidden PIN field is the overlay's only focusable, so focus always returns to it. It does
    // not open the keyboard on focus (that reopened it right after Back closed it, so Back could
    // never leave the overlay); the keyboard opens with the overlay and on OK instead. Back while
    // the keyboard is open only closes it, as the keyboard handles that key itself.
    BackHandler(onBack = onDismiss)

    suspend fun playErrorAnimation() {
        shakeOffset.snapTo(0f)
        listOf(-22f, 18f, -14f, 10f, -6f, 0f).forEach { offset ->
            shakeOffset.animateTo(offset, animationSpec = tween(42))
        }
    }

    LaunchedEffect(state) {
        repeat(2) { withFrameNanos { } }
        runCatching { focusRequester.requestFocus() }
        keyboardController?.show()
    }

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrEmpty()) {
            pin = ""
            playErrorAnimation()
        }
    }

    LaunchedEffect(pin, entryStage, isWorking) {
        if (pin.length != ProfilePinLength || isWorking) return@LaunchedEffect
        // Clear pin before dispatching so the effect can't re-trigger with the
        // same input after isWorking flips back to false at the end of the RPC.
        if (isSingleEntryMode) {
            val submitted = pin
            pin = ""
            onSubmit(submitted)
        } else if (entryStage == ProfilePinEntryStage.Create) {
            draftPin = pin
            pin = ""
            internalErrorMessage = null
            entryStage = ProfilePinEntryStage.Confirm
        } else if (draftPin == pin) {
            val submitted = pin
            pin = ""
            onSubmit(submitted)
        } else {
            pin = ""
            draftPin = null
            entryStage = ProfilePinEntryStage.Create
            internalErrorMessage = mismatchMessage
            playErrorAnimation()
        }
    }

    fun onDigitsChanged(value: String) {
        pin = value
        if (!errorMessage.isNullOrEmpty()) onClearError()
        if (!isSingleEntryMode) internalErrorMessage = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    runCatching { focusRequester.requestFocus() }
                    keyboardController?.show()
                }
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action != AndroidKeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (native.keyCode) {
                    AndroidKeyEvent.KEYCODE_BACK,
                    AndroidKeyEvent.KEYCODE_ESCAPE -> {
                        onDismiss()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        runCatching { focusRequester.requestFocus() }
                        keyboardController?.show()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DEL,
                    AndroidKeyEvent.KEYCODE_CLEAR -> {
                        if (!isWorking && pin.isNotEmpty()) onDigitsChanged(pin.dropLast(1))
                        true
                    }
                    else -> {
                        val digit = keyCodeToDigit(native.keyCode)
                        if (digit != null && !isWorking && pin.length < ProfilePinLength) {
                            onDigitsChanged(pin + digit)
                            true
                        } else {
                            false
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val headingText = when {
            state is ProfilePinOverlayState.Unlock -> stringResource(R.string.profile_pin_overlay_unlock_heading, state.profile.name)
            state is ProfilePinOverlayState.VerifyCurrentForChange -> stringResource(R.string.profile_pin_overlay_change_verify_heading, state.profile.name)
            state is ProfilePinOverlayState.VerifyCurrentForRemove -> stringResource(R.string.profile_pin_overlay_remove_verify_heading, state.profile.name)
            state is ProfilePinOverlayState.VerifyCurrentForDelete -> stringResource(R.string.profile_pin_overlay_delete_verify_heading, state.profile.name)
            entryStage == ProfilePinEntryStage.Confirm -> stringResource(R.string.profile_pin_overlay_confirm_heading)
            else -> stringResource(R.string.profile_pin_overlay_set_heading, state.profile.name)
        }
        val supportText = when {
            !resolvedErrorMessage.isNullOrEmpty() -> resolvedErrorMessage
            isWorking && isSingleEntryMode -> stringResource(R.string.profile_pin_verifying)
            isWorking -> stringResource(R.string.action_saving)
            state is ProfilePinOverlayState.Unlock -> stringResource(R.string.profile_pin_overlay_unlock_support)
            state is ProfilePinOverlayState.VerifyCurrentForChange -> stringResource(R.string.profile_pin_overlay_change_verify_support)
            state is ProfilePinOverlayState.VerifyCurrentForRemove -> stringResource(R.string.profile_pin_overlay_remove_verify_support)
            state is ProfilePinOverlayState.VerifyCurrentForDelete -> stringResource(R.string.profile_pin_overlay_delete_verify_support)
            entryStage == ProfilePinEntryStage.Confirm -> stringResource(R.string.profile_pin_overlay_confirm_support)
            else -> stringResource(R.string.profile_pin_overlay_set_support)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = FranklinLayout.ScreenMarginHorizontal)
                .padding(
                    top = if (keyboardState.isVisible) FranklinLayout.ContentTop else 0.dp,
                    bottom = keyboardInset
                ),
            verticalArrangement = if (keyboardState.isVisible) Arrangement.Top else Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Room is short above the number pad: the avatar gives way to the boxes.
            if (!keyboardState.isVisible) {
                ProfileAvatarCircle(
                    name = state.profile.name,
                    colorHex = state.profile.avatarColorHex,
                    size = PinAvatarSize,
                    avatarImageUrl = avatarImageUrl
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
            Text(
                text = headingText,
                style = typography.screenTitle,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = PinTextMaxWidth)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = supportText,
                style = typography.body,
                color = if (isErrorState) colors.error else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = PinTextMaxWidth)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            Spacer(modifier = Modifier.height(28.dp))
            ProfilePinBoxes(
                value = pin,
                isWorking = isWorking,
                isErrorState = isErrorState,
                isInputFocused = isInputFocused,
                caretAlpha = caretAlpha,
                modifier = Modifier.graphicsLayer { translationX = shakeOffset.value }
            )
            if (isSingleEntryMode) {
                Spacer(modifier = Modifier.height(28.dp))
                Text(
                    text = stringResource(R.string.profile_pin_overlay_forgot_hint),
                    style = typography.caption,
                    color = colors.onSurfaceMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = PinTextMaxWidth)
                )
            }
        }

        if (!keyboardState.isVisible) {
            Text(
                text = stringResource(R.string.profile_pin_overlay_back_hint),
                style = typography.caption,
                color = colors.onSurfaceMuted,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = FranklinLayout.ScreenMarginBottom)
            )
        }

        val pinFieldLabel = stringResource(R.string.profile_pin_enter)
        BasicTextField(
            value = pin,
            onValueChange = { value ->
                if (!isWorking) onDigitsChanged(value.filter(Char::isDigit).take(ProfilePinLength))
            },
            modifier = Modifier
                .size(1.dp)
                .graphicsLayer { alpha = 0f }
                .semantics { contentDescription = pinFieldLabel }
                .focusRequester(focusRequester)
                .onFocusChanged { isInputFocused = it.isFocused },
            singleLine = true,
            textStyle = TextStyle(color = colors.surface.copy(alpha = 0f)),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
                showKeyboardOnFocus = false
            ),
            cursorBrush = SolidColor(colors.surface.copy(alpha = 0f))
        )
    }
}

/** Four boxes: filled ones show a dot, the next one takes the white focus fill with a caret. */
@Composable
private fun ProfilePinBoxes(
    value: String,
    isWorking: Boolean,
    isErrorState: Boolean,
    isInputFocused: Boolean,
    caretAlpha: Float,
    modifier: Modifier = Modifier
) {
    val colors = FranklinTheme.colors
    // Digits always read left to right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(PinBoxGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(ProfilePinLength) { index ->
                val isFilled = index < value.length
                val isActive = index == value.length && isInputFocused && !isWorking && !isErrorState
                val container by animateColorAsState(
                    targetValue = when {
                        isErrorState -> colors.errorSurface
                        isActive -> colors.primary
                        isFilled -> colors.surfaceContainerHigh
                        else -> colors.surfaceContainerLow
                    },
                    animationSpec = FranklinMotion.fastEffects(),
                    label = "pinBoxContainer"
                )
                Box(
                    modifier = Modifier
                        .width(PinBoxWidth)
                        .height(PinBoxHeight)
                        .clip(FranklinShapes.Field)
                        .background(container)
                        .then(
                            if (!isFilled && !isActive) {
                                Modifier.border(
                                    1.dp,
                                    if (isErrorState) colors.error else colors.outline,
                                    FranklinShapes.Field
                                )
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isFilled -> Box(
                            modifier = Modifier
                                .size(PinDotSize)
                                .clip(CircleShape)
                                .background(if (isErrorState) colors.error else colors.onSurface)
                        )
                        isActive -> Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(PinCaretHeight)
                                .graphicsLayer { alpha = caretAlpha }
                                .background(colors.onPrimary)
                        )
                    }
                }
            }
        }
    }
}

private fun keyCodeToDigit(keyCode: Int): Char? = when (keyCode) {
    in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> '0' + (keyCode - AndroidKeyEvent.KEYCODE_0)
    in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> '0' + (keyCode - AndroidKeyEvent.KEYCODE_NUMPAD_0)
    else -> null
}

@Composable
private fun rememberKeyboardVisibilityState(): KeyboardVisibilityState {
    val view = LocalView.current
    var state by remember(view) { mutableStateOf(KeyboardVisibilityState(isVisible = false, bottomPx = 0)) }

    DisposableEffect(view) {
        val rect = Rect()
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            view.getWindowVisibleDisplayFrame(rect)
            val rootHeight = view.rootView.height
            val obscuredHeight = (rootHeight - rect.height()).coerceAtLeast(0)
            val rootInsets = ViewCompat.getRootWindowInsets(view)
            val imeInsets = rootInsets?.getInsets(WindowInsetsCompat.Type.ime())
            val imeVisible = rootInsets?.isVisible(WindowInsetsCompat.Type.ime()) == true
            val threshold = (rootHeight * 0.12f).toInt()
            val keyboardVisible = imeVisible || obscuredHeight > threshold
            val bottomPx = when {
                imeVisible && imeInsets != null -> imeInsets.bottom
                keyboardVisible -> obscuredHeight
                else -> 0
            }
            state = KeyboardVisibilityState(isVisible = keyboardVisible, bottomPx = bottomPx)
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        listener.onGlobalLayout()
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
    return state
}
