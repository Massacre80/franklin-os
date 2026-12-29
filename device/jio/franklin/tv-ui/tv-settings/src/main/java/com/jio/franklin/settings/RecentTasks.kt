package com.jio.franklin.settings

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.util.Log
import android.util.LruCache
import java.io.File

private const val TAG = "FranklinRecents"

/** One app in the Recent apps screen. */
data class RecentApp(
    val taskId: Int,
    val packageName: String,
    val label: String,
    /** The task was on screen when Recent apps opened (the app it was opened over). */
    val wasVisible: Boolean,
    /** When the task was last used (System.currentTimeMillis), or 0 if unknown. */
    val lastActiveMs: Long,
)

/**
 * The system side of Recent apps. Our settings app is platform-signed and on the system image, so
 * it may call these hidden framework methods (ApplicationInfo.isAllowedToUseHiddenApis) and holds
 * the permissions they check: REAL_GET_TASKS (getRecentTasks beyond our own tasks),
 * START_TASKS_FROM_RECENTS, REMOVE_TASKS and READ_FRAME_BUFFER (takeTaskSnapshot).
 *
 * The approach follows AOSP 7.1's TV recents (SystemUI recents/tv, removed in 8.0) and Lumen OS
 * (Android TV 14): newest first, one card per app, launch through startActivityFromRecents, close
 * through removeTask.
 */
internal object RecentTasks {
    /** Cards shown at most (Lumen OS: 12; AOSP TV recents loaded what fit the screen). */
    private const val MAX_APPS = 12

    /** How many tasks to ask for before filtering (several may belong to one app). */
    private const val QUERY_TASKS = 40

    private val atmClass by lazy { Class.forName("android.app.ActivityTaskManager") }
    private val atm: Any? by lazy {
        runCatching { atmClass.getMethod("getInstance").invoke(null) }
            .onFailure { Log.w(TAG, "ActivityTaskManager unavailable", it) }.getOrNull()
    }
    /** IActivityTaskManager (the binder interface behind ActivityTaskManager). */
    private val service: Any? by lazy {
        runCatching { atmClass.getMethod("getService").invoke(null) }
            .onFailure { Log.w(TAG, "IActivityTaskManager unavailable", it) }.getOrNull()
    }

    private fun userId(): Int = runCatching {
        UserHandle::class.java.getMethod("getIdentifier").invoke(Process.myUserHandle()) as Int
    }.getOrElse { Process.myUserHandle().hashCode() }

    /** Apps to show, newest first, one card per app. Home, Recents and our own screens are left out. */
    fun load(context: Context): List<RecentApp> {
        val atm = atm ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        val tasks = runCatching {
            atmClass.getMethod("getRecentTasks", Int::class.java, Int::class.java, Int::class.java)
                .invoke(atm, QUERY_TASKS, ActivityManager.RECENT_IGNORE_UNAVAILABLE, userId())
                as List<ActivityManager.RecentTaskInfo>
        }.onFailure { Log.w(TAG, "getRecentTasks failed", it) }.getOrElse { return emptyList() }

        val pm = context.packageManager
        val home = SystemTelemetry.homePackage(context)
        val seen = HashSet<String>()
        val out = ArrayList<RecentApp>()
        for (task in tasks) {
            val pkg = (task.baseActivity ?: task.baseIntent.component)?.packageName ?: continue
            if (pkg == context.packageName || pkg == home || !seen.add(pkg)) continue
            // Only apps someone can launch from the home screen (not services' helper screens).
            if (SystemTelemetry.launchIntentFor(pm, pkg) == null) continue
            val label = runCatching {
                pm.getApplicationLabel(
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L)),
                ).toString()
            }.getOrDefault(pkg)
            // TaskInfo.lastActiveTime is a hidden public field (elapsed realtime when last active).
            val lastActive = runCatching { task.javaClass.getField("lastActiveTime").getLong(task) }.getOrDefault(0L)
            val lastActiveMs = if (lastActive > 0) {
                System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - lastActive)
            } else 0L
            out += RecentApp(task.taskId, pkg, label, wasVisible = task.isVisible, lastActiveMs = lastActiveMs)
            if (out.size == MAX_APPS) break
        }
        return out
    }

    /** Brings [app]'s task back as it was left; falls back to launching the app. */
    fun open(context: Context, app: RecentApp) {
        val ok = runCatching {
            val svc = service ?: error("no IActivityTaskManager")
            svc.javaClass.getMethod("startActivityFromRecents", Int::class.java, Bundle::class.java)
                .invoke(svc, app.taskId, ActivityOptions.makeBasic().toBundle())
            true
        }.onFailure { Log.w(TAG, "startActivityFromRecents(${app.taskId}) failed", it) }.getOrDefault(false)
        if (ok) return
        SystemTelemetry.launchIntentFor(context.packageManager, app.packageName)
            ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Closes [app]'s task: it leaves the list and its process is stopped if nothing else uses it. */
    fun close(app: RecentApp): Boolean = runCatching {
        val svc = service ?: error("no IActivityTaskManager")
        svc.javaClass.getMethod("removeTask", Int::class.java).invoke(svc, app.taskId) as Boolean
    }.onFailure { Log.w(TAG, "removeTask(${app.taskId}) failed", it) }.getOrDefault(false)

    /**
     * Captures [app]'s task as it is on screen now, scaled down for its card. Android never records
     * task snapshots on a TV (AbsAppSnapshotController.shouldDisableSnapshots), but
     * takeTaskSnapshot(task, updateCache = false) snapshots a task that is visible right now
     * (SnapshotController.takeTaskSnapshot: no shouldDisableSnapshots check on that path); the
     * Recent apps window is translucent, so the app it was opened over still is.
     *
     * Android 17 moved snapshots out of IActivityTaskManager into ITaskSnapshotManager; the client
     * is android.window.TaskSnapshotManager, which needs MANAGE_ACTIVITY_TASKS and READ_FRAME_BUFFER
     * (IActivityTaskManager.aidl @EnforcePermission on getTaskSnapshotManager).
     */
    fun captureVisible(context: Context, app: RecentApp) {
        val snapshot = runCatching {
            val managerClass = Class.forName("android.window.TaskSnapshotManager")
            val manager = managerClass.getMethod("getInstance").invoke(null)
            managerClass.getMethod("takeTaskSnapshot", Int::class.java, Boolean::class.java)
                .invoke(manager, app.taskId, false)
        }.onFailure { Log.w(TAG, "takeTaskSnapshot(${app.taskId}) failed", it) }.getOrNull()
        if (snapshot == null) {
            // Null when the task is not visible (SnapshotController.takeTaskSnapshot).
            Log.i(TAG, "no snapshot for ${app.packageName} (task ${app.taskId} not visible?)")
            return
        }
        // As SystemUI's ThumbnailData.makeThumbnail: wrapToBitmap(), then closeBuffer(), which also
        // releases the TaskSnapshotManager tracker; never HardwareBuffer.close() directly.
        val cls = snapshot.javaClass
        val hw: Bitmap? = try {
            cls.getMethod("wrapToBitmap").invoke(snapshot) as Bitmap?
        } catch (t: Throwable) {
            // IllegalArgumentException: a buffer without USAGE_GPU_SAMPLED_IMAGE (b/157562905).
            Log.w(TAG, "wrapToBitmap failed for ${app.packageName}", t)
            null
        } finally {
            runCatching { cls.getMethod("closeBuffer").invoke(snapshot) }
        }
        if (hw == null) {
            Log.i(TAG, "snapshot of ${app.packageName} had no buffer")
            return
        }
        try {
            // A hardware bitmap cannot be read pixel by pixel: one immutable software copy, then
            // scaled to the tile's own pixel size (Compose image guidance: decode what you render).
            val full = hw.copy(Bitmap.Config.ARGB_8888, false)
            hw.recycle()
            if (full == null) {
                Log.w(TAG, "hw.copy returned null for ${app.packageName}")
                return
            }
            val (w, h) = previewSize(context)
            val small = Bitmap.createScaledBitmap(full, w, h, true)
            if (small !== full) full.recycle()
            if (isNearlyBlack(small)) {
                // DRM or tunnelled video is not in the snapshot: the tile shows the app's banner.
                Log.i(TAG, "snapshot of ${app.packageName} is black (protected or video plane)")
                small.recycle()
                Previews.forget(context, app.packageName)
                return
            }
            Previews.store(context, app.packageName, small)
            Log.i(TAG, "preview of ${app.packageName} captured ${small.width}x${small.height}")
        } catch (t: Throwable) {
            Log.w(TAG, "preview of ${app.packageName} failed", t)
        }
    }

    private fun isNearlyBlack(b: Bitmap): Boolean {
        var bright = 0
        var samples = 0
        for (y in 0 until b.height step 9) for (x in 0 until b.width step 16) {
            val c = b.getPixel(x, y)
            val luma = (299 * ((c shr 16) and 0xFF) + 587 * ((c shr 8) and 0xFF) + 114 * (c and 0xFF)) / 1000
            if (luma > 24) bright++
            samples++
        }
        return bright * 50 < samples   // under 2% of samples above near-black
    }
}

/** A Recent apps tile in dp (Paper "15 · Recent apps": two 16:9 rows in the 446dp content area). */
internal const val TILE_W_DP = 384
internal const val TILE_H_DP = 216

/** The tile's size in pixels on this screen (768x432 at the box's density 2.0): nothing upscaled. */
internal fun previewSize(context: Context): Pair<Int, Int> {
    val d = context.resources.displayMetrics.density
    return (TILE_W_DP * d).toInt() to (TILE_H_DP * d).toInt()
}

/** Card previews: one small JPEG per app in app storage, plus a small in-memory cache. */
internal object Previews {
    private val diskLock = Any()

    // 12 apps x 768x432 at 2 bytes per pixel (RGB_565 from disk; ARGB right after a capture) fits.
    private val memory = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private fun dir(context: Context) = File(context.filesDir, "recents")
    private fun file(context: Context, pkg: String) = File(dir(context), "$pkg.jpg")

    fun store(context: Context, pkg: String, bitmap: Bitmap) {
        memory.put(pkg, bitmap)
        synchronized(diskLock) {
            runCatching {
                val f = file(context, pkg)
                f.parentFile?.mkdirs()
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                if (!tmp.renameTo(f)) {
                    tmp.copyTo(f, overwrite = true)
                    tmp.delete()
                }
            }.onFailure { Log.w(TAG, "saving preview of $pkg failed", it) }
        }
    }

    fun forget(context: Context, pkg: String) {
        memory.remove(pkg)
        synchronized(diskLock) {
            file(context, pkg).delete()
        }
    }

    fun pruneUninstalled(context: Context, activePackages: Set<String>) {
        synchronized(diskLock) {
            val d = dir(context)
            if (!d.isDirectory) return
            val pm = context.packageManager
            d.listFiles()?.forEach { f ->
                if (!f.name.endsWith(".jpg")) return@forEach
                val pkg = f.name.removeSuffix(".jpg")
                if (pkg in activePackages) return@forEach
                val installed = runCatching {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                    true
                }.getOrDefault(false)
                if (!installed) {
                    memory.remove(pkg)
                    f.delete()
                }
            }
        }
    }

    fun load(context: Context, pkg: String): Bitmap? {
        memory.get(pkg)?.let { return it }
        val b = synchronized(diskLock) {
            val f = file(context, pkg)
            if (!f.isFile) return@synchronized null
            BitmapFactory.decodeFile(
                f.path,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 },
            )
        } ?: return null
        memory.put(pkg, b)
        return b
    }
}
