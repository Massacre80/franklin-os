package com.jio.franklin.voice.engine

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent

/** Things the assistant does on the box itself: volume, media keys, settings pages. */
class DeviceActions(private val context: Context) {

    private val audio = context.getSystemService(AudioManager::class.java)

    /** Returns the new level as (current, max), or null when muted. */
    fun volume(op: VolumeOp, level: Int?): Pair<Int, Int>? {
        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream)
        when (op) {
            VolumeOp.Up -> repeat(2) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, if (it == 1) AudioManager.FLAG_SHOW_UI else 0) }
            VolumeOp.Down -> repeat(2) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, if (it == 1) AudioManager.FLAG_SHOW_UI else 0) }
            VolumeOp.Mute -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            VolumeOp.Unmute -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            VolumeOp.Set -> {
                val requested = level ?: return null
                // "volume 30" on a 0..15 scale means 30 %; "volume 8" means step 8.
                val target = if (requested > max) (requested.coerceAtMost(100) * max + 50) / 100 else requested
                if (audio.isStreamMute(stream)) audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                audio.setStreamVolume(stream, target.coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
            }
        }
        return if (audio.isStreamMute(stream)) null else audio.getStreamVolume(stream) to max
    }

    fun media(op: MediaOp) {
        val code = when (op) {
            MediaOp.Play -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaOp.Pause -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaOp.Stop -> KeyEvent.KEYCODE_MEDIA_STOP
            MediaOp.Next -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaOp.Previous -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            MediaOp.Rewind -> KeyEvent.KEYCODE_MEDIA_REWIND
            MediaOp.FastForward -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        }
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }

    fun isMusicActive(): Boolean = audio.isMusicActive

    fun settingsIntent(page: SettingsPage): Intent = Intent(
        when (page) {
            SettingsPage.Home -> Settings.ACTION_SETTINGS
            SettingsPage.Wifi -> Settings.ACTION_WIFI_SETTINGS
            SettingsPage.Bluetooth -> Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsPage.Display -> Settings.ACTION_DISPLAY_SETTINGS
            SettingsPage.Apps -> Settings.ACTION_APPLICATION_SETTINGS
            SettingsPage.DateTime -> Settings.ACTION_DATE_SETTINGS
            SettingsPage.Language -> Settings.ACTION_LOCALE_SETTINGS
            SettingsPage.Accessibility -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            SettingsPage.Storage -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            SettingsPage.Keyboard -> Settings.ACTION_INPUT_METHOD_SETTINGS
            SettingsPage.Quick -> "com.jio.franklin.action.QUICK_SETTINGS"
        }
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun pairRemoteIntent(): Intent = Intent("com.jio.franklin.action.PAIR_REMOTE").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
