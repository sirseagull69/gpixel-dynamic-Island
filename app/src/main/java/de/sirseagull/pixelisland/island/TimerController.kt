package de.sirseagull.pixelisland.island

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager

/** Eigener Timer der Island – ohne Uhr-App, damit oben nichts doppelt erscheint. */
object TimerController {
    private var ringtone: Ringtone? = null
    private val main = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { stopRinging() }

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, TimerAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun start(ctx: Context, totalMs: Long) {
        val end = System.currentTimeMillis() + totalMs
        IslandBus.timer.value = TimerInfo(end, totalMs)
        schedule(ctx, end)
    }

    fun add(ctx: Context, ms: Long) {
        val t = IslandBus.timer.value ?: return
        val end = t.end + ms
        IslandBus.timer.value = TimerInfo(end, t.totalMs + ms)
        schedule(ctx, end)
    }

    fun cancel(ctx: Context) {
        IslandBus.timer.value = null
        ctx.getSystemService(AlarmManager::class.java)?.cancel(pending(ctx))
    }

    private fun schedule(ctx: Context, end: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        try {
            if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
        }
    }

    fun ring(ctx: Context) {
        IslandBus.timer.value = null
        IslandBus.timerRinging.value = true
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringtone?.stop()
            ringtone = RingtoneManager.getRingtone(ctx.applicationContext, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                isLooping = true
                play()
            }
        } catch (_: Exception) { }
        try {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 500, 400, 500, 400, 500), 0)
            )
        } catch (_: Exception) { }
        main.removeCallbacks(autoStop)
        main.postDelayed(autoStop, 60_000)
        appCtx = ctx.applicationContext
    }

    private var appCtx: Context? = null

    fun stopRinging() {
        main.removeCallbacks(autoStop)
        ringtone?.stop()
        ringtone = null
        try { appCtx?.getSystemService(VibratorManager::class.java)?.defaultVibrator?.cancel() } catch (_: Exception) { }
        IslandBus.timerRinging.value = false
    }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TimerController.ring(context)
    }
}
