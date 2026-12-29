package com.jio.franklin.voice.engine

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString

/** What OK on a chip or tile does. */
sealed interface AssistAction {
    /** Launch an intent (tune a channel, resume, open details, open an app or a settings page) and dismiss. */
    data class Launch(val intent: Intent) : AssistAction
    /** Ask a follow-up as if it had been spoken. */
    data class Ask(val text: String) : AssistAction
    /** Start listening again. */
    data object Listen : AssistAction
}

enum class TileShape { Wide, Poster }

@Immutable
data class Tile(
    val key: String,
    val title: String,
    val subtitle: String?,
    val imageUrl: String?,
    val shape: TileShape,
    val action: AssistAction,
    /** Live channel number shown in the corner badge, with the red live dot. */
    val badge: String? = null,
    val live: Boolean = false,
    /** 0..100 watch or live EPG progress bar. */
    val progress: Int? = null,
    /** Text drawn on the artwork when there is no image (channel name, app name). */
    val monogram: String? = null,
    /** "See all" style tile. */
    val more: Boolean = false,
    /** IMDb/TMDB rating badge (e.g. "8.4"). */
    val rating: String? = null,
    /** Compact media type pill (e.g. "LIVE", "MOVIE", "SERIES"). */
    val mediaType: String? = null,
    /** Rich metadata line shown in the focused detail strip (year · runtime · genres · rating or EPG window). */
    val detailMeta: String? = null,
    /** 1-line synopsis or EPG programme detail shown when this tile has focus. */
    val overview: String? = null,
)

@Immutable
data class Chip(val label: String, val action: AssistAction, val external: Boolean = false, val dot: Boolean = false)

@Immutable
data class Answer(
    val query: String,
    val headline: AnnotatedString,
    val tiles: List<Tile> = emptyList(),
    val followUps: List<Chip> = emptyList(),
    /** Shown in the history list of the full-screen view. */
    val historyTitle: String,
    val historySubtitle: String,
    /** Close by itself after this long (volume, media keys). */
    val autoDismissMs: Long? = null,
    /** True while Stage 2 add-on/global search is still streaming in behind instant local results. */
    val searchingMore: Boolean = false,
)

enum class ErrorKind { NotHeard, Offline, NoMicrophone, NoRecognizer }

sealed interface Phase {
    data object Idle : Phase
    data class Listening(val partial: String) : Phase
    data class Thinking(val query: String, val status: AnnotatedString) : Phase
    data class Answered(val answer: Answer) : Phase
    data class Failed(val kind: ErrorKind, val query: String?) : Phase
}

@Immutable
data class AssistantState(
    val phase: Phase = Phase.Idle,
    val suggestions: List<Chip> = emptyList(),
    val tryChips: List<Chip> = emptyList(),
    val history: List<Answer> = emptyList(),
    val expanded: Boolean = false,
    val online: Boolean = true,
    /** Increments every time the overlay is invoked; restarts the entrance animation. */
    val invocation: Int = 0,
    /** Closing: the overlay plays its exit and then calls [AssistantController.finishClose]. */
    val closing: Boolean = false,
)
