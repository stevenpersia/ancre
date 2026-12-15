package app.bonport

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Fait sonner le téléphone sur le canal « alarme » (audible même en mode silencieux). */
object SosAlarm {
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var audio: AudioManager? = null
    private var previousVolume: Int? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { stop() }

    @Synchronized
    fun start(ctx: Context) {
        stop()
        // Volume « alarme » au maximum le temps du SOS (le mode silencieux ne coupe pas ce canal).
        audio = (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).also { am ->
            runCatching {
                previousVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            }
        }
        val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ringtone = RingtoneManager.getRingtone(ctx, uri)?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= 28) isLooping = true
            play()
        }
        vibrator = (if (Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }).also {
            it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400, 800, 400), 0))
        }
        handler.postDelayed(autoStop, 3 * 60_000L)
    }

    @Synchronized
    fun stop() {
        handler.removeCallbacks(autoStop)
        ringtone?.stop()
        ringtone = null
        vibrator?.cancel()
        vibrator = null
        previousVolume?.let { v -> runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, v, 0) } }
        previousVolume = null
    }
}
