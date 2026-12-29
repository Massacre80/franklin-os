package com.jio.franklin.voice.engine

import android.app.SearchManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.net.Uri
import android.os.CancellationSignal
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.xmlpull.v1.XmlPullParser

/** A result from another app's global-search provider (YouTube, Play Store, ...). */
data class AppResult(val appLabel: String, val packageName: String, val title: String, val subtitle: String?, val image: String?, val intent: Intent)

/**
 * Android TV global search, the platform way: every app that declares a searchable activity with
 * `includeInGlobalSearch` exposes a SearchManager suggestion provider. This queries those
 * providers (the same contract the system search UI uses) and turns rows into launch intents.
 */
class GlobalSearchSource(private val context: Context, private val exclude: () -> String?) {

    private data class Searchable(
        val component: ComponentName, val label: String, val authority: String, val path: String?,
        val selection: String?, val intentAction: String?, val intentData: String?,
    )

    private val searchables: List<Searchable> by lazy { discover() }

    suspend fun search(query: String, perApp: Int = 6, signal: CancellationSignal? = null): List<AppResult> = coroutineScope {
        val skip = exclude()
        searchables
            .filter { it.component.packageName != skip }
            .map { s ->
                async(Dispatchers.IO) {
                    val localSignal = CancellationSignal()
                    signal?.setOnCancelListener { localSignal.cancel() }
                    try {
                        withTimeoutOrNull(PER_PROVIDER_TIMEOUT_MS) {
                            runCatching { querySearchable(s, query, perApp, localSignal) }
                                .onFailure { Log.w("FranklinAssistant", "global search ${s.authority} failed: ${it.message}") }
                                .getOrDefault(emptyList())
                        }.orEmpty()
                    } finally {
                        if (!localSignal.isCanceled) localSignal.cancel()
                    }
                }
            }
            .awaitAll()
            .flatten()
    }

    private fun querySearchable(s: Searchable, query: String, limit: Int, signal: CancellationSignal?): List<AppResult> {
        val b = Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(s.authority)
        s.path?.let { b.appendEncodedPath(it) }
        b.appendPath(SearchManager.SUGGEST_URI_PATH_QUERY)
        val args = if (s.selection != null) arrayOf(query) else { b.appendPath(query); null }
        b.appendQueryParameter(SearchManager.SUGGEST_PARAMETER_LIMIT, limit.toString())
        val cursor = context.contentResolver.query(b.build(), null, s.selection, args, null, signal) ?: return emptyList()
        return cursor.use { c ->
            val out = ArrayList<AppResult>()
            while (c.moveToNext() && out.size < limit) {
                val title = c.str(SearchManager.SUGGEST_COLUMN_TEXT_1) ?: continue
                val action = c.str(SearchManager.SUGGEST_COLUMN_INTENT_ACTION) ?: s.intentAction ?: Intent.ACTION_SEARCH
                var data = c.str(SearchManager.SUGGEST_COLUMN_INTENT_DATA) ?: s.intentData
                c.str(SearchManager.SUGGEST_COLUMN_INTENT_DATA_ID)?.let { id -> data = (data ?: "") + "/" + Uri.encode(id) }
                val intent = Intent(action).setComponent(s.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                data?.let { intent.data = Uri.parse(it) }
                c.str(SearchManager.SUGGEST_COLUMN_INTENT_EXTRA_DATA)?.let { intent.putExtra(SearchManager.EXTRA_DATA_KEY, it) }
                intent.putExtra(SearchManager.USER_QUERY, query)
                c.str(SearchManager.SUGGEST_COLUMN_QUERY)?.let { intent.putExtra(SearchManager.QUERY, it) }
                out += AppResult(
                    appLabel = s.label, packageName = s.component.packageName, title = title,
                    subtitle = c.str(SearchManager.SUGGEST_COLUMN_TEXT_2),
                    image = c.str(SearchManager.SUGGEST_COLUMN_RESULT_CARD_IMAGE) ?: c.str(SearchManager.SUGGEST_COLUMN_ICON_1)
                        ?.let { icon -> if (icon.all(Char::isDigit)) "android.resource://${s.component.packageName}/$icon" else icon },
                    intent = intent,
                )
            }
            out
        }
    }

    private fun discover(): List<Searchable> {
        val pm = context.packageManager
        val found = pm.queryIntentActivities(Intent(Intent.ACTION_SEARCH), PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
        return found.mapNotNull { ri -> parse(pm, ri.activityInfo) }
    }

    private fun parse(pm: PackageManager, ai: ActivityInfo): Searchable? {
        val xml: XmlResourceParser = ai.loadXmlMetaData(pm, "android.app.searchable") ?: return null
        val res = runCatching { pm.getResourcesForApplication(ai.applicationInfo) }.getOrNull() ?: return null
        xml.use { p ->
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG || p.name != "searchable") continue
                fun attr(name: String): String? {
                    val resId = p.getAttributeResourceValue(ANDROID_NS, name, 0)
                    return if (resId != 0) runCatching { res.getString(resId) }.getOrNull() else p.getAttributeValue(ANDROID_NS, name)
                }
                if (attr("includeInGlobalSearch")?.toBooleanStrictOrNull() != true) return null
                val authority = attr("searchSuggestAuthority") ?: return null
                return Searchable(
                    component = ComponentName(ai.packageName, ai.name),
                    label = ai.applicationInfo.loadLabel(pm).toString(),
                    authority = authority,
                    path = attr("searchSuggestPath"),
                    selection = attr("searchSuggestSelection"),
                    intentAction = attr("searchSuggestIntentAction"),
                    intentData = attr("searchSuggestIntentData"),
                )
            }
        }
        return null
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        const val PER_PROVIDER_TIMEOUT_MS = 1_800L
    }
}
