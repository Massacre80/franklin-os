package com.jio.franklin.ime

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.util.Locale

/** What the keyboard shows while typing by voice. */
data class DictationUi(
    val listening: Boolean,
    val partial: String = "",
    val level: Float = 0f,
    val message: String? = null,
)

/**
 * Voice typing for the keyboard: one [SpeechRecognizer] on the system's default recognition
 * service. Partial words go to [onPartial] (shown as composing text in the field), the final
 * text to [onFinal]. Everything runs on the main thread, as SpeechRecognizer requires.
 */
class Dictation(
    private val context: Context,
    private val onUi: (DictationUi?) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null
    private var lastPartial = ""
    var active = false
        private set

    fun start() {
        if (active) return
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onUi(DictationUi(listening = false, message = "Microphone access is off for the keyboard"))
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onUi(DictationUi(listening = false, message = "Voice typing isn't available"))
            return
        }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        lastPartial = ""
        active = true
        onUi(DictationUi(listening = true))
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName),
        )
    }

    /** OK / mic again: stop listening and type what was heard. */
    fun finish() {
        if (active) recognizer?.stopListening()
    }

    /** Back / keyboard hidden: drop it, type nothing. */
    fun cancel() {
        if (!active) return
        active = false
        recognizer?.cancel()
        onPartial("")
        onUi(null)
    }

    fun destroy() {
        active = false
        recognizer?.destroy()
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (!active) return
            onUi(DictationUi(listening = true, partial = lastPartial, level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!active) return
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isBlank()) return
            lastPartial = text
            onPartial(text)
            onUi(DictationUi(listening = true, partial = text))
        }

        override fun onResults(results: Bundle?) {
            if (!active) return
            active = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() } ?: lastPartial
            if (text.isNotBlank()) onFinal(text) else onPartial("")
            onUi(null)
        }

        override fun onError(error: Int) {
            if (!active) return
            active = false
            Log.w(TAG, "recognizer error $error")
            if (lastPartial.isNotBlank()) {
                onFinal(lastPartial)
                onUi(null)
                return
            }
            onPartial("")
            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "Voice typing needs the internet"
                SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Can't hear the remote's mic"
                else -> "Voice typing isn't available right now"
            }
            onUi(DictationUi(listening = false, message = message))
        }
    }

    private companion object { const val TAG = "FranklinDictation" }
}
