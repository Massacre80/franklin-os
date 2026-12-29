package com.jio.franklin.voice.engine

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.util.Log

/** One row of the launcher's assistant search provider (see the launcher's AssistantSearchContract). */
data class LauncherItem(
    val kind: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val data: String?,
    val intent: Intent?,
    val live: Boolean,
    val year: Int?,
    val durationMs: Long?,
    val backdrop: String?,
    val channelNumber: Int?,
    val group: String?,
    val nowTitle: String?,
    val nowEndMs: Long?,
    val progress: Int?,
    val airMs: Long?,
    val source: String?,
    val rating: String? = null,
    val genres: String? = null,
    val overview: String? = null,
    val nowStartMs: Long? = null,
    val mediaType: String? = null,
)

data class LauncherStatus(
    val addons: Boolean, val live: Boolean, val calendar: Boolean, val continueWatching: Boolean,
    val addonCount: Int, val channelCount: Int,
)

/**
 * Client for the launcher's content provider (`<home package>.search`, protected by
 * android.permission.GLOBAL_SEARCH). Everything the launcher knows (add-on catalogs, Live TV and
 * what's on now, Continue Watching, the Calendar) comes through here, filtered by the launcher's
 * own Assistant settings.
 */
class LauncherSource(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    /** The provider authority of the current home app, resolved once per session. */
    val authority: String? by lazy {
        val pm = context.packageManager
        val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            ?.activityInfo?.packageName
        listOfNotNull(home?.let { "$it.search" }, "com.franklin.tv.search")
            .firstOrNull { pm.resolveContentProvider(it, PackageManager.ComponentInfoFlags.of(0)) != null }
    }

    val homePackage: String? get() = authority?.removeSuffix(".search")

    fun status(): LauncherStatus? = query("status", emptyMap())?.use { c ->
        if (!c.moveToFirst()) return@use null
        LauncherStatus(
            addons = c.int("addons") == 1, live = c.int("live") == 1, calendar = c.int("calendar") == 1,
            continueWatching = c.int("continue") == 1,
            addonCount = c.int("addon_count") ?: 0, channelCount = c.int("channel_count") ?: 0,
        )
    }

    fun live(
        q: String? = null,
        group: String? = null,
        nowOnly: Boolean = false,
        fromMs: Long? = null,
        toMs: Long? = null,
        limit: Int = 20,
        signal: CancellationSignal? = null,
    ) = items(
        "live",
        mapOf(
            "q" to q,
            "group" to group,
            "nowOnly" to if (nowOnly) "1" else null,
            "from" to fromMs?.toString(),
            "to" to toMs?.toString(),
            "limit" to "$limit",
        ),
        signal,
    )

    fun continueWatching(q: String? = null, limit: Int = 12) = items("continue", mapOf("q" to q, "limit" to "$limit"))

    fun calendar(fromMs: Long, toMs: Long, q: String? = null, limit: Int = 20) =
        items("calendar", mapOf("from" to "$fromMs", "to" to "$toMs", "q" to q, "limit" to "$limit"))

    fun catalog(q: String, type: String? = null, limit: Int = 24, signal: CancellationSignal? = null) =
        items("catalog", mapOf("q" to q, "type" to type, "limit" to "$limit"), signal)

    fun searchIntent(q: String): Intent? = homePackage?.let { pkg ->
        Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://search?q=" + Uri.encode(q))).setPackage(pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun guideIntent(): Intent? = homePackage?.let { pkg ->
        Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://livetv")).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun items(path: String, params: Map<String, String?>, signal: CancellationSignal? = null): List<LauncherItem> =
        query(path, params, signal)?.use { c ->
            val out = ArrayList<LauncherItem>(c.count)
            while (c.moveToNext()) {
                val title = c.str("suggest_text_1") ?: continue
                out += LauncherItem(
                    kind = c.str("franklin_kind") ?: "movie",
                    title = title,
                    subtitle = c.str("suggest_text_2"),
                    image = c.str("suggest_result_card_image"),
                    data = c.str("suggest_intent_data"),
                    intent = c.str("franklin_intent")?.let { runCatching { Intent.parseUri(it, Intent.URI_INTENT_SCHEME) }.getOrNull() }
                        ?: c.str("suggest_intent_data")?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(homePackage) },
                    live = c.int("suggest_is_live") == 1,
                    year = c.int("suggest_production_year"),
                    durationMs = c.long("suggest_duration"),
                    backdrop = c.str("franklin_backdrop"),
                    channelNumber = c.int("franklin_channel_number"),
                    group = c.str("franklin_group"),
                    nowTitle = c.str("franklin_now_title"),
                    nowEndMs = c.long("franklin_now_end_ms"),
                    progress = c.int("franklin_progress"),
                    airMs = c.long("franklin_air_ms"),
                    source = c.str("franklin_source"),
                    rating = c.str("franklin_rating"),
                    genres = c.str("franklin_genres"),
                    overview = c.str("franklin_overview"),
                    nowStartMs = c.long("franklin_now_start_ms"),
                    mediaType = c.str("franklin_media_type"),
                )
            }
            out
        } ?: emptyList()

    private fun query(path: String, params: Map<String, String?>, signal: CancellationSignal? = null): Cursor? {
        val auth = authority ?: return null
        val uri = Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(auth).appendPath(path).apply {
            params.forEach { (k, v) -> if (!v.isNullOrBlank()) appendQueryParameter(k, v) }
        }.build()
        return runCatching { resolver.query(uri, null, null as Bundle?, signal) }
            .onFailure { Log.w(TAG, "launcher query $path failed", it) }
            .getOrNull()
    }

    private companion object { const val TAG = "FranklinAssistant" }
}

internal fun Cursor.idx(name: String): Int = getColumnIndex(name)
internal fun Cursor.str(name: String): String? = idx(name).takeIf { it >= 0 && !isNull(it) }?.let { getString(it) }?.takeIf { it.isNotBlank() }
internal fun Cursor.int(name: String): Int? = idx(name).takeIf { it >= 0 && !isNull(it) }?.let { runCatching { getInt(it) }.getOrNull() }
internal fun Cursor.long(name: String): Long? = idx(name).takeIf { it >= 0 && !isNull(it) }?.let { runCatching { getLong(it) }.getOrNull() }
