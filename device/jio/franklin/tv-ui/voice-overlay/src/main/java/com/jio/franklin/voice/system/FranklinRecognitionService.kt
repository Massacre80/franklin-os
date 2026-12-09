package com.jio.franklin.voice.system

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * VoiceInteractionService requires a recognitionService. This one only forwards to the
 * system recognizer (Settings.Secure.VOICE_RECOGNITION_SERVICE, e.g. Google's), is bound
 * only with BIND_VOICE_INTERACTION and is not selectable as the default.
 */
class FranklinRecognitionService : RecognitionService() {

    private var delegate: SpeechRecognizer? = null

    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        release()
        val target = systemRecognizer()
        if (target == null) {
            runCatching { listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
            return
        }
        delegate = SpeechRecognizer.createSpeechRecognizer(this, target).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = forward { listener.readyForSpeech(params) }
                override fun onBeginningOfSpeech() = forward { listener.beginningOfSpeech() }
                override fun onRmsChanged(rmsdB: Float) = forward { listener.rmsChanged(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) = forward { listener.bufferReceived(buffer) }
                override fun onEndOfSpeech() = forward { listener.endOfSpeech() }
                override fun onError(error: Int) = forward { listener.error(error) }
                override fun onResults(results: Bundle?) = forward { listener.results(results) }
                override fun onPartialResults(partialResults: Bundle?) = forward { listener.partialResults(partialResults) }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            startListening(recognizerIntent)
        }
    }

    override fun onStopListening(listener: Callback) {
        delegate?.stopListening()
    }

    override fun onCancel(listener: Callback) {
        release()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        delegate?.destroy()
        delegate = null
    }

    private fun systemRecognizer(): ComponentName? {
        val configured = Settings.Secure.getString(contentResolver, "voice_recognition_service")
            ?.let(ComponentName::unflattenFromString)
        if (configured != null && configured.packageName != packageName) return configured
        return packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .firstOrNull { it.packageName != packageName }
    }

    private inline fun forward(block: () -> Unit) {
        runCatching(block)
    }
}
