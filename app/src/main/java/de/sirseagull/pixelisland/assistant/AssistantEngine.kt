package de.sirseagull.pixelisland.assistant

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import de.sirseagull.pixelisland.island.AssistantInfo
import de.sirseagull.pixelisland.island.IslandBus
import de.sirseagull.pixelisland.island.Phase
import de.sirseagull.pixelisland.island.TimerInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Zuhören -> verstehen -> antworten. Läuft im Hauptthread der Bedienungshilfe. */
class AssistantEngine(private val ctx: Context) {

    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val closer = Runnable { dismiss() }

    /** Wer die Sprache erkennt: erst auf dem Gerät, dann die Google-Dienste der Reihe nach. */
    private sealed class Rec {
        object OnDevice : Rec()
        data class Service(val comp: ComponentName) : Rec()
    }

    private var candidates: List<Rec> = emptyList()
    private var index = 0
    private var gotSpeech = false
    private var preferred: Rec? = null

    fun start() {
        main.removeCallbacks(closer)
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            show(Phase.ERROR, answer = "Mikrofon-Erlaubnis fehlt – öffne die App Pixel Island.")
            closeLater(5000)
            return
        }
        val list = mutableListOf<Rec>()
        preferred?.let { list += it }
        if (SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) list += Rec.OnDevice
        findRecognizers().forEach { list += Rec.Service(it) }
        candidates = list.distinct()
        index = 0
        IslandBus.assistant.value = AssistantInfo(Phase.LISTENING)
        listenWith(index)
    }

    private fun listenWith(i: Int) {
        recognizer?.destroy()
        recognizer = null
        gotSpeech = false
        val rec = candidates.getOrNull(i)
        val sr = try {
            when (rec) {
                Rec.OnDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
                is Rec.Service -> SpeechRecognizer.createSpeechRecognizer(ctx, rec.comp)
                null -> SpeechRecognizer.createSpeechRecognizer(ctx)
            }
        } catch (e: Exception) {
            if (i + 1 < candidates.size) { index = i + 1; listenWith(index) } else fail("Keine Spracherkennung gefunden.")
            return
        }
        recognizer = sr
        sr.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        }
        show(Phase.LISTENING)
        sr.startListening(intent)
    }

    private fun fail(text: String) {
        IslandBus.micLevel.value = 0f
        show(Phase.ERROR, answer = text)
        closeLater(4500)
    }

    /** Mikro-Knopf in der Pille: fertig gesprochen bzw. nochmal fragen. */
    fun micTapped() {
        when (IslandBus.assistant.value?.phase) {
            Phase.LISTENING -> recognizer?.stopListening()
            Phase.THINKING -> {}
            else -> start()
        }
    }

    fun dismiss() {
        main.removeCallbacks(closer)
        recognizer?.cancel()
        IslandBus.micLevel.value = 0f
        IslandBus.assistant.value = null
    }

    fun destroy() {
        dismiss()
        recognizer?.destroy()
        recognizer = null
    }

    /** Unser eigener Stub ist nach der Assistenten-Wahl Standard – also die Google-Dienste gezielt nehmen. */
    private fun findRecognizers(): List<ComponentName> {
        val order = listOf("com.google.android.tts", "com.google.android.as", "com.google.android.googlequicksearchbox")
        return ctx.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .filter { it.packageName != ctx.packageName }
            .sortedBy { order.indexOf(it.packageName).let { i -> if (i < 0) 99 else i } }
    }

    private fun show(phase: Phase, transcript: String? = null, answer: String = "") {
        val old = IslandBus.assistant.value
        IslandBus.assistant.value = AssistantInfo(phase, transcript ?: old?.transcript.orEmpty(), answer)
    }

    private fun closeLater(ms: Long) {
        main.removeCallbacks(closer)
        main.postDelayed(closer, ms)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {
            gotSpeech = true
            preferred = candidates.getOrNull(index)
        }
        override fun onRmsChanged(rmsdB: Float) {
            IslandBus.micLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            IslandBus.micLevel.value = 0f
            show(Phase.THINKING)
        }
        override fun onError(error: Int) {
            IslandBus.micLevel.value = 0f
            val retry = error in setOf(
                SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
            )
            if (retry && !gotSpeech && index + 1 < candidates.size) {
                index++
                main.post { listenWith(index) }
                return
            }
            fail(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Ich hab nichts verstanden."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Kein Netz für die Spracherkennung."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon-Erlaubnis fehlt."
                    else -> "Spracherkennung hat nicht geklappt (Fehler $error)."
                }
            )
        }
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isBlank()) return fail("Ich hab nichts verstanden.")
            preferred = candidates.getOrNull(index)
            show(Phase.THINKING, transcript = text)
            main.postDelayed({
                show(Phase.ANSWER, transcript = text, answer = Commands.run(ctx, text))
                closeLater(8000)
            }, 450)
        }
        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) {
                gotSpeech = true
                preferred = candidates.getOrNull(index)
                show(Phase.LISTENING, transcript = text)
            }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}

/** Kleine lokale Befehle. Alles andere soll später an Origami gehen. */
object Commands {
    private val numbers = mapOf(
        "eine" to 1, "einen" to 1, "eins" to 1, "ein" to 1, "zwei" to 2, "drei" to 3, "vier" to 4,
        "fünf" to 5, "sechs" to 6, "sieben" to 7, "acht" to 8, "neun" to 9, "zehn" to 10,
        "elf" to 11, "zwölf" to 12, "fünfzehn" to 15, "zwanzig" to 20, "dreißig" to 30,
        "vierzig" to 40, "fünfundvierzig" to 45, "fünfzig" to 50, "sechzig" to 60, "neunzig" to 90,
    )

    fun run(ctx: Context, text: String): String {
        val t = text.lowercase(Locale.GERMAN)
        parseTimerSeconds(t)?.let { secs ->
            setTimer(ctx, secs)
            IslandBus.timer.value = TimerInfo(System.currentTimeMillis() + secs * 1000L, secs * 1000L)
            return "Läuft! Ich sag Bescheid – bis dahin siehst du die Restzeit oben in der Pille."
        }
        if ("wie spät" in t || "uhrzeit" in t) {
            return "Es ist " + SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date()) + " Uhr."
        }
        if (("stopp" in t || "abbrechen" in t || "lösch" in t) && "timer" in t) {
            IslandBus.timer.value = null
            return "Timer in der Pille ausgeblendet. Den Wecker-Timer stoppst du in der Uhr-App."
        }
        return "Das kann ich noch nicht. Sobald Origami angebunden ist, beantworte ich dir das."
    }

    fun parseTimerSeconds(t: String): Int? {
        if ("timer" !in t && "erinner" !in t && "wecker" !in t) return null
        if ("halbe stunde" in t) return 1800
        if ("viertelstunde" in t) return 900
        val m = Regex("""(\d+|[a-zäöüß]+)\s*(sekunde|sekunden|minute|minuten|min|stunde|stunden)\b""").find(t)
            ?: return null
        val n = m.groupValues[1].toIntOrNull() ?: numbers[m.groupValues[1]] ?: return null
        val unit = m.groupValues[2]
        return when {
            unit.startsWith("sek") -> n
            unit.startsWith("stu") -> n * 3600
            else -> n * 60
        }.takeIf { it > 0 }
    }

    private fun setTimer(ctx: Context, secs: Int) {
        val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, secs)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Pixel Island")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { ctx.startActivity(i) } catch (_: Exception) { }
    }
}
