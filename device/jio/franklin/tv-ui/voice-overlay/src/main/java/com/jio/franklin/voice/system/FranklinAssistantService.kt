package com.jio.franklin.voice.system

import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession

/**
 * The box's assistant. Bound by the system while this app holds android.app.role.ASSISTANT;
 * the remote's mic key (KEYCODE_ASSIST) then arrives as a session show request.
 */
class FranklinAssistantService : VoiceInteractionService() {

    override fun onReady() {
        super.onReady()
        // The assistant answers from the box's own data: never ask the system to collect the
        // foreground app's view structure or a screenshot on each mic press (time + memory).
        setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
        active = this
    }

    override fun onShutdown() {
        if (active === this) active = null
        super.onShutdown()
    }

    override fun onDestroy() {
        if (active === this) active = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var active: FranklinAssistantService? = null

        /**
         * Shows the assistant from inside this app (the launcher's mic button arrives as an
         * activity intent). Returns false when this app isn't the active assistant.
         */
        fun show(args: Bundle = Bundle()): Boolean {
            val service = active ?: return false
            service.showSession(args, VoiceInteractionSession.SHOW_SOURCE_APPLICATION)
            return true
        }
    }
}
