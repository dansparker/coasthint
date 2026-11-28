package io.github.dansparker.coasthint.output

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.github.dansparker.coasthint.R
import io.github.dansparker.coasthint.core.Assessment
import io.github.dansparker.coasthint.core.TurnCategory
import io.github.dansparker.coasthint.core.TurnType
import io.github.dansparker.coasthint.core.UpcomingEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Speaks e.g. "Gas weg – Kurve in 400 Metern" with transient, duckable audio focus.
 * [speak] reports whether speech is possible at all, so the caller can fall back to the tone.
 */
class SpeechCueOutput(context: Context) : CueOutput {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val initialized = CompletableDeferred<Boolean>()
    @Volatile private var pending: CompletableDeferred<Unit>? = null
    private val tts = TextToSpeech(appContext) { status -> initialized.complete(status == TextToSpeech.SUCCESS) }

    init {
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    pending?.complete(Unit)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    pending?.complete(Unit)
                }
            },
        )
    }

    override suspend fun announce(cue: Assessment) {
        speak(text(cue))
    }

    fun warningText(limitKmh: Int): String = appContext.getString(R.string.speech_speeding, limitKmh)

    fun cameraText(distanceM: Double): String =
        appContext.getString(R.string.speech_camera, CueSpeech.roundedDistanceM(distanceM))

    fun text(cue: Assessment): String {
        val distance = CueSpeech.roundedDistanceM(cue.event.distanceM)
        return when (val event = cue.event) {
            is UpcomingEvent.SpeedLimit -> appContext.getString(R.string.speech_limit, event.limitKmh, distance)
            is UpcomingEvent.Maneuver ->
                if (TurnType.category(event.turnType) == TurnCategory.ROUNDABOUT) {
                    appContext.getString(R.string.speech_roundabout, distance)
                } else {
                    appContext.getString(R.string.speech_turn, distance)
                }
        }
    }

    /**
     * Speaks [text]. Returns false if there is no usable German voice (no TTS engine, missing
     * language data); true otherwise, also when audio focus was refused (e.g. during a call),
     * since staying silent is right then.
     */
    suspend fun speak(text: String): Boolean {
        val ready = withTimeoutOrNull(INIT_TIMEOUT_MILLIS) { initialized.await() } ?: false
        if (!ready) return false
        val language = tts.setLanguage(Locale.GERMAN)
        if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) return false
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .build()
        if (audioManager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return true
        try {
            val done = CompletableDeferred<Unit>().also { pending = it }
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID) != TextToSpeech.SUCCESS) return false
            withTimeoutOrNull(SPEAK_TIMEOUT_MILLIS) { done.await() }
            return true
        } finally {
            pending = null
            audioManager.abandonAudioFocusRequest(focus)
        }
    }

    fun shutdown() {
        tts.shutdown()
    }

    private companion object {
        const val UTTERANCE_ID = "coast-cue"
        const val INIT_TIMEOUT_MILLIS = 3_000L
        const val SPEAK_TIMEOUT_MILLIS = 10_000L
    }
}
