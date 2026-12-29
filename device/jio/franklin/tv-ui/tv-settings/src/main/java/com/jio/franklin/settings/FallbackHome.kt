package com.jio.franklin.settings

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserManager

/**
 * Direct-boot-safe FallbackHome (replaces TvSettings' FallbackHome; same flow as AOSP Settings).
 *
 * With file-based encryption the real Home can't start until the user's storage is unlocked, so at
 * boot the system shows this (direct-boot-aware, lowest-priority HOME) first. It waits for
 * ACTION_USER_UNLOCKED, then for the real Home to resolve, and hands over. Checking only once in
 * onCreate (before the unlock) left this blank screen up until Home was pressed.
 */
class FallbackHome : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = maybeHandOver()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ACTION_USER_UNLOCKED is a protected system broadcast: delivered with NOT_EXPORTED too.
        registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_UNLOCKED), RECEIVER_NOT_EXPORTED)
        registered = true
        maybeHandOver()
    }

    override fun onResume() {
        super.onResume()
        maybeHandOver()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (registered) runCatching { unregisterReceiver(unlockReceiver) }
        registered = false
        super.onDestroy()
    }

    private fun maybeHandOver() {
        if (isFinishing) return
        handler.removeCallbacks(::maybeHandOver)
        if (getSystemService(UserManager::class.java)?.isUserUnlocked != true) return
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val real = packageManager.resolveActivity(
            home,
            PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
        )?.activityInfo
        if (real == null || real.packageName == packageName) {
            // The real Home (in credential-encrypted storage) isn't resolvable yet: look again shortly.
            handler.postDelayed(::maybeHandOver, 250)
            return
        }
        val launched = runCatching {
            startActivity(home.setClassName(real.packageName, real.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
        if (!launched) {
            handler.postDelayed(::maybeHandOver, 250)
            return
        }
        finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }
}
