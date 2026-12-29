package com.jio.franklin.ime

import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private enum class ShiftMode { Off, Once, CapsLock }
private enum class KeyboardPage { Letters, Symbols1, Symbols2 }

private data class KeyboardState(
    val row: Int = 0,
    val col: Int = 1, // Start on 'q' / '1'
    val shiftMode: ShiftMode = ShiftMode.Off,
    val page: KeyboardPage = KeyboardPage.Letters,
    val imeAction: Int = EditorInfo.IME_ACTION_DONE,
    val quickKey: String = ".com",
    val sessionId: Int = 0,
) {
    val isUppercase: Boolean get() = page == KeyboardPage.Letters && shiftMode != ShiftMode.Off
}

/**
 * Full-featured Jetpack Compose for TV Monochrome Graphite Keyboard IME (`FranklinKeyboard`).
 *
 * Follows official Android TV InputMethodService architecture:
 * - onEvaluateFullscreenMode() = false (no fullscreen ExtractEditText box on TV)
 * - Transparent floating window over the active app UI
 * - Handles D-pad, OK/Enter, Backspace, and key-repeat directly in onKeyDown()/onKeyUp()
 * - 3 pages covering 100% of printable ASCII + common symbols:
 *   Letters (3-state Shift: Off -> Once -> CapsLock), Symbols1 (123), Symbols2 (#+=)
 * - Cursor Left/Right navigation, Hide Keyboard, Clear, Voice trigger, and dynamic IME Action icon.
 */
class FranklinKeyboardService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val kbState = MutableStateFlow(KeyboardState())
    private val dictationUi = MutableStateFlow<DictationUi?>(null)
    private val dictationLevel = MutableStateFlow(0f)
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val clearMessage = Runnable { if (dictationUi.value?.listening == false) dictationUi.value = null }
    private var dictationPrefix = ""
    private lateinit var dictation: Dictation

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        dictation = Dictation(
            context = this,
            onUi = { ui ->
                dictationUi.value = ui
                handler.removeCallbacks(clearMessage)
                if (ui?.message != null) handler.postDelayed(clearMessage, 2500)
            },
            onLevel = { level -> dictationLevel.value = level },
            onPartial = { text ->
                val ic = currentInputConnection
                if (text.isEmpty()) { ic?.setComposingText("", 1); ic?.finishComposingText() }
                else ic?.setComposingText(dictationPrefix + text, 1)
            },
            onFinal = { text ->
                val ic = currentInputConnection
                ic?.beginBatchEdit()
                ic?.setComposingText("", 1)
                ic?.commitText(dictationPrefix + text, 1)
                ic?.endBatchEdit()
            },
        )
    }

    /** Keyboard mic key: start voice typing, or stop and type what was heard. */
    private fun toggleDictation() {
        if (dictation.active) { dictation.finish(); return }
        val before = currentInputConnection?.getTextBeforeCursor(1, 0)
        dictationPrefix = if (before.isNullOrEmpty() || before.last().isWhitespace()) "" else " "
        dictation.start()
    }

    private fun moveLifecycleTo(target: Lifecycle.State) {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        lifecycleRegistry.currentState = target
    }

    override fun onWindowShown() {
        super.onWindowShown()
        moveLifecycleTo(Lifecycle.State.RESUMED)
    }

    override fun onWindowHidden() {
        dictation.release()
        moveLifecycleTo(Lifecycle.State.CREATED)
        super.onWindowHidden()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        dictation.release()
        moveLifecycleTo(Lifecycle.State.CREATED)
        super.onFinishInputView(finishingInput)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        moveLifecycleTo(Lifecycle.State.RESUMED)
        val inputType = editorInfo?.inputType ?: InputType.TYPE_CLASS_TEXT
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION

        val isPassword = inputClass == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        val isEmailOrUri = inputClass == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI
            )
        val isNumeric = inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE

        val wantsAutoCap = !isPassword && !isEmailOrUri && !isNumeric &&
            ((inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0 ||
                (inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0) &&
            currentInputConnection?.getTextBeforeCursor(1, 0).isNullOrEmpty()

        val action = (editorInfo?.imeOptions ?: EditorInfo.IME_ACTION_DONE) and EditorInfo.IME_MASK_ACTION
        val quick = when {
            isPassword -> "@"
            else -> ".com"
        }

        kbState.update { prev ->
            KeyboardState(
                row = if (restarting) prev.row else 0,
                col = if (restarting) prev.col else 1,
                shiftMode = if (wantsAutoCap) ShiftMode.Once else ShiftMode.Off,
                page = if (isNumeric) KeyboardPage.Symbols1 else KeyboardPage.Letters,
                imeAction = action,
                quickKey = quick,
                sessionId = if (restarting) prev.sessionId else prev.sessionId + 1,
            )
        }
    }

    override fun onCreateInputView(): View {
        moveLifecycleTo(Lifecycle.State.STARTED)

        window?.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            win.decorView.setViewTreeLifecycleOwner(this)
            win.decorView.setViewTreeSavedStateRegistryOwner(this)
        }

        val onKeyClick: (Int, Int) -> Unit = { r, c ->
            kbState.update { it.copy(row = r, col = c) }
            activateKey(r, c)
        }

        return ComposeView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setViewTreeLifecycleOwner(this@FranklinKeyboardService)
            setViewTreeSavedStateRegistryOwner(this@FranklinKeyboardService)
            setContent {
                FranklinTvTheme {
                    val state by kbState.collectAsStateWithLifecycle()
                    FranklinKeyboardUi(
                        state = state,
                        dictationFlow = dictationUi,
                        dictationLevelFlow = dictationLevel,
                        onKeyClick = onKeyClick,
                    )
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!isInputViewShown) {
            return super.onKeyDown(keyCode, event)
        }
        val cur = kbState.value
        val isRepeat = (event?.repeatCount ?: 0) > 0

        // While typing by voice: OK stops and types, Back cancels, D-pad arrows are swallowed so
        // focus cannot escape the active text field mid-dictation.
        if (dictation.active) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (!isRepeat) dictation.finish()
                KeyEvent.KEYCODE_BACK -> if (!isRepeat) dictation.cancel()
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN -> Unit
                else -> return super.onKeyDown(keyCode, event)
            }
            return true
        }

        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val maxCol = maxColForRow(cur.row)
                val nextCol = if (cur.col > 0) cur.col - 1 else maxCol
                kbState.update { it.copy(col = nextCol) }
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val maxCol = maxColForRow(cur.row)
                val nextCol = if (cur.col < maxCol) cur.col + 1 else 0
                kbState.update { it.copy(col = nextCol) }
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                val nextRow = (cur.row - 1).coerceAtLeast(0)
                val nextCol = mapColBetweenRows(cur.row, cur.col, nextRow)
                kbState.update { it.copy(row = nextRow, col = nextCol) }
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val nextRow = (cur.row + 1).coerceAtMost(3)
                val nextCol = mapColBetweenRows(cur.row, cur.col, nextRow)
                kbState.update { it.copy(row = nextRow, col = nextCol) }
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (!isRepeat || isRepeatableKey(cur.row, cur.col)) {
                    activateKey(cur.row, cur.col)
                }
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                deleteBackward()
                true
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                currentInputConnection?.deleteSurroundingText(0, 1)
                true
            }
            KeyEvent.KEYCODE_SPACE -> {
                currentInputConnection?.commitText(" ", 1)
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (!isRepeat) requestHideSelf(0)
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (!isInputViewShown) {
            return super.onKeyUp(keyCode, event)
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_FORWARD_DEL,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_BACK -> true
            else -> super.onKeyUp(keyCode, event)
        }
    }

    private fun isRepeatableKey(row: Int, col: Int): Boolean =
        (row == 0 && col == 11) || // Backspace
            (row == 3 && col == 1) || // Cursor Left
            (row == 3 && col == 2) || // Space
            (row == 3 && col == 3) // Cursor Right

    private fun maxColForRow(row: Int): Int = when (row) {
        0 -> 11 // Mic(0), 10 keys(1..10), Backspace(11)
        1 -> 11 // Shift/#+=(0), 10 keys(1..10), Clear(11)
        2 -> 11 // 123/ABC(0), 10 keys(1..10), Action(11)
        else -> 5 // Hide(0), CursorLeft(1), Space(2), CursorRight(3), QuickKey(4), Action(5)
    }

    private fun mapColBetweenRows(fromRow: Int, fromCol: Int, toRow: Int): Int {
        if (fromRow == toRow) return fromCol
        if (toRow == 3) {
            return when {
                fromCol == 0 -> 0 // Hide
                fromCol in 1..2 -> 1 // Cursor Left
                fromCol in 3..7 -> 2 // Space
                fromCol == 8 -> 3 // Cursor Right
                fromCol in 9..10 -> 4 // QuickKey (.com / @)
                else -> 5 // Action
            }
        }
        if (fromRow == 3) {
            return when (fromCol) {
                0 -> 0
                1 -> 1
                2 -> 5 // center of row 2
                3 -> 8
                4 -> 9
                else -> 11 // Action
            }
        }
        return fromCol.coerceIn(0, maxColForRow(toRow))
    }

    private fun activateKey(row: Int, col: Int) {
        val state = kbState.value
        val r1 = keysRow1(state.page)
        val r2 = keysRow2(state.page)
        val r3 = keysRow3(state.page)

        when (row) {
            0 -> when (col) {
                0 -> toggleDictation()
                11 -> deleteBackward()
                else -> commitChar(r1[col - 1], state)
            }
            1 -> when (col) {
                0 -> when (state.page) {
                    KeyboardPage.Letters -> kbState.update {
                        val nextShift = when (it.shiftMode) {
                            ShiftMode.Off -> ShiftMode.Once
                            ShiftMode.Once -> ShiftMode.CapsLock
                            ShiftMode.CapsLock -> ShiftMode.Off
                        }
                        it.copy(shiftMode = nextShift)
                    }
                    KeyboardPage.Symbols1 -> kbState.update { it.copy(page = KeyboardPage.Symbols2) }
                    KeyboardPage.Symbols2 -> kbState.update { it.copy(page = KeyboardPage.Symbols1) }
                }
                11 -> clearAllText()
                else -> commitChar(r2[col - 1], state)
            }
            2 -> when (col) {
                0 -> kbState.update {
                    val nextPage = if (it.page == KeyboardPage.Letters) KeyboardPage.Symbols1 else KeyboardPage.Letters
                    it.copy(page = nextPage)
                }
                11 -> performDoneAction()
                else -> commitChar(r3[col - 1], state)
            }
            3 -> when (col) {
                0 -> requestHideSelf(0)
                1 -> moveCursor(-1)
                2 -> currentInputConnection?.commitText(" ", 1)
                3 -> moveCursor(+1)
                4 -> currentInputConnection?.commitText(state.quickKey, 1)
                5 -> performDoneAction()
            }
        }
    }

    private fun deleteBackward() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun clearAllText() {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        ic.finishComposingText()
        if (!ic.getSelectedText(0).isNullOrEmpty()) {
            ic.commitText("", 1)
        }
        ic.deleteSurroundingText(10_000, 10_000)
        ic.endBatchEdit()
    }

    /** Moves the text cursor safely via setSelection() so Compose TextField never loses focus at 0/end. */
    private fun moveCursor(delta: Int) {
        val ic = currentInputConnection ?: return
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted != null) {
            val len = extracted.text?.length ?: 0
            val cur = if (delta < 0) {
                minOf(extracted.selectionStart, extracted.selectionEnd)
            } else {
                maxOf(extracted.selectionStart, extracted.selectionEnd)
            }.coerceIn(0, len)
            val next = (cur + delta).coerceIn(0, len)
            ic.setSelection(next, next)
            return
        }
        val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun commitChar(ch: String, state: KeyboardState) {
        val text = if (state.isUppercase) ch.uppercase() else ch
        currentInputConnection?.commitText(text, 1)
        if (state.page == KeyboardPage.Letters && state.shiftMode == ShiftMode.Once) {
            kbState.update { it.copy(shiftMode = ShiftMode.Off) }
        }
    }

    private fun performDoneAction() {
        val action = kbState.value.imeAction
        val performed = if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            currentInputConnection?.performEditorAction(action) ?: false
        } else {
            false
        }
        if (!performed) {
            val fallback = currentInputConnection?.performEditorAction(EditorInfo.IME_ACTION_DONE) ?: false
            if (!fallback) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            }
        }
        if (action != EditorInfo.IME_ACTION_NEXT && action != EditorInfo.IME_ACTION_PREVIOUS) {
            requestHideSelf(0)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        dictation.destroy()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}

private val LettersRow1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
private val Symbols1Row1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val Symbols2Row1 = listOf("`", "|", "\\", "^", "%", "=", "{", "}", "[", "]")

private val LettersRow2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "'")
private val Symbols1Row2 = listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/")
private val Symbols2Row2 = listOf("<", ">", "!", "?", "@", "#", "$", "_", "&", "~")

private val LettersRow3 = listOf("z", "x", "c", "v", "b", "n", "m", ",", ".", "-")
private val Symbols1Row3 = listOf("*", "\"", ":", ";", "!", "?", "~", ",", ".", "=")
private val Symbols2Row3 = listOf("€", "£", "¥", "₹", "°", "©", "®", "™", "/", ":")

private fun keysRow1(page: KeyboardPage) = when (page) {
    KeyboardPage.Letters -> LettersRow1
    KeyboardPage.Symbols1 -> Symbols1Row1
    KeyboardPage.Symbols2 -> Symbols2Row1
}

private fun keysRow2(page: KeyboardPage) = when (page) {
    KeyboardPage.Letters -> LettersRow2
    KeyboardPage.Symbols1 -> Symbols1Row2
    KeyboardPage.Symbols2 -> Symbols2Row2
}

private fun keysRow3(page: KeyboardPage) = when (page) {
    KeyboardPage.Letters -> LettersRow3
    KeyboardPage.Symbols1 -> Symbols1Row3
    KeyboardPage.Symbols2 -> Symbols2Row3
}

private val KeyboardPanelShape = RoundedCornerShape(24.dp)
private val KeyboardKeyShape = RoundedCornerShape(11.dp)

private fun actionIconFor(imeAction: Int): ImageVector = when (imeAction) {
    EditorInfo.IME_ACTION_SEARCH -> FranklinIcons.Search
    EditorInfo.IME_ACTION_NEXT,
    EditorInfo.IME_ACTION_GO,
    EditorInfo.IME_ACTION_SEND -> FranklinIcons.ArrowRight
    EditorInfo.IME_ACTION_DONE -> FranklinIcons.Check
    else -> FranklinIcons.Return
}

@Composable
private fun FranklinKeyboardUi(
    state: KeyboardState,
    dictationFlow: StateFlow<DictationUi?>,
    dictationLevelFlow: StateFlow<Float>,
    onKeyClick: (row: Int, col: Int) -> Unit,
) {
    val colors = FranklinTheme.colors
    val row1 = keysRow1(state.page)
    val row2 = keysRow2(state.page)
    val row3 = keysRow3(state.page)

    val density = LocalDensity.current
    val slideStartPx = with(density) { 28.dp.toPx() }
    val enterAlpha = remember(state.sessionId) { Animatable(0f) }
    val enterOffsetY = remember(state.sessionId) { Animatable(slideStartPx) }

    LaunchedEffect(state.sessionId) {
        launch { enterAlpha.animateTo(1f, FranklinMotion.defaultEffects()) }
        launch { enterOffsetY.animateTo(0f, FranklinMotion.defaultSpatial()) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 22.dp)
            .graphicsLayer {
                alpha = enterAlpha.value
                translationY = enterOffsetY.value
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .width(700.dp)
                .clip(KeyboardPanelShape)
                .background(colors.surfaceContainerLow)
                .border(1.dp, colors.outline, KeyboardPanelShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DictationStripHost(
                dictationFlow = dictationFlow,
                levelFlow = dictationLevelFlow,
            )

            // Row 0: Mic(0) | 10 chars(1..10) | Backspace(11)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MicKeyCell(
                    dictationFlow = dictationFlow,
                    focused = state.row == 0 && state.col == 0,
                    onClick = { onKeyClick(0, 0) },
                )
                row1.forEachIndexed { idx, ch ->
                    val label = if (state.isUppercase) ch.uppercase() else ch
                    ImeKeyCell(
                        label = label,
                        focused = state.row == 0 && state.col == idx + 1,
                        row = 0,
                        col = idx + 1,
                        onKeyClick = onKeyClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                ImeKeyCell(
                    icon = FranklinIcons.Backspace,
                    focused = state.row == 0 && state.col == 11,
                    row = 0,
                    col = 11,
                    onKeyClick = onKeyClick,
                    width = 64.dp,
                    container = colors.surfaceContainerHigh,
                )
            }

            // Row 1: Shift / #+= / 123 (0) | 10 chars(1..10) | Clear(11)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (state.page) {
                    KeyboardPage.Letters -> ImeKeyCell(
                        icon = if (state.shiftMode == ShiftMode.CapsLock) FranklinIcons.ShiftLock else FranklinIcons.Shift,
                        focused = state.row == 1 && state.col == 0,
                        row = 1,
                        col = 0,
                        onKeyClick = onKeyClick,
                        width = 54.dp,
                        container = when (state.shiftMode) {
                            ShiftMode.CapsLock -> colors.secondaryContainer
                            ShiftMode.Once -> colors.surfaceContainerHighest
                            ShiftMode.Off -> colors.surfaceContainerHigh
                        },
                        contentColor = if (state.shiftMode == ShiftMode.CapsLock) colors.secondary else colors.onSurface,
                    )
                    KeyboardPage.Symbols1 -> ImeKeyCell(
                        label = "#+=",
                        focused = state.row == 1 && state.col == 0,
                        row = 1,
                        col = 0,
                        onKeyClick = onKeyClick,
                        width = 54.dp,
                        container = colors.surfaceContainerHigh,
                    )
                    KeyboardPage.Symbols2 -> ImeKeyCell(
                        label = "123",
                        focused = state.row == 1 && state.col == 0,
                        row = 1,
                        col = 0,
                        onKeyClick = onKeyClick,
                        width = 54.dp,
                        container = colors.surfaceContainerHighest,
                    )
                }
                row2.forEachIndexed { idx, ch ->
                    val label = if (state.isUppercase) ch.uppercase() else ch
                    ImeKeyCell(
                        label = label,
                        focused = state.row == 1 && state.col == idx + 1,
                        row = 1,
                        col = idx + 1,
                        onKeyClick = onKeyClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                ImeKeyCell(
                    label = "Clear",
                    focused = state.row == 1 && state.col == 11,
                    row = 1,
                    col = 11,
                    onKeyClick = onKeyClick,
                    width = 64.dp,
                    container = colors.surfaceContainerHigh,
                )
            }

            // Rows 2 & 3 + tall Dynamic IME Action key on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Row 2: 123/ABC(0) | 10 chars(1..10)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ImeKeyCell(
                            label = if (state.page == KeyboardPage.Letters) "123" else "ABC",
                            focused = state.row == 2 && state.col == 0,
                            row = 2,
                            col = 0,
                            onKeyClick = onKeyClick,
                            width = 54.dp,
                            container = if (state.page != KeyboardPage.Letters) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
                        )
                        row3.forEachIndexed { idx, ch ->
                            val label = if (state.isUppercase) ch.uppercase() else ch
                            ImeKeyCell(
                                label = label,
                                focused = state.row == 2 && state.col == idx + 1,
                                row = 2,
                                col = idx + 1,
                                onKeyClick = onKeyClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Row 3: Hide(0) | CursorLeft(1) | Space(2) | CursorRight(3) | QuickKey(4)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ImeKeyCell(
                            icon = FranklinIcons.KeyboardHide,
                            focused = state.row == 3 && state.col == 0,
                            row = 3,
                            col = 0,
                            onKeyClick = onKeyClick,
                            width = 54.dp,
                            container = colors.surfaceContainerHigh,
                        )
                        ImeKeyCell(
                            icon = FranklinIcons.ArrowLeft,
                            focused = state.row == 3 && state.col == 1,
                            row = 3,
                            col = 1,
                            onKeyClick = onKeyClick,
                            width = 48.dp,
                            container = colors.surfaceContainerHigh,
                        )
                        ImeKeyCell(
                            label = "Space",
                            focused = state.row == 3 && state.col == 2,
                            row = 3,
                            col = 2,
                            onKeyClick = onKeyClick,
                            modifier = Modifier.weight(1f),
                            container = colors.surfaceContainer,
                        )
                        ImeKeyCell(
                            icon = FranklinIcons.ArrowRight,
                            focused = state.row == 3 && state.col == 3,
                            row = 3,
                            col = 3,
                            onKeyClick = onKeyClick,
                            width = 48.dp,
                            container = colors.surfaceContainerHigh,
                        )
                        ImeKeyCell(
                            label = state.quickKey,
                            focused = state.row == 3 && state.col == 4,
                            row = 3,
                            col = 4,
                            onKeyClick = onKeyClick,
                            width = 68.dp,
                            container = colors.surfaceContainer,
                        )
                    }
                }

                // Tall Dynamic Action key (focused from row 2 col 11 OR row 3 col 5)
                val actionFocused = (state.row == 2 && state.col == 11) || (state.row == 3 && state.col == 5)
                ImeKeyCell(
                    icon = actionIconFor(state.imeAction),
                    focused = actionFocused,
                    row = 2,
                    col = 11,
                    onKeyClick = onKeyClick,
                    width = 64.dp,
                    height = 92.dp,
                    container = colors.secondaryContainer,
                    contentColor = colors.secondary,
                )
            }
        }
    }
}

@Composable
private fun MicKeyCell(
    dictationFlow: StateFlow<DictationUi?>,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val dictation by dictationFlow.collectAsState()
    val colors = FranklinTheme.colors
    ImeKeyCell(
        icon = FranklinIcons.Mic,
        focused = focused,
        row = 0,
        col = 0,
        onKeyClick = { _, _ -> onClick() },
        width = 54.dp,
        container = if (dictation?.listening == true) VoiceRed else colors.surfaceContainerHigh,
    )
}

@Composable
private fun ImeKeyCell(
    label: String? = null,
    icon: ImageVector? = null,
    focused: Boolean,
    row: Int,
    col: Int,
    onKeyClick: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp = 42.dp,
    container: Color = FranklinTheme.colors.surfaceContainer,
    contentColor: Color = FranklinTheme.colors.onSurface,
) {
    val colors = FranklinTheme.colors
    val bg = if (focused) colors.primary else container
    val fg = if (focused) colors.onPrimary else contentColor
    val sizedModifier = if (width != null) modifier.width(width).height(height) else modifier.height(height)
    val clickAction = remember(onKeyClick, row, col) { { onKeyClick(row, col) } }

    Box(
        modifier = sizedModifier
            .clip(KeyboardKeyShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = clickAction,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(16.dp), tint = fg)
        } else if (label != null) {
            Text(
                text = label,
                style = if (focused) FranklinTheme.typography.rowTitleFocused else FranklinTheme.typography.rowTitle,
                color = fg,
            )
        }
    }
}

private val VoiceRed = Color(0xFFE83929)

@Composable
private fun DictationStripHost(
    dictationFlow: StateFlow<DictationUi?>,
    levelFlow: StateFlow<Float>,
) {
    val ui by dictationFlow.collectAsState()
    if (ui != null) {
        DictationStrip(ui = ui!!, levelFlow = levelFlow)
    }
}

/** Voice typing status above the keys: red dot + Draw-phase RMS level, partial words, and controls. */
@Composable
private fun DictationStrip(
    ui: DictationUi,
    levelFlow: StateFlow<Float>,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(KeyboardKeyShape)
            .background(colors.surfaceContainer)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (ui.listening) {
            DictationPulseDot(levelFlow = levelFlow)
        }
        Text(
            text = ui.message ?: ui.partial.ifBlank { "Listening…" },
            style = FranklinTheme.typography.rowTitle,
            color = if (ui.message == null && ui.partial.isNotBlank()) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (ui.listening) {
            Text(
                text = "OK to finish · Back to cancel",
                style = FranklinTheme.typography.rowTitle,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DictationPulseDot(levelFlow: StateFlow<Float>) {
    val level by levelFlow.collectAsState()
    val pulse = animateFloatAsState(
        targetValue = 1f + 0.6f * level,
        animationSpec = tween(90),
        label = "level",
    )
    Box(
        Modifier
            .size(10.dp)
            .graphicsLayer {
                val s = pulse.value
                scaleX = s
                scaleY = s
            }
            .background(VoiceRed, CircleShape),
    )
}
