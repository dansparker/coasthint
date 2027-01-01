package io.github.dansparker.coasthint.output

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import io.github.dansparker.coasthint.R
import io.github.dansparker.coasthint.core.Assessment
import io.github.dansparker.coasthint.core.UpcomingEvent
import io.github.dansparker.coasthint.settings.CueSound
import io.github.dansparker.coasthint.settings.OutputSettings

/** Two short pulses. */
class VibrationCueOutput(context: Context) : CueOutput {
    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    override suspend fun announce(cue: Assessment) = vibrate()

    fun vibrate() {
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 100, 120), -1))
        }
    }
}

/**
 * Gives a cue as configured in [OutputSettings]: tone or speech, optionally with vibration, and
 * a small sign on the screen for speed limits and cameras.
 * If speech is chosen but no German voice is available, the tone is played instead.
 */
class CueOutputs(private val context: Context) : CueOutput {
    private val tone = ToneCueOutput(context)
    private val vibration = VibrationCueOutput(context)
    private val popup = LimitPopup(context)

    // Only bound once speech is chosen; created right then so the first cue need not wait for it.
    private var speech: SpeechCueOutput? = null

    var settings = OutputSettings()
        set(value) {
            field = value
            if (value.sound == CueSound.SPEECH && speech == null) speech = SpeechCueOutput(context)
        }

    override suspend fun announce(cue: Assessment) {
        val s = settings
        val event = cue.event
        if (s.limitPopup && event is UpcomingEvent.SpeedLimit) {
            val distance = CueSpeech.roundedDistanceM(event.distanceM)
            popup.showLimit(event.limitKmh, context.getString(R.string.popup_distance, distance))
        }
        if (s.vibration) vibration.announce(cue)
        when (s.sound) {
            CueSound.TONE -> tone.announce(cue)
            CueSound.SPEECH -> {
                val spoken = speech?.let { it.speak(it.text(cue)) } ?: false
                if (!spoken) tone.announce(cue)
            }
        }
    }

    /** Too fast: spoken "Zu schnell – erlaubt sind 50", or the warning beeps. */
    suspend fun warnSpeeding(limitKmh: Int) {
        val s = settings
        if (s.limitPopup) popup.showLimit(limitKmh, context.getString(R.string.popup_speeding))
        if (s.vibration) vibration.vibrate()
        val spoken = s.sound == CueSound.SPEECH && speech?.let { it.speak(it.warningText(limitKmh)) } == true
        if (!spoken) tone.playWarning()
    }

    /** Fixed speed camera ahead: spoken "Achtung, Blitzer in 300 Metern", or its own siren tone. */
    suspend fun warnCamera(distanceM: Double) {
        val s = settings
        if (s.limitPopup) {
            popup.showCamera(context.getString(R.string.popup_distance, CueSpeech.roundedDistanceM(distanceM)))
        }
        if (s.vibration) vibration.vibrate()
        val spoken = s.sound == CueSound.SPEECH && speech?.let { it.speak(it.cameraText(distanceM)) } == true
        if (!spoken) tone.playCamera()
    }

    fun shutdown() {
        popup.hide()
        speech?.shutdown()
        speech = null
    }
}
