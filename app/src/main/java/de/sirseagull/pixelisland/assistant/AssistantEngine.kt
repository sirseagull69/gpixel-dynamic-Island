package de.sirseagull.pixelisland.assistant

import android.Manifest
import android.app.Activity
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

/**
 * Zuhören -> verstehen -> antworten.
 *
 * Android gibt das Mikrofon nur Apps im Vordergrund. Deshalb startet der
 * Assistent eine unsichtbare Activity (AssistantActivity) und hört in deren
 * Namen zu. Die Pille zeigt derweil alles an.
 */
object Assistant {

    private val main = Handler(Looper.getMainLooper())
    private val closer = Runnable { dismiss() }

    private var host: Activity? = null
    private var recognizer: SpeechRecognizer? = null

    /** Jeder Erkennungsversuch bekommt eine Nummer – Rückmeldungen alter Versuche werden ignoriert. */
    private var generation = 0

    private sealed class Rec(val name: String) {
        object OnDevice : Rec("Gerät")
        class Service(val comp: ComponentName) : Rec(comp.packageName.substringAfterLast('.')) {
            override fun equals(other: Any?) = other is Service && other.comp == comp
            override fun hashCode() = comp.hashCode()
        }
    }

    private var candidates: List<Rec> = emptyList()
    private var index = 0
    private var gotSpeech = false
    private var preferred: Rec? = null

    /** Von der Pille, dem Power-Knopf oder dem Test-Knopf. */
    fun request(ctx: Context) {
        main.removeCallbacks(closer)
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            IslandBus.assistant.value = AssistantInfo(Phase.ERROR, answer = "Mikrofon-Erlaubnis fehlt – öffne die App Pixel Island.")
            closeLater(5000)
            return
        }
        IslandBus.assistant.value = AssistantInfo(Phase.LISTENING)
        val h = host
        if (h != null && !h.isFinishing) {
            begin(h)
        } else {
            ctx.startActivity(
                Intent(ctx, AssistantActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            )
        }
    }

    /** Die unsichtbare Activity ist da -> jetzt darf zugehört werden. */
    internal fun attach(activity: Activity) {
        val fresh = host !== activity
        host = activity
        if (fresh && IslandBus.assistant.value?.phase == Phase.LISTENING) begin(activity)
    }

    internal fun detach(activity: Activity) {
        if (host === activity) {
            host = null
            stopRecognizer()
        }
    }

    fun micTapped(ctx: Context) {
        when (IslandBus.assistant.value?.phase) {
            Phase.LISTENING -> recognizer?.stopListening()
            Phase.THINKING -> {}
            else -> request(ctx)
        }
    }

    fun dismiss() {
        main.removeCallbacksAndMessages(null)
        stopRecognizer()
        IslandBus.micLevel.value = 0f
        IslandBus.assistant.value = null
        host?.finish()
    }

    private fun stopRecognizer() {
        generation++
        recognizer?.let {
            try { it.cancel() } catch (_: Exception) { }
            try { it.destroy() } catch (_: Exception) { }
        }
        recognizer = null
    }

    private fun begin(activity: Activity) {
        val list = mutableListOf<Rec>()
        preferred?.let { list += it }
        if (SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)) list += Rec.OnDevice
        findRecognizers(activity).forEach { list += Rec.Service(it) }
        candidates = list.distinct()
        index = 0
        listenWith(activity, 0)
    }

    private fun listenWith(activity: Activity, i: Int) {
        stopRecognizer()
        val gen = generation
        gotSpeech = false
        val rec = candidates.getOrNull(i)
        val sr = try {
            when (rec) {
                Rec.OnDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
                is Rec.Service -> SpeechRecognizer.createSpeechRecognizer(activity, rec.comp)
                null -> SpeechRecognizer.createSpeechRecognizer(activity)
            }
        } catch (e: Exception) {
            next(activity, gen, "Erkennung nicht verfügbar")
            return
        }
        recognizer = sr
        sr.setRecognitionListener(Listener(activity, gen))
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, activity.packageName)
        }
        show(Phase.LISTENING)
        sr.startListening(intent)
    }

    /** Nächsten Dienst probieren, sonst Fehler zeigen. */
    private fun next(activity: Activity, gen: Int, reason: String) {
        if (gen != generation) return
        if (index + 1 < candidates.size) {
            index++
            main.post { if (gen == generation) listenWith(activity, index) }
        } else {
            fail(reason)
        }
    }

    private fun fail(text: String) {
        stopRecognizer()
        IslandBus.micLevel.value = 0f
        show(Phase.ERROR, answer = text)
        closeLater(5000)
    }

    private fun findRecognizers(ctx: Context): List<ComponentName> {
        val order = listOf("com.google.android.tts", "com.google.android.as", "com.google.android.googlequicksearchbox")
        return ctx.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .filter { it.packageName != ctx.packageName }
            .sortedBy { order.indexOf(it.packageName).let { i -> if (i < 0) 99 else i } }
    }

    private fun show(phase: Phase, transcript: String? = null, answer: String = "") {
        val old = IslandBus.assistant.value ?: return
        IslandBus.assistant.value = AssistantInfo(phase, transcript ?: old.transcript, answer)
    }

    private fun closeLater(ms: Long) {
        main.removeCallbacks(closer)
        main.postDelayed(closer, ms)
    }

    private class Listener(private val activity: Activity, private val gen: Int) : RecognitionListener {
        private fun live() = gen == generation && IslandBus.assistant.value != null

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {
            if (!live()) return
            gotSpeech = true
            preferred = candidates.getOrNull(index)
        }
        override fun onRmsChanged(rmsdB: Float) {
            if (live()) IslandBus.micLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            if (!live()) return
            IslandBus.micLevel.value = 0f
            show(Phase.THINKING)
        }
        override fun onError(error: Int) {
            if (!live()) return
            IslandBus.micLevel.value = 0f
            val name = candidates.getOrNull(index)?.name ?: "?"
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    fail(if (gotSpeech) "Ich hab dich nicht verstanden." else "Ich hab nichts gehört.")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Mikrofon-Erlaubnis fehlt.")
                else -> if (gotSpeech) fail("Spracherkennung abgebrochen (Fehler $error, $name).")
                else next(activity, gen, "Spracherkennung geht nicht (Fehler $error, $name).")
            }
        }
        override fun onResults(results: Bundle?) {
            if (!live()) return
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isBlank()) return fail("Ich hab dich nicht verstanden.")
            preferred = candidates.getOrNull(index)
            show(Phase.THINKING, transcript = text)
            main.postDelayed({
                if (IslandBus.assistant.value == null) return@postDelayed
                show(Phase.ANSWER, transcript = text, answer = Commands.run(activity.applicationContext, text))
                closeLater(9000)
            }, 400)
        }
        override fun onPartialResults(partialResults: Bundle?) {
            if (!live()) return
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
        if (("stopp" in t || "abbrechen" in t || "lösch" in t) && "timer" in t) {
            IslandBus.timer.value = null
            return "Timer in der Pille ausgeblendet. Den Wecker-Timer stoppst du in der Uhr-App."
        }
        parseTimerSeconds(t)?.let { secs ->
            setTimer(ctx, secs)
            IslandBus.timer.value = TimerInfo(System.currentTimeMillis() + secs * 1000L, secs * 1000L)
            return "Läuft! Ich sag Bescheid – bis dahin siehst du die Restzeit oben in der Pille."
        }
        if ("wie spät" in t || "uhrzeit" in t) {
            return "Es ist " + SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date()) + " Uhr."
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
