package com.jio.franklin.voice.engine

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The assistant's state machine (spec 04/06): idle → listening → thinking → answer / error.
 * Lives as long as the session; [onInvoke] is the mic key (or the launcher's mic button).
 */
class AssistantController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onDismiss: () -> Unit,
) : SpeechInput.Events {

    private val assistant = Assistant(context)
    private val speech = SpeechInput(context, this)

    private val _state = MutableStateFlow(AssistantState())
    val state: StateFlow<AssistantState> = _state.asStateFlow()

    /** Mic level 0..1, separate from [state] so only the glow and the bars redraw. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private var visible = false
    private var work: Job? = null
    private var autoDismiss: Job? = null

    // ---- Session events --------------------------------------------------------------------

    fun onInvoke() {
        if (!visible) {
            visible = true
            _state.value = AssistantState(invocation = _state.value.invocation + 1, online = assistant.device.isOnline())
            scope.launch {
                val (chips, tries) = withContext(Dispatchers.IO) { assistant.idleChips() }
                _state.update { it.copy(suggestions = chips, tryChips = tries) }
            }
            listen()
            return
        }
        // Mic key while open: listening → stop and send; anything else → listen again (follow-up).
        if (_state.value.phase is Phase.Listening) speech.finish() else listen()
    }

    /**
     * Close with the exit animation: the overlay fades and drops away, then [finishClose] hides
     * the session. A fallback hides it anyway if the overlay never reports back.
     */
    fun close() {
        if (_state.value.closing || !visible) return
        speech.cancel(); work?.cancel(); autoDismiss?.cancel(); _level.value = 0f
        _state.update { it.copy(closing = true) }
        closeFallback?.cancel()
        closeFallback = scope.launch { delay(600); finishClose() }
    }

    /** Called by the overlay when its exit animation is done. */
    fun finishClose() {
        closeFallback?.cancel(); closeFallback = null
        if (_state.value.closing) onDismiss()
    }

    private var closeFallback: Job? = null

    fun onHidden() {
        closeFallback?.cancel(); closeFallback = null
        visible = false
        speech.cancel()
        work?.cancel()
        autoDismiss?.cancel()
        _level.value = 0f
    }

    fun destroy() {
        onHidden()
        speech.destroy()
        assistant.destroy()
    }

    /** Back (spec 06). Returns false when the overlay should close. */
    fun onBack(): Boolean {
        val s = _state.value
        return when {
            s.phase is Phase.Listening || s.phase is Phase.Thinking -> {
                speech.cancel(); work?.cancel(); _level.value = 0f
                _state.update { it.copy(phase = Phase.Idle) }
                true
            }
            s.expanded -> { _state.update { it.copy(expanded = false) }; true }
            else -> false
        }
    }

    // ---- UI events -------------------------------------------------------------------------

    fun listen() {
        autoDismiss?.cancel()
        work?.cancel()
        _level.value = 0f
        // The mic while the overlay is on its way out brings it back.
        closeFallback?.cancel(); closeFallback = null
        _state.update { it.copy(phase = Phase.Listening(""), closing = false) }
        speech.start()
    }

    /** Done (listening) / Stop (thinking). */
    fun stop() {
        when (_state.value.phase) {
            is Phase.Listening -> speech.finish()
            is Phase.Thinking -> { work?.cancel(); _state.update { it.copy(phase = Phase.Idle) } }
            else -> Unit
        }
    }

    fun perform(action: AssistAction) {
        when (action) {
            is AssistAction.Launch -> launch(action)
            is AssistAction.Ask -> handle(action.text)
            AssistAction.Listen -> listen()
        }
    }

    fun setExpanded(expanded: Boolean) = _state.update { it.copy(expanded = expanded) }

    /** Re-open an earlier answer from the full-screen history. */
    fun showHistory(answer: Answer) = _state.update { it.copy(phase = Phase.Answered(answer)) }

    fun newChat() = _state.update { it.copy(history = emptyList(), phase = Phase.Idle, expanded = false) }

    fun retry() {
        val s = _state.value.phase
        val q = (s as? Phase.Failed)?.query
        _state.update { it.copy(online = assistant.device.isOnline()) }
        if (q != null && s.kind == ErrorKind.Offline) handle(q) else listen()
    }

    // ---- Speech ----------------------------------------------------------------------------

    override fun onReady() = Unit
    override fun onRms(level: Float) { _level.value = _level.value * 0.6f + level * 0.4f }
    override fun onPartial(text: String) = _state.update { it.copy(phase = Phase.Listening(text)) }
    override fun onFinal(hypotheses: List<String>) {
        _level.value = 0f
        val primary = hypotheses.firstOrNull().orEmpty()
        if (primary.isNotBlank()) handle(primary, hypotheses) else onError(ErrorKind.NotHeard)
    }
    override fun onError(kind: ErrorKind) {
        _level.value = 0f
        _state.update { it.copy(phase = Phase.Failed(kind, null), online = assistant.device.isOnline()) }
    }

    // ---- Work ------------------------------------------------------------------------------

    private fun handle(text: String, hypotheses: List<String> = listOf(text)) {
        autoDismiss?.cancel()
        work?.cancel()
        speech.cancel()
        val command = CommandParser.parse(text)
        _state.update { it.copy(phase = Phase.Thinking(text, assistant.thinkingText(command, text))) }
        work = scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    assistant.run(
                        cmd = command,
                        query = text,
                        hypotheses = hypotheses,
                        onPartial = { partialAnswer ->
                            _state.update { cur ->
                                // Only show Stage 1 instant results while we're still on this query.
                                val thinking = cur.phase as? Phase.Thinking
                                if (thinking != null && thinking.query == text) {
                                    cur.copy(phase = Phase.Answered(partialAnswer))
                                } else cur
                            }
                        },
                    )
                }
            }.getOrElse { e -> Log.w(TAG, "assistant failed for '$text'", e); Outcome.Fail(ErrorKind.NotHeard) }
            when (outcome) {
                is Outcome.Act -> launch(outcome.action)
                Outcome.Dismiss -> close()
                is Outcome.Fail -> _state.update { it.copy(phase = Phase.Failed(outcome.kind, text), online = assistant.device.isOnline()) }
                is Outcome.Show -> {
                    _state.update { it.copy(phase = Phase.Answered(outcome.answer), history = it.history + outcome.answer) }
                    outcome.answer.autoDismissMs?.let { ms -> autoDismiss = scope.launch { delay(ms); close() } }
                }
            }
        }
    }

    private fun launch(action: AssistAction.Launch) {
        try {
            context.startActivity(Intent(action.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            close()
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "nothing handles ${action.intent}", e)
            couldNotOpen()
        } catch (e: SecurityException) {
            Log.w(TAG, "not allowed to start ${action.intent}", e)
            couldNotOpen()
        }
    }

    private fun couldNotOpen() {
        val note = Answer(
            query = "", headline = androidx.compose.ui.text.AnnotatedString("That couldn't be opened on this box."),
            historyTitle = "Couldn't open", historySubtitle = "Not available",
        )
        _state.update { it.copy(phase = Phase.Answered(note)) }
    }

    private companion object { const val TAG = "FranklinAssistant" }
}
