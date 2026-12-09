package com.jio.franklin.ui.components

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.AutoClearFocusBehavior
import androidx.compose.ui.platform.ComposeView

/**
 * `setContent` for the Franklin TV apps: the same Compose content view, except that a mouse /
 * air-mouse click never clears focus. Compose's default ([AutoClearFocusBehavior.CursorBased])
 * drops focus on a pointer press outside the focused item; on a D-pad UI that left nothing
 * focused, and the window then re-focused the previous item (fighting the item the click had just
 * focused). Clicks focus the item they land on instead ([tvPointerClick]).
 *
 * Call it from a `ComponentActivity` (its `setContentView` sets up the view-tree owners).
 */
fun Activity.setFranklinContent(content: @Composable () -> Unit) {
    setContentView(
        ComposeView(this).apply {
            // Must be set before the first composition.
            autoClearFocusBehavior = AutoClearFocusBehavior.None
            setContent(content)
        },
    )
}
