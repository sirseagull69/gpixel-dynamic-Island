package de.sirseagull.pixelisland.assistant

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.widget.Toast
import de.sirseagull.pixelisland.island.IslandBus

/** Macht die App als "Digitaler Assistent" auswählbar. */
class AssistantService : VoiceInteractionService()

class AssistantSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AssistantSession(this)
}

/**
 * Power-Knopf lange gedrückt -> diese Sitzung startet. Statt eines eigenen
 * Fensters sagen wir nur der Pille Bescheid und schließen die Sitzung sofort.
 */
class AssistantSession(private val service: AssistantSessionService) : VoiceInteractionSession(service) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        if (IslandBus.overlayRunning.value) {
            IslandBus.assistantRequests.tryEmit(Unit)
        } else {
            Toast.makeText(context, "Pixel Island: Bedienungshilfe ist aus", Toast.LENGTH_LONG).show()
        }
        Handler(Looper.getMainLooper()).post { hide() }
    }
}

/**
 * Android verlangt zu jedem Assistenten einen Spracherkennungs-Dienst.
 * Wir erkennen selbst nichts, sondern nutzen den von Google (siehe AssistantEngine).
 */
class StubRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_CLIENT)
    }
    override fun onCancel(listener: Callback?) {}
    override fun onStopListening(listener: Callback?) {}
}
