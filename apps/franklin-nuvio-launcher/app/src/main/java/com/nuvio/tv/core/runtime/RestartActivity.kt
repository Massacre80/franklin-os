package com.nuvio.tv.core.runtime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * The launcher's "Restart launcher": a blank screen in a process of its own (":restart") that
 * waits for the app's main process to end, opens the launcher again from a fresh task, and
 * ends its own process (the ProcessPhoenix approach).
 *
 * It's started as a normal activity from the screen on top, so opening the launcher again is
 * never a background start Android could block. When the launcher is the TV's Home app it's
 * opened as Home (the HOME intent, into Home's own task), so pressing Home afterwards finds the
 * same screen and the system's fallback Home never shows.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mainPid = intent.getIntExtra(EXTRA_MAIN_PID, -1)
        // The old process must be gone first, or the launch below would go to it.
        if (mainPid > 0 && mainPid != Process.myPid()) Process.killProcess(mainPid)
        val next = intent.getParcelableExtra(EXTRA_RESTART_INTENT, Intent::class.java)
            ?: packageManager.getLaunchIntentForPackage(packageName)
        if (next != null) runCatching { startActivity(next) }
        finish()
        overridePendingTransition(0, 0)
        Runtime.getRuntime().exit(0)
    }

    companion object {
        private const val EXTRA_MAIN_PID = "main_pid"
        private const val EXTRA_RESTART_INTENT = "restart_intent"

        /** Ends this process and opens the launcher again (see [RestartActivity]). */
        fun restart(from: Context, isHome: Boolean) {
            val pkg = from.packageName
            val target = if (isHome) {
                // As Home: the HOME intent for this app, so the system puts it in its Home task.
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            } else {
                from.packageManager.getLeanbackLaunchIntentForPackage(pkg)
                    ?: from.packageManager.getLaunchIntentForPackage(pkg)
            }?.let { i ->
                // A fresh task: nothing of the old screens comes back.
                val component = i.resolveActivity(from.packageManager)
                if (!isHome && component != null) Intent.makeRestartActivityTask(component) else i
            }
            val trampoline = Intent(from, RestartActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(EXTRA_MAIN_PID, Process.myPid())
                .putExtra(EXTRA_RESTART_INTENT, target)
            from.startActivity(trampoline)
            // The trampoline ends this process; if it hasn't within a moment, end it here.
            Thread {
                runCatching { Thread.sleep(1_500) }
                Runtime.getRuntime().exit(0)
            }.start()
        }
    }
}
