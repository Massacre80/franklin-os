package com.jio.franklin.settings

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jio.franklin.ui.components.FranklinDialogOverlay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Applies an HDMI output mode and puts the previous one back unless the user confirms within
 * [CONFIRM_MS]. A mode the TV cannot show leaves a black screen, so the revert is timed here,
 * in the process, not by the dialog: it fires even if the dialog never draws.
 *
 * The confirmation is only shown once the display reports the new mode
 * ([DisplayManager.DisplayListener]). Shown earlier, its window is created on the outgoing
 * configuration and re-laid out mid-switch, and D-pad focus can be lost.
 */
object DisplayModeGuard {
    const val CONFIRM_MS = 15_000L
    private const val SHOW_FALLBACK_MS = 4_000L

    data class Pending(
        val previousMode: Display.Mode,
        val previousLabel: String,
        /** No mode was pinned before the change: reverting unpins again (Best available). */
        val previousAuto: Boolean,
        val deadline: Long,
        /** True once the new mode is on screen (or the fallback elapsed): show the dialog. */
        val settled: Boolean = false,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "FranklinDisplayMode").apply { isDaemon = true }
    }
    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending.asStateFlow()
    private var revertTask: Runnable? = null
    private var settleTask: Runnable? = null
    private var listener: DisplayManager.DisplayListener? = null
    private var displayManager: DisplayManager? = null
    private var activityRef: WeakReference<Activity>? = null

    fun apply(activity: Activity, modeId: Int, onChanged: () -> Unit = {}) {
        val display = activity.display ?: return
        val current = display.mode
        val auto = modeId == SystemTelemetry.AUTO_MODE_ID
        val target = if (auto) SystemTelemetry.bestMode(display.supportedModes.toList()) ?: return
            else display.supportedModes.firstOrNull { it.modeId == modeId } ?: return
        val wasAuto = SystemTelemetry.readGlobalDisplayMode(activity) == null
        if (auto && wasAuto) return
        val appContext = activity.applicationContext
        val weakActivity = WeakReference(activity)
        val weakOnChanged = WeakReference(onChanged)
        if (sameMode(current, target)) {
            // Same picture either way: only the pin changes, nothing to confirm.
            ioExecutor.execute {
                if (auto) SystemTelemetry.clearGlobalDisplayMode(appContext)
                else applyModeWithFallback(appContext, weakActivity, target.modeId)
                handler.post { weakOnChanged.get()?.invoke() }
            }
            return
        }
        // A second change inside the window keeps the original fallback.
        val first = _pending.value
        val previous = first?.previousMode ?: current
        val previousLabel = first?.previousLabel
            ?: if (wasAuto) "Best available" else SystemTelemetry.modeLabel(current)
        val previousAuto = first?.previousAuto ?: wasAuto
        cancelCallbacks()

        activityRef = weakActivity
        _pending.value = Pending(previous, previousLabel, previousAuto, SystemClock.uptimeMillis() + CONFIRM_MS)
        watchForMode(appContext, target)
        ioExecutor.execute {
            if (auto) SystemTelemetry.clearGlobalDisplayMode(appContext)
            else applyModeWithFallback(appContext, weakActivity, target.modeId)
        }
        revertTask = Runnable {
            revert(appContext)
            weakOnChanged.get()?.invoke()
        }.also {
            handler.postDelayed(it, CONFIRM_MS)
        }
    }

    private fun applyModeWithFallback(
        appContext: Context,
        weakActivity: WeakReference<Activity>,
        modeId: Int,
    ) {
        val dm = appContext.getSystemService(DisplayManager::class.java)
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val applied = display != null && SystemTelemetry.setGlobalDisplayMode(appContext, display, modeId)
        if (!applied) {
            handler.post {
                val act = weakActivity.get() ?: return@post
                if (!act.isFinishing && !act.isDestroyed) {
                    val attrs = act.window.attributes
                    attrs.preferredDisplayModeId = modeId
                    act.window.attributes = attrs
                }
            }
        }
    }

    fun keep() {
        cancelCallbacks()
        activityRef = null
        _pending.value = null
    }

    fun revert(context: Context) {
        val target = _pending.value ?: return
        val actRef = activityRef
        cancelCallbacks()
        activityRef = null
        _pending.value = null
        // Clear any window-level fallback preferredDisplayModeId if the activity is still alive.
        actRef?.get()?.let { act ->
            if (!act.isFinishing && !act.isDestroyed) {
                handler.post {
                    runCatching {
                        val attrs = act.window.attributes
                        if (attrs.preferredDisplayModeId != 0) {
                            attrs.preferredDisplayModeId = 0
                            act.window.attributes = attrs
                        }
                    }
                }
            }
        }
        val appContext = context.applicationContext
        ioExecutor.execute {
            if (target.previousAuto) {
                SystemTelemetry.clearGlobalDisplayMode(appContext)
                return@execute
            }
            val display = appContext.getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY) ?: return@execute
            // Mode ids are renumbered when the TV is re-plugged; match on size and rate instead.
            val mode = display.supportedModes.firstOrNull { sameMode(it, target.previousMode) } ?: return@execute
            SystemTelemetry.setGlobalDisplayMode(appContext, display, mode.modeId)
        }
    }

    private fun watchForMode(context: Context, target: Display.Mode) {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return settle()
        val l = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != Display.DEFAULT_DISPLAY) return
                val now = dm.getDisplay(Display.DEFAULT_DISPLAY)?.mode ?: return
                if (sameMode(now, target)) settle()
            }
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
        }
        dm.registerDisplayListener(l, handler)
        listener = l
        displayManager = dm
        // Some sinks take a while to re-sync, or the platform keeps the old mode: show anyway.
        settleTask = Runnable { settle() }.also { handler.postDelayed(it, SHOW_FALLBACK_MS) }
    }

    private fun settle() {
        stopWatching()
        _pending.value = _pending.value?.copy(settled = true)
    }

    private fun stopWatching() {
        settleTask?.let(handler::removeCallbacks)
        settleTask = null
        listener?.let { displayManager?.unregisterDisplayListener(it) }
        listener = null
        displayManager = null
    }

    private fun cancelCallbacks() {
        stopWatching()
        revertTask?.let(handler::removeCallbacks)
        revertTask = null
    }

    private fun sameMode(a: Display.Mode, b: Display.Mode) =
        a.physicalWidth == b.physicalWidth && a.physicalHeight == b.physicalHeight &&
            abs(a.refreshRate - b.refreshRate) < 0.01f
}

/**
 * Calls [onChange] whenever the default display changes (mode, size, density) while [activity]
 * is started. Mode switches are asynchronous and can come from elsewhere (the revert timer,
 * HDMI re-plug), so screens showing the current mode re-read it here rather than right after
 * requesting a change, when the old mode is still active.
 */
fun <T> observeDisplayChanges(activity: T, onChange: () -> Unit) where T : Activity, T : LifecycleOwner {
    val dm = activity.getSystemService(DisplayManager::class.java) ?: return
    val handler = Handler(Looper.getMainLooper())
    val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) onChange()
        }
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
    }
    activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = dm.registerDisplayListener(listener, handler)
        override fun onStop(owner: LifecycleOwner) = dm.unregisterDisplayListener(listener)
    })
}

/** "Keep this resolution?" with a live countdown; Back, Revert or the timeout restore the old mode. */
@Composable
fun DisplayModeConfirmDialog(context: Context, onChanged: () -> Unit) {
    val pending by DisplayModeGuard.pending.collectAsStateWithLifecycle()
    val p = pending?.takeIf { it.settled } ?: return
    fun secondsLeft() = ((p.deadline - SystemClock.uptimeMillis() + 999) / 1000).coerceAtLeast(0)
    var seconds by remember(p.deadline) { mutableLongStateOf(secondsLeft()) }
    LaunchedEffect(p.deadline) {
        // One recomposition per second, aligned to the deadline.
        while (seconds > 0) {
            delay(((p.deadline - SystemClock.uptimeMillis()) % 1000).let { if (it <= 0) 1000 else it })
            seconds = secondsLeft()
        }
    }
    FranklinDialogOverlay(
        title = "Keep this resolution?",
        body = "Going back to ${p.previousLabel} in $seconds s if you don't confirm.",
        primaryLabel = "Keep",
        onPrimary = { DisplayModeGuard.keep(); onChanged() },
        secondaryLabel = "Revert",
        onSecondary = { DisplayModeGuard.revert(context); onChanged() },
    )
}
