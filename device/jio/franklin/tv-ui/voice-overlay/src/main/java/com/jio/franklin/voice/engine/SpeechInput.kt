package com.jio.franklin.voice.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** Thin wrapper over the system SpeechRecognizer (Google's on this box). Main thread only. */
class SpeechInput(private val context: Context, private val events: Events) {

    interface Events {
        fun onReady()
        fun onRms(level: Float)
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onError(kind: ErrorKind)
    }

    private var recognizer: SpeechRecognizer? = null
    private var lastPartial = ""
    var listening = false
        private set

    fun start() {
        cancel()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            events.onError(ErrorKind.NoMicrophone); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            events.onError(ErrorKind.NoRecognizer); return
        }
        lastPartial = ""
        listening = true
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(listener)
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            })
        }
    }

    /** User pressed Done / the mic key again: stop recording and wait for the final result. */
    fun finish() {
        if (!listening) return
        recognizer?.stopListening()
    }

    fun cancel() {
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
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) {
                lastPartial = text
                events.onPartial(text)
            }
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.takeIf { it.isNotBlank() } ?: lastPartial
            release()
            if (text.isBlank()) events.onError(ErrorKind.NotHeard) else events.onFinal(text)
        }

        override fun onError(error: Int) {
            val wasListening = listening
            listening = false
            release()
            // Stopped early but we already heard words: use them.
            if (lastPartial.isNotBlank() && error in setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT)) {
                events.onFinal(lastPartial); return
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

    private fun release() {
        recognizer?.destroy()
        recognizer = null
    }
}
