package com.jio.franklin.ime

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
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
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private data class KeyboardState(
    val row: Int = 0,
    val col: Int = 1, // Start on 'q'
    val uppercase: Boolean = false,
    val symbols: Boolean = false,
)

/**
 * Jetpack Compose for TV Monochrome Graphite Keyboard IME (`System · 04 TV Keyboard`).
 *
 * Follows Android TV InputMethodService architecture:
 * - onEvaluateFullscreenMode() = false (no ugly white ExtractEditText box on TV)
 * - Transparent floating window over the real app UI
 * - Handles D-pad & OK keys in onKeyDown() directly (since IME windows are FLAG_NOT_FOCUSABLE
 *   so the underlying EditText retains input focus and cursor).
 */
class FranklinKeyboardService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val kbState = MutableStateFlow(KeyboardState())

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        kbState.update { it.copy(row = 0, col = 1) }
    }

    override fun onCreateInputView(): View {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        window?.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            win.decorView.setViewTreeLifecycleOwner(this)
            win.decorView.setViewTreeSavedStateRegistryOwner(this)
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
                    FranklinKeyboardUi(state = state)
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!isInputViewShown) {
            return super.onKeyDown(keyCode, event)
        }
        val cur = kbState.value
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
                activateKey(cur.row, cur.col)
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                currentInputConnection?.deleteSurroundingText(1, 0)
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                requestHideSelf(0)
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun maxColForRow(row: Int): Int = when (row) {
        0 -> 11 // Mic(0), 10 keys(1..10), Backspace(11)
        1 -> 11 // ABC(0), 10 keys(1..10), Clear(11)
        2 -> 11 // 123(0), 10 keys(1..10), Action(11)
        else -> 3 // Globe(0), Space(1), .com(2), Action(3)
    }

    private fun mapColBetweenRows(fromRow: Int, fromCol: Int, toRow: Int): Int {
        if (fromRow == toRow) return fromCol
        if (toRow == 3) {
            return when {
                fromCol == 0 -> 0
                fromCol in 1..8 -> 1 // Space
                fromCol in 9..10 -> 2 // .com
                else -> 3 // Action
            }
        }
        if (fromRow == 3) {
            return when (fromCol) {
                0 -> 0
                1 -> 5 // middle of row 2
                2 -> 9
                else -> 11 // Action
            }
        }
        return fromCol.coerceIn(0, maxColForRow(toRow))
    }

    private fun activateKey(row: Int, col: Int) {
        val state = kbState.value
        val r1 = keysRow1(state.symbols)
        val r2 = keysRow2(state.symbols)
        val r3 = keysRow3(state.symbols)

        when (row) {
            0 -> when (col) {
                0 -> runCatching {
                    startActivity(
                        Intent("com.jio.franklin.action.VOICE_OVERLAY")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                11 -> currentInputConnection?.deleteSurroundingText(1, 0)
                else -> commitChar(r1[col - 1], state)
            }
            1 -> when (col) {
                0 -> kbState.update { it.copy(symbols = false, uppercase = !it.uppercase) }
                11 -> currentInputConnection?.deleteSurroundingText(100, 100)
                else -> commitChar(r2[col - 1], state)
            }
            2 -> when (col) {
                0 -> kbState.update { it.copy(symbols = !it.symbols) }
                11 -> performDoneAction()
                else -> commitChar(r3[col - 1], state)
            }
            3 -> when (col) {
                0 -> kbState.update { it.copy(symbols = !it.symbols) }
                1 -> currentInputConnection?.commitText(" ", 1)
                2 -> currentInputConnection?.commitText(".com", 1)
                3 -> performDoneAction()
            }
        }
    }

    private fun commitChar(ch: String, state: KeyboardState) {
        val text = if (!state.symbols && state.uppercase) ch.uppercase() else ch
        currentInputConnection?.commitText(text, 1)
    }

    private fun performDoneAction() {
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_DONE
        val performed = currentInputConnection?.performEditorAction(
            if (action != EditorInfo.IME_ACTION_NONE) action else EditorInfo.IME_ACTION_DONE
        ) ?: false
        if (!performed) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        requestHideSelf(0)
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}

private fun keysRow1(symbols: Boolean) = if (symbols) {
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
} else {
    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
}

private fun keysRow2(symbols: Boolean) = if (symbols) {
    listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/")
} else {
    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "'")
}

private fun keysRow3(symbols: Boolean) = if (symbols) {
    listOf("*", "\"", ":", ";", "!", "?", "~", ",", ".", "-")
} else {
    listOf("z", "x", "c", "v", "b", "n", "m", ",", ".", "-")
}

@Composable
private fun FranklinKeyboardUi(state: KeyboardState) {
    val colors = FranklinTheme.colors
    val row1 = keysRow1(state.symbols)
    val row2 = keysRow2(state.symbols)
    val row3 = keysRow3(state.symbols)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .width(680.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surfaceContainerLow)
                .border(1.dp, colors.outline, RoundedCornerShape(24.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Row 0: Mic(0) | q..p(1..10) | Backspace(11)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImeKeyCell(
                    icon = FranklinIcons.Mic,
                    focused = state.row == 0 && state.col == 0,
                    width = 52.dp,
                    container = colors.surfaceContainerHigh,
                )
                row1.forEachIndexed { idx, ch ->
                    val label = if (!state.symbols && state.uppercase) ch.uppercase() else ch
                    ImeKeyCell(
                        label = label,
                        focused = state.row == 0 && state.col == idx + 1,
                        modifier = Modifier.weight(1f),
                    )
                }
                ImeKeyCell(
                    icon = FranklinIcons.Backspace,
                    focused = state.row == 0 && state.col == 11,
                    width = 64.dp,
                    container = colors.surfaceContainerHigh,
                )
            }

            // Row 1: ABC(0) | a..'(1..10) | Clear(11)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImeKeyCell(
                    label = if (state.uppercase) "abc" else "ABC",
                    focused = state.row == 1 && state.col == 0,
                    width = 52.dp,
                    container = if (state.uppercase) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
                )
                row2.forEachIndexed { idx, ch ->
                    val label = if (!state.symbols && state.uppercase) ch.uppercase() else ch
                    ImeKeyCell(
                        label = label,
                        focused = state.row == 1 && state.col == idx + 1,
                        modifier = Modifier.weight(1f),
                    )
                }
                ImeKeyCell(
                    label = "Clear",
                    focused = state.row == 1 && state.col == 11,
                    width = 64.dp,
                    container = colors.surfaceContainerHigh,
                )
            }

            // Rows 2 & 3 + tall Action/Check key on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Row 2: 123(0) | z..-(1..10)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ImeKeyCell(
                            label = if (state.symbols) "ABC" else "123",
                            focused = state.row == 2 && state.col == 0,
                            width = 52.dp,
                            container = if (state.symbols) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
                        )
                        row3.forEachIndexed { idx, ch ->
                            val label = if (!state.symbols && state.uppercase) ch.uppercase() else ch
                            ImeKeyCell(
                                label = label,
                                focused = state.row == 2 && state.col == idx + 1,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Row 3: Globe(0) | Space(1) | .com(2)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ImeKeyCell(
                            icon = FranklinIcons.Globe,
                            focused = state.row == 3 && state.col == 0,
                            width = 52.dp,
                            container = colors.surfaceContainerHigh,
                        )
                        ImeKeyCell(
                            label = "Space",
                            focused = state.row == 3 && state.col == 1,
                            modifier = Modifier.weight(1f),
                            container = colors.surfaceContainer,
                        )
                        ImeKeyCell(
                            label = ".com",
                            focused = state.row == 3 && state.col == 2,
                            width = 76.dp,
                            container = colors.surfaceContainer,
                        )
                    }
                }

                // Tall Submit / Check key (focused from row 2 col 11 OR row 3 col 3)
                val actionFocused = (state.row == 2 && state.col == 11) || (state.row == 3 && state.col == 3)
                ImeKeyCell(
                    icon = FranklinIcons.Check,
                    focused = actionFocused,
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
private fun ImeKeyCell(
    label: String? = null,
    icon: ImageVector? = null,
    focused: Boolean,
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

    Box(
        modifier = sizedModifier
            .clip(RoundedCornerShape(11.dp))
            .background(bg),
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
