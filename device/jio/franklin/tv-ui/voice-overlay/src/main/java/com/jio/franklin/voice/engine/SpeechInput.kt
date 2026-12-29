package com.jio.franklin.voice.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Thin wrapper over the system SpeechRecognizer (Google's on this box).
 * Keeps a warm recognizer instance across turns in the same session to eliminate repeated
 * bind/unbind latency, passes top-3 recognition hypotheses, and guards stopListening() with a timeout.
 * Main thread only.
 */
class SpeechInput(private val context: Context, private val events: Events) {

    interface Events {
        fun onReady()
        fun onRms(level: Float)
        fun onPartial(text: String)
        fun onFinal(hypotheses: List<String>)
        fun onError(kind: ErrorKind)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var lastPartial = ""
    var listening = false
        private set

    private val finishTimeout = Runnable {
        if (!listening) return@Runnable
        listening = false
        recognizer?.cancel()
        if (lastPartial.isNotBlank()) events.onFinal(listOf(lastPartial)) else events.onError(ErrorKind.NotHeard)
    }

    fun start() {
        mainHandler.removeCallbacks(finishTimeout)
        if (listening) {
            listening = false
            recognizer?.cancel()
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            events.onError(ErrorKind.NoMicrophone); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            events.onError(ErrorKind.NoRecognizer); return
        }
        lastPartial = ""
        listening = true
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        })
    }

    /** User pressed Done / the mic key again: stop recording and wait for the final result. */
    fun finish() {
        if (!listening) return
        mainHandler.removeCallbacks(finishTimeout)
        mainHandler.postDelayed(finishTimeout, FINISH_TIMEOUT_MS)
        recognizer?.stopListening()
    }

    /** Cancels active recognition while keeping the recognizer warm for instant follow-ups. */
    fun cancel() {
        mainHandler.removeCallbacks(finishTimeout)
        if (listening) {
            listening = false
            recognizer?.cancel()
        }
    }

    /** Destroys the recognizer binding when the overlay hides or session ends. */
    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        listening = false
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = events.onReady()
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = events.onRms(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (!listening) return
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) {
                lastPartial = text
                events.onPartial(text)
            }
        }

        override fun onResults(results: Bundle?) {
            mainHandler.removeCallbacks(finishTimeout)
            listening = false
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                .orEmpty()
            val finalList = if (list.isNotEmpty()) list else listOfNotNull(lastPartial.takeIf { it.isNotBlank() })
            if (finalList.isEmpty()) events.onError(ErrorKind.NotHeard) else events.onFinal(finalList)
        }

        override fun onError(error: Int) {
            mainHandler.removeCallbacks(finishTimeout)
            val wasListening = listening
            listening = false
            // Recreate recognizer after fatal/busy errors so the next turn starts cleanly.
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
                error == SpeechRecognizer.ERROR_CLIENT
            ) {
                destroy()
            }
            // Stopped early but we already heard words: use them.
            if (lastPartial.isNotBlank() && error in setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT)) {
                events.onFinal(listOf(lastPartial)); return
            }
            if (!wasListening && error == SpeechRecognizer.ERROR_CLIENT) return
            events.onError(
                when (error) {
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> ErrorKind.Offline
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_AUDIO -> ErrorKind.NoMicrophone
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> ErrorKind.NoRecognizer
                    else -> ErrorKind.NotHeard
                }
            )
        }
    }

    private companion object {
        const val FINISH_TIMEOUT_MS = 3_000L
    }
}
