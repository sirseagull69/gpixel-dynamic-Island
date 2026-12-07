package de.sirseagull.pixelisland.island

import android.graphics.Bitmap
import android.graphics.Rect
import android.media.session.MediaController
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** Gemeinsamer Zustand aller Dienste (alle laufen im selben Prozess). */
object IslandBus {
    val media = MutableStateFlow<MediaInfo?>(null)
    val charging = MutableStateFlow<ChargeInfo?>(null)
    val timer = MutableStateFlow<TimerInfo?>(null)
    val timerRinging = MutableStateFlow(false)
    val assistant = MutableStateFlow<AssistantInfo?>(null)
    val micLevel = MutableStateFlow(0f)

    /** Lage des Kamera-Lochs (Hochformat), Querformat, und ob die Statusleiste sichtbar ist. */
    val cutout = MutableStateFlow<Rect?>(null)
    val landscape = MutableStateFlow(false)
    val barsVisible = MutableStateFlow(true)

    /** Verschiebung der Pille nach oben/unten in dp (Einstellung). */
    val offsetDp = MutableStateFlow(0f)

    /** Wird ausgelöst, wenn der Assistent starten soll (Power-Knopf oder Test-Knopf). */
    val assistantRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** true, solange die Bedienungshilfe läuft (also die Pille sichtbar sein kann). */
    val overlayRunning = MutableStateFlow(false)
}

data class MediaInfo(
    val title: String,
    val artist: String,
    val appLabel: String,
    val art: Bitmap?,
    val playing: Boolean,
    val position: Long,
    val positionTime: Long,
    val speed: Float,
    val duration: Long,
    val controller: MediaController,
) {
    fun currentPosition(now: Long): Long {
        if (!playing) return position
        val p = position + ((now - positionTime) * speed).toLong()
        return if (duration > 0) p.coerceIn(0, duration) else p.coerceAtLeast(0)
    }
}

data class ChargeInfo(val level: Int, val until: Long)

data class TimerInfo(val end: Long, val totalMs: Long)

enum class Phase { LISTENING, THINKING, ANSWER, ERROR }

data class AssistantInfo(
    val phase: Phase,
    val transcript: String = "",
    val answer: String = "",
)
