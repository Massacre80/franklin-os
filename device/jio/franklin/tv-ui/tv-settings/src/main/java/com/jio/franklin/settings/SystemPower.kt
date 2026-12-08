package com.jio.franklin.settings

import android.content.Context
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings

/**
 * Sleep and screensaver calls that are hidden platform API. Settings is a platform-signed
 * system app, so the hidden methods are reachable; it holds DEVICE_POWER (sleep) and
 * WRITE_DREAM_STATE (start the screensaver). Every call fails quietly and reports it.
 */
internal object SystemPower {

    /** Puts the device to sleep now, as the remote's power key does. */
    fun goToSleep(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(PowerManager::class.java) ?: return false
        PowerManager::class.java
            .getMethod("goToSleep", Long::class.javaPrimitiveType)
            .invoke(pm, SystemClock.uptimeMillis())
        true
    }.getOrDefault(false)

    /**
     * Uptime (as [SystemClock.uptimeMillis]) of the last time the device woke up, or null if the
     * platform does not say. Used to drop a sleep timer once the device has slept and woken.
     */
    fun lastWakeUptime(context: Context): Long? = runCatching {
        val pm = context.getSystemService(PowerManager::class.java) ?: return null
        val wake = PowerManager::class.java.getMethod("getLastWakeup").invoke(pm) ?: return null
        wake.javaClass.getField("wakeTime").getLong(wake)
    }.getOrNull()

    /**
     * Whether "Start screensaver" can do anything: screensavers are on and one is chosen. When
     * they are off the platform would turn the screen off instead of showing one.
     */
    fun screensaverAvailable(context: Context): Boolean = runCatching {
        val cr = context.contentResolver
        val enabled = Settings.Secure.getInt(cr, "screensaver_enabled", 0) == 1
        val component = Settings.Secure.getString(cr, "screensaver_components")
            ?: Settings.Secure.getString(cr, "screensaver_default_component")
        enabled && !component.isNullOrBlank()
    }.getOrDefault(false)

    /** Starts the chosen screensaver now (DreamManager.startDream, else IDreamManager.dream). */
    fun startScreensaver(context: Context): Boolean {
        val viaManager = runCatching {
            val manager = context.getSystemService("dream") ?: error("no DreamManager")
            manager.javaClass.getMethod("startDream").invoke(manager)
            true
        }.getOrDefault(false)
        if (viaManager) return true
        return runCatching {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "dreams") as IBinder
            val service = Class.forName("android.service.dreams.IDreamManager\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, binder)
            service.javaClass.getMethod("dream").invoke(service)
            true
        }.getOrDefault(false)
    }
}
