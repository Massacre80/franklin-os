package com.jio.franklin.settings

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Lullaby: a sleep timer that eases the box to sleep. Set for 30 / 60 / 90 / 120 minutes, it
 * lowers the media volume in [FADE_STEPS] steps over the last [FADE_STEPS] minutes, then puts the
 * box to sleep and puts the volume back for next time.
 *
 * Each step is an exact alarm (USE_EXACT_ALARM) delivered to [LullabyReceiver]; the pending
 * alarm is the source of truth (alarms do not survive a reboot). It ends early, leaving the
 * volume as it is, when someone turns the volume up during the fade or the box has slept and
 * woken since it was set: someone is watching.
 */
internal object Lullaby {

    /** The steps OK moves through on the Quick Settings cell, in minutes; 0 is off. */
    val stepsMinutes = listOf(0, 30, 60, 90, 120)

    /** Minutes of fading before sleep; one volume step per minute, the last one silent. */
    private const val FADE_STEPS = 5
    private const val MINUTE_MS = 60_000L

    private const val PREFS = "lullaby"
    private const val KEY_MINUTES = "minutes"
    private const val KEY_END_WALL = "end_wall_ms"
    private const val KEY_END_ELAPSED = "end_elapsed_ms"
    private const val KEY_SET_UPTIME = "set_uptime_ms"
    /** Next alarm: 0..FADE_STEPS-1 are fade steps, FADE_STEPS is sleep. */
    private const val KEY_NEXT_STEP = "next_step"
    /** Volume index before the fade, or -1 before it starts. */
    private const val KEY_ORIGINAL_INDEX = "original_index"
    /** Volume index the last fade step set, to notice someone changing it. */
    private const val KEY_LAST_INDEX = "last_index"

    /** A running lullaby: the step it was set to and the wall-clock time the box sleeps at. */
    data class Running(val minutes: Int, val endWallMillis: Long)

    private val _running = MutableStateFlow<Running?>(null)
    val runningFlow: StateFlow<Running?> = _running.asStateFlow()
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val SLEEP_VOLUME_RESTORE_DELAY_MS = 1_500L
    private const val TAG = "Lullaby"
    @Volatile private var screenWakeReceiverRegistered = false
    @Volatile private var appContextRef: Context? = null

    private val screenWakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_ON) {
                // Device slept and woke while a Lullaby timer was still pending: drop it so it
                // never fades volume during a later viewing session.
                if (prefs(context).getInt(KEY_MINUTES, 0) > 0) {
                    cancel(context, restoreVolume = true)
                }
            }
        }
    }

    private fun registerWakeWatch(context: Context) {
        if (screenWakeReceiverRegistered) return
        val app = context.applicationContext
        appContextRef = app
        runCatching {
            app.registerReceiver(screenWakeReceiver, IntentFilter(Intent.ACTION_SCREEN_ON), Context.RECEIVER_NOT_EXPORTED)
            screenWakeReceiverRegistered = true
        }.onFailure { Log.w(TAG, "registerWakeWatch failed", it) }
    }

    private fun unregisterWakeWatch() {
        if (!screenWakeReceiverRegistered) return
        screenWakeReceiverRegistered = false
        runCatching { appContextRef?.unregisterReceiver(screenWakeReceiver) }
    }

    /** The step after [currentMinutes] (Off after the last). */
    fun nextStep(currentMinutes: Int): Int {
        val index = stepsMinutes.indexOf(currentMinutes)
        return stepsMinutes[(index + 1) % stepsMinutes.size]
    }

    /** The running lullaby, or null when none is set (or it ended, or the box rebooted). */
    fun read(context: Context): Running? {
        val prefs = prefs(context)
        val minutes = prefs.getInt(KEY_MINUTES, 0)
        val current = if (
            minutes > 0 &&
            alarm(context, create = false) != null &&
            prefs.getLong(KEY_END_ELAPSED, 0L) > SystemClock.elapsedRealtime()
        ) {
            Running(minutes, prefs.getLong(KEY_END_WALL, 0L))
        } else {
            null
        }
        _running.value = current
        return current
    }

    /** Starts a lullaby of [minutes] from now (replacing any running one); 0 turns it off. */
    fun set(context: Context, minutes: Int): Running? {
        cancel(context, restoreVolume = true)
        if (minutes <= 0) return null
        val durationMs = minutes * MINUTE_MS
        val endElapsed = SystemClock.elapsedRealtime() + durationMs
        val endWall = System.currentTimeMillis() + durationMs
        prefs(context).edit()
            .putInt(KEY_MINUTES, minutes)
            .putLong(KEY_END_WALL, endWall)
            .putLong(KEY_END_ELAPSED, endElapsed)
            .putLong(KEY_SET_UPTIME, SystemClock.uptimeMillis())
            .putInt(KEY_NEXT_STEP, 0)
            .putInt(KEY_ORIGINAL_INDEX, -1)
            .putInt(KEY_LAST_INDEX, -1)
            .apply()
        if (!schedule(context, endElapsed - FADE_STEPS * MINUTE_MS)) {
            clear(context)
            return null
        }
        val running = Running(minutes, endWall)
        _running.value = running
        registerWakeWatch(context)
        return running
    }

    /**
     * Stops the lullaby. With [restoreVolume], a fade already under way is undone (turning it
     * off from Quick Settings, sleeping from Quick Settings).
     */
    fun cancel(context: Context, restoreVolume: Boolean) {
        alarm(context, create = false)?.let { pending ->
            context.getSystemService(AlarmManager::class.java)?.cancel(pending)
            pending.cancel()
        }
        val original = prefs(context).getInt(KEY_ORIGINAL_INDEX, -1)
        if (restoreVolume && original >= 0) setVolumeIndex(context, original)
        clear(context)
    }

    /** One alarm: the next fade step, or sleep. */
    internal fun onAlarm(context: Context) {
        val prefs = prefs(context)
        if (prefs.getInt(KEY_MINUTES, 0) <= 0) return
        val power = context.getSystemService(PowerManager::class.java)
        val setElapsed = prefs.getLong(KEY_END_ELAPSED, 0L) - prefs.getInt(KEY_MINUTES, 0) * MINUTE_MS
        val setUptime = prefs.getLong(KEY_SET_UPTIME, -1L)
        // If deep sleep occurred since Lullaby was set, elapsedRealtime advances while uptimeMillis pauses.
        val elapsedDelta = SystemClock.elapsedRealtime() - setElapsed
        val uptimeDelta = if (setUptime >= 0L) SystemClock.uptimeMillis() - setUptime else elapsedDelta
        val sleptSinceSet = (elapsedDelta - uptimeDelta) > 15_000L
        val watchingSomethingElse = power?.isInteractive != true || sleptSinceSet
        if (watchingSomethingElse) {
            // Asleep already, or slept and woke since: this lullaby belongs to an earlier viewing.
            cancel(context, restoreVolume = true)
            return
        }

        val audio = context.getSystemService(AudioManager::class.java)
        val current = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
        val last = prefs.getInt(KEY_LAST_INDEX, -1)
        if (last >= 0 && current > last) {
            // Someone turned the volume up during the fade: they are awake. Keep their volume.
            cancel(context, restoreVolume = false)
            return
        }

        val step = prefs.getInt(KEY_NEXT_STEP, 0)
        val endElapsed = prefs.getLong(KEY_END_ELAPSED, 0L)
        if (step >= FADE_STEPS) {
            val original = prefs.getInt(KEY_ORIGINAL_INDEX, -1)
            clear(context)
            val slept = SystemPower.goToSleep(context)
            if (original >= 0) {
                if (slept) {
                    // Wait for HDMI/audio pipeline to mute before restoring the saved volume index
                    // so the user never hears a brief loud audio burst while entering sleep.
                    val appCtx = context.applicationContext
                    mainHandler.postDelayed(
                        {
                            val pm = appCtx.getSystemService(PowerManager::class.java)
                            if (pm?.isInteractive != true) {
                                setVolumeIndex(appCtx, original)
                            }
                        },
                        SLEEP_VOLUME_RESTORE_DELAY_MS,
                    )
                } else {
                    setVolumeIndex(context, original)
                }
            }
            return
        }

        val original = prefs.getInt(KEY_ORIGINAL_INDEX, -1).takeIf { it >= 0 } ?: current.coerceAtLeast(0)
        // Steps 0..4 leave 4/5, 3/5, 2/5, 1/5 and none of the volume.
        val target = (original * (FADE_STEPS - 1 - step) / FADE_STEPS.toFloat()).roundToInt()
        setVolumeIndex(context, target)
        prefs.edit()
            .putInt(KEY_ORIGINAL_INDEX, original)
            .putInt(KEY_LAST_INDEX, target)
            .putInt(KEY_NEXT_STEP, step + 1)
            .apply()
        if (!schedule(context, endElapsed - (FADE_STEPS - 1 - step) * MINUTE_MS)) {
            // If rescheduling fails mid-fade, restore the original volume and clear state.
            cancel(context, restoreVolume = true)
        }
    }

    private fun schedule(context: Context, atElapsed: Long): Boolean {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
        val pending = alarm(context, create = true) ?: return false
        val at = atElapsed.coerceAtLeast(SystemClock.elapsedRealtime() + 1_000L)
        return runCatching {
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
            true
        }.recoverCatching {
            // Without exact-alarm access the step may come a little late; still a lullaby.
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
            true
        }.getOrDefault(false)
    }

    private fun setVolumeIndex(context: Context, index: Int) {
        runCatching {
            context.getSystemService(AudioManager::class.java)
                ?.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        }
    }

    private fun clear(context: Context) {
        unregisterWakeWatch()
        prefs(context).edit().clear().apply()
        _running.value = null
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun alarm(context: Context, create: Boolean): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, LullabyReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or
                (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE),
        )
}

/** Receives the [Lullaby] alarms (fade steps and sleep). */
class LullabyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Lullaby.onAlarm(context)
    }
}
