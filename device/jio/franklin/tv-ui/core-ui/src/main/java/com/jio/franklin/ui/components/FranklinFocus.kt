package com.jio.franklin.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * Frame-synchronized initial focus for TV screens, dialogs, popups, and side sheets.
 *
 * Waits until the enclosing window has input focus (`LocalWindowInfo.current.isWindowFocused`),
 * then retries `requestFocus()` across up to [maxFrames] animation frames so Compose finishes
 * attaching the focus target without relying on brittle `delay(...)` hacks.
 *
 * Runs again each time the window regains focus (a dialog or popup closed, another activity
 * returned). Several screens depend on that to get the highlight back when the focused item was
 * removed meanwhile (a deleted file, a forgotten network, an uninstalled app). A screen that must
 * keep focus where the user left it should pass `enabled = false` once it has focus.
 */
@Composable
fun FranklinInitialFocusEffect(
    requester: FocusRequester,
    key: Any? = Unit,
    enabled: Boolean = true,
    maxFrames: Int = 6,
    onFocused: (() -> Unit)? = null,
) {
    if (!enabled) return
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val currentOnFocused by rememberUpdatedState(onFocused)
    LaunchedEffect(key, requester, windowFocused) {
        if (!windowFocused) return@LaunchedEffect
        repeat(maxFrames) {
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) {
                currentOnFocused?.invoke()
                return@LaunchedEffect
            }
            withFrameNanos {}
        }
    }
}

/**
 * Ignores D-pad select key-ups (and held key repeats) inside a newly opened dialog, sheet, or
 * menu until a fresh non-repeated key-down arrives inside that overlay. Prevents the release of
 * the OK press that opened the overlay from immediately activating its first item.
 */
fun Modifier.suppressSelectKeyUp(enabled: Boolean = true): Modifier =
    if (!enabled) this else this then SuppressSelectKeyUpElement

private data object SuppressSelectKeyUpElement : ModifierNodeElement<SuppressSelectKeyUpNode>() {
    override fun create() = SuppressSelectKeyUpNode()
    override fun update(node: SuppressSelectKeyUpNode) {}
}

private class SuppressSelectKeyUpNode : Modifier.Node(), KeyInputModifierNode {
    private var armed = false

    override fun onReset() {
        armed = false
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        if (armed) return false
        if (!event.key.isTvSelectKey() && event.key != Key.Spacebar) return false
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
            armed = true
            return false
        }
        return true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false
}

/** True for Android TV D-pad select / enter keys (`DirectionCenter`, `Enter`, `NumPadEnter`). */
fun Key.isTvSelectKey(): Boolean =
    this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter
