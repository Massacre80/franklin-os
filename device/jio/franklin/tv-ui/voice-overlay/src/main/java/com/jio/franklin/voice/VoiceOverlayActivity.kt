package com.jio.franklin.voice

import android.app.Activity
import android.os.Bundle
import android.util.Log
import com.jio.franklin.voice.system.FranklinAssistantService

/**
 * Invisible entry point (Theme.NoDisplay) for the launcher's mic button and voice-search intents.
 * It asks the assistant service to show its session over whatever is on screen and finishes;
 * the app underneath is never covered by an activity, so playback keeps running.
 */
class VoiceOverlayActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!FranklinAssistantService.show()) {
            Log.w("FranklinAssistant", "Assistant service is not active; is this app the ASSISTANT role holder?")
        }
        finish()
    }
}
