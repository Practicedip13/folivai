package eu.kanade.tachiyomi.ui.textreader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.getSystemService

/**
 * Speaks passages with the voice of the system. Every callback is on the main thread.
 *
 * @param onPassage a passage started, by its place in what was given to [speak].
 * @param onEnd all of it was spoken.
 * @param onStopped it can't go on, since there is no voice or something else started to play.
 */
class ReadAloud(
    private val context: Context,
    private val onPassage: (Int) -> Unit,
    private val onEnd: () -> Unit,
    private val onStopped: (hasVoice: Boolean) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService<AudioManager>()!!

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(audioAttributes)
        .setOnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                stop()
                onStopped(true)
            }
        }
        .build()

    private var speech: TextToSpeech? = null
    private var isReady = false
    private var waiting: (() -> Unit)? = null

    /** Tells the passages of one call of [speak] from those of the one before, which can still report. */
    private var round = 0

    /** @param rate in percent of the normal speed. */
    fun speak(passages: List<String>, rate: Int) {
        val start = { startSpeaking(passages, rate) }
        when {
            isReady -> start()
            speech == null -> {
                waiting = start
                speech = TextToSpeech(context) { status -> main.post { onInitialized(status) } }
            }
            else -> waiting = start
        }
    }

    private fun onInitialized(status: Int) {
        val engine = speech ?: return
        if (status != TextToSpeech.SUCCESS) {
            release()
            onStopped(false)
            return
        }
        isReady = true
        val _ = engine.setAudioAttributes(audioAttributes)
        val _ = engine.setOnUtteranceProgressListener(Listener())
        waiting?.invoke()
        waiting = null
    }

    private fun startSpeaking(passages: List<String>, rate: Int) {
        val engine = speech ?: return
        round++
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            onStopped(true)
            return
        }
        val _ = engine.setSpeechRate(rate / 100f)
        val _ = engine.stop()
        val isQueued = passages.withIndex().all { (index, passage) ->
            val id = "$round/$index/${passages.size}"
            val text = passage.take(TextToSpeech.getMaxSpeechInputLength())
            engine.speak(text, TextToSpeech.QUEUE_ADD, null, id) == TextToSpeech.SUCCESS
        }
        // The connection to a voice that was updated or removed is of no more use
        if (!isQueued) {
            release()
            onStopped(false)
        }
    }

    fun stop() {
        round++
        waiting = null
        if (isReady) {
            val _ = speech?.stop()
        }
        val _ = audioManager.abandonAudioFocusRequest(focusRequest)
    }

    fun release() {
        stop()
        speech?.shutdown()
        speech = null
        isReady = false
    }

    private inner class Listener : UtteranceProgressListener() {

        override fun onStart(utteranceId: String) = report(utteranceId) { index, _ -> onPassage(index) }

        override fun onDone(utteranceId: String) = report(utteranceId) { index, count ->
            if (index == count - 1) onEnd()
        }

        @Deprecated("Replaced by the one with a code", ReplaceWith("onError(utteranceId, 0)"))
        override fun onError(utteranceId: String) = onError(utteranceId, TextToSpeech.ERROR)

        override fun onError(utteranceId: String, errorCode: Int) = report(utteranceId) { _, _ ->
            stop()
            onStopped(false)
        }

        private fun report(utteranceId: String, block: (index: Int, count: Int) -> Unit) {
            val (ofRound, index, count) = utteranceId.split('/').map(String::toInt)
            main.post { if (ofRound == round) block(index, count) }
        }
    }
}
