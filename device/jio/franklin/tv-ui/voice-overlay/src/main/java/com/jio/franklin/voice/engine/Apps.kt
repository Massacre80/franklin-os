package com.jio.franklin.voice.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import java.text.Normalizer
import java.util.Locale

data class AppEntry(val label: String, val packageName: String, val launch: Intent)

/** Launchable TV apps, matched by spoken name. Refreshes on package changes instead of per-invocation IPC. */
class AppIndex(private val context: Context) {

    private val appContext = context.applicationContext
    @Volatile private var cache: List<AppEntry>? = null
    @Volatile private var registered = false

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            cache = null
        }
    }

    init {
        registerReceiver()
    }

    private fun registerReceiver() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        runCatching {
            appContext.registerReceiver(pkgReceiver, filter, Context.RECEIVER_EXPORTED)
            registered = true
        }
    }

    fun destroy() {
        if (!registered) return
        registered = false
        runCatching { appContext.unregisterReceiver(pkgReceiver) }
    }

    fun all(): List<AppEntry> = cache ?: load().also { cache = it }

    fun invalidate() { cache = null }

    private fun load(): List<AppEntry> {
        val pm = context.packageManager
        val seen = HashSet<String>()
        val out = ArrayList<AppEntry>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (ri in pm.queryIntentActivities(query, PackageManager.ResolveInfoFlags.of(0))) {
                val pkg = ri.activityInfo.packageName
                if (pkg == context.packageName || !seen.add(pkg)) continue
                val launch = (if (category == Intent.CATEGORY_LEANBACK_LAUNCHER) pm.getLeanbackLaunchIntentForPackage(pkg) else null)
                    ?: pm.getLaunchIntentForPackage(pkg) ?: continue
                out += AppEntry(ri.loadLabel(pm).toString(), pkg, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        return out
    }

    /** Best app for a spoken name, or null when nothing is a confident match. */
    fun match(spoken: String): AppEntry? {
        val q = key(spoken)
        if (q.isEmpty()) return null
        val apps = all()
        apps.firstOrNull { key(it.label) == q }?.let { return it }
        apps.firstOrNull { key(it.label).replace(" ", "") == q.replace(" ", "") }?.let { return it }
        // "youtube" -> "YouTube for Android TV", "prime" -> "Prime Video"
        apps.filter { key(it.label).split(' ').firstOrNull() == q.split(' ').first() && q.length >= 3 }
            .minByOrNull { it.label.length }?.let { return it }
        return apps.map { it to similarity(key(it.label), q) }
            .filter { it.second >= 0.82 }
            .maxByOrNull { it.second }?.first
    }

    companion object {
        fun key(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9 ]"""), " ")
            .replace(Regex("""\b(the|app|tv|for android tv|android tv)\b"""), " ")
            .replace(Regex("""\s+"""), " ").trim()

        /** Normalised Levenshtein similarity, 0..1. */
        fun similarity(a: String, b: String): Double {
            if (a == b) return 1.0
            if (a.isEmpty() || b.isEmpty()) return 0.0
            val prev = IntArray(b.length + 1) { it }
            val cur = IntArray(b.length + 1)
            for (i in 1..a.length) {
                cur[0] = i
                for (j in 1..b.length) {
                    cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                }
                System.arraycopy(cur, 0, prev, 0, cur.size)
            }
            return 1.0 - prev[b.length].toDouble() / maxOf(a.length, b.length)
        }
    }
}
