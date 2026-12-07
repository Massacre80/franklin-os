package com.nuvio.tv.core.launcher

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tvprovider.media.tv.TvContractCompat
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "WatchNextRepo"

@Immutable
data class WatchNextProgramItem(
    val id: Long,
    val title: String,
    val subtitle: String?,
    val packageName: String,
    val appLabel: String,
    val posterArtUri: String?,
    val thumbnailUri: String?,
    val intentUri: String?,
    val playbackPositionMs: Long,
    val durationMs: Long,
    val lastEngagementMs: Long,
    val watchNextType: Int
) {
    val progressFraction: Float
        get() = if (durationMs > 0L && playbackPositionMs > 0L) {
            (playbackPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val artworkUri: String?
        get() = thumbnailUri?.takeIf { it.isNotBlank() } ?: posterArtUri?.takeIf { it.isNotBlank() }
}

/**
 * Privileged Android TV TvProvider WatchNext reader.
 *
 * Queries [TvContractCompat.WatchNextPrograms.CONTENT_URI] for third-party streaming
 * Continue Watching entries (Netflix, JioHotstar, Prime Video, YouTube, Stremio, Plex, etc.).
 * Wrapped in [runCatching] so sideloaded installs without priv-app EPG permissions degrade
 * gracefully with an empty list.
 */
@Singleton
class WatchNextRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val _programs = MutableStateFlow<List<WatchNextProgramItem>>(emptyList())
    val programs: StateFlow<List<WatchNextProgramItem>> = _programs.asStateFlow()

    private val appLabelCache = mutableMapOf<String, String>()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            // Trigger async refresh on any provider update
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                refresh()
            }
        }
    }

    init {
        runCatching {
            context.contentResolver.registerContentObserver(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                true,
                observer
            )
        }.onFailure {
            Log.d(TAG, "WatchNext observer unavailable (not priv-app?): ${it.message}")
        }
    }

    suspend fun refresh(): List<WatchNextProgramItem> = withContext(Dispatchers.IO) {
        val loaded = runCatching { queryWatchNextPrograms() }
            .onFailure { Log.d(TAG, "WatchNext query skipped/denied: ${it.message}") }
            .getOrDefault(emptyList())
        _programs.value = loaded
        loaded
    }

    private fun queryWatchNextPrograms(): List<WatchNextProgramItem> {
        val projection = arrayOf(
            TvContractCompat.WatchNextPrograms._ID,
            TvContractCompat.WatchNextPrograms.COLUMN_TITLE,
            TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_TITLE,
            TvContractCompat.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContractCompat.WatchNextPrograms.COLUMN_THUMBNAIL_URI,
            TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI,
            TvContractCompat.WatchNextPrograms.COLUMN_PACKAGE_NAME,
            TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_DURATION_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE
        )

        val items = mutableListOf<WatchNextProgramItem>()
        context.contentResolver.query(
            TvContractCompat.WatchNextPrograms.CONTENT_URI,
            projection,
            null,
            null,
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms._ID)
            val titleIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_TITLE)
            val epTitleIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_TITLE)
            val seasonIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER)
            val episodeIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER)
            val posterIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI)
            val thumbIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_THUMBNAIL_URI)
            val intentIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI)
            val pkgIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_PACKAGE_NAME)
            val posIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS)
            val durIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_DURATION_MILLIS)
            val engagedIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS)
            val typeIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE)

            while (cursor.moveToNext()) {
                val pkg = if (pkgIdx >= 0) cursor.getString(pkgIdx).orEmpty() else ""
                // Exclude our own package so Nuvio's internal Continue Watching doesn't duplicate
                if (pkg == context.packageName) continue

                val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty().trim() else ""
                if (title.isEmpty()) continue

                val season = if (seasonIdx >= 0) cursor.getString(seasonIdx)?.trim() else null
                val episode = if (episodeIdx >= 0) cursor.getString(episodeIdx)?.trim() else null
                val epTitle = if (epTitleIdx >= 0) cursor.getString(epTitleIdx)?.trim() else null
                val episodeCode = buildString {
                    if (!season.isNullOrEmpty()) append("S").append(season)
                    if (!episode.isNullOrEmpty()) append("E").append(episode)
                }.takeIf { it.isNotEmpty() }

                val subtitle = listOfNotNull(episodeCode, epTitle?.takeIf { it.isNotEmpty() })
                    .joinToString(" · ")
                    .takeIf { it.isNotEmpty() }

                items += WatchNextProgramItem(
                    id = if (idIdx >= 0) cursor.getLong(idIdx) else 0L,
                    title = title,
                    subtitle = subtitle,
                    packageName = pkg,
                    appLabel = resolveAppLabel(pkg),
                    posterArtUri = if (posterIdx >= 0) cursor.getString(posterIdx) else null,
                    thumbnailUri = if (thumbIdx >= 0) cursor.getString(thumbIdx) else null,
                    intentUri = if (intentIdx >= 0) cursor.getString(intentIdx) else null,
                    playbackPositionMs = if (posIdx >= 0 && !cursor.isNull(posIdx)) cursor.getLong(posIdx) else 0L,
                    durationMs = if (durIdx >= 0 && !cursor.isNull(durIdx)) cursor.getLong(durIdx) else 0L,
                    lastEngagementMs = if (engagedIdx >= 0 && !cursor.isNull(engagedIdx)) cursor.getLong(engagedIdx) else 0L,
                    watchNextType = if (typeIdx >= 0 && !cursor.isNull(typeIdx)) cursor.getInt(typeIdx) else 0
                )
            }
        }
        return items.sortedByDescending { it.lastEngagementMs }
    }

    private fun resolveAppLabel(packageName: String): String {
        if (packageName.isBlank()) return "TV"
        return appLabelCache.getOrPut(packageName) {
            runCatching {
                val pm = context.packageManager
                val appInfo = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrElse {
                packageName.substringAfterLast('.').replaceFirstChar { c -> c.uppercase() }
            }
        }
    }

    fun launch(item: WatchNextProgramItem): Boolean {
        val intent = runCatching {
            item.intentUri?.takeIf { it.isNotBlank() }?.let { uri ->
                Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }.getOrNull() ?: runCatching {
            val pm = context.packageManager
            (pm.getLeanbackLaunchIntentForPackage(item.packageName)
                ?: pm.getLaunchIntentForPackage(item.packageName))?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()

        if (intent == null) return false
        return runCatching {
            context.startActivity(intent)
            true
        }.onFailure {
            Log.w(TAG, "Failed to launch WatchNext item ${item.title}: ${it.message}")
        }.getOrDefault(false)
    }
}

@HiltViewModel
class WatchNextViewModel @Inject constructor(
    private val repository: WatchNextRepository
) : ViewModel() {
    val programs: StateFlow<List<WatchNextProgramItem>> = repository.programs

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            repository.refresh()
        }
    }

    fun launch(item: WatchNextProgramItem) {
        repository.launch(item)
    }
}
