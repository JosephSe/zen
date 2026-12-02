package dev.zen.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.PowerManager
import android.util.Log
import androidx.annotation.RawRes
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.streamType
import javax.inject.Inject
import javax.inject.Singleton

/** A handle that must be released exactly once (wake lock, audio focus). */
fun interface Releasable {
    fun release()
}

/** A change to granted audio focus. Ducking for a short sound is left to the platform and not reported. */
enum class FocusChange {
    /** Taken for a while (a call, a voice assistant): go silent until [REGAINED]. */
    LOST_FOR_NOW,
    REGAINED,

    /** Taken for good (another app started playing): stop. */
    LOST,
}

/** One strike: a single prepared player that is never reused once its decay starts. */
interface BellVoice {
    /** Starts playback; [onDone] fires once on completion **or** error. */
    fun start(onDone: () -> Unit)

    fun setVolume(gain: Float)

    /** Idempotent. */
    fun release()
}

/** Thin platform seam over `AudioManager`, `PowerManager` and `MediaPlayer` so [BellPlayerImpl] is JVM-testable. */
interface AudioBackend {
    /** True while a phone/VoIP call owns audio (`mode` not `NORMAL`/`RINGTONE`). */
    fun isInCall(): Boolean

    fun streamVolume(output: AudioOutput): Int

    /** Requests `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`; the returned handle abandons it. [onChange] hears later losses and gains. */
    fun requestTransientFocus(output: AudioOutput, onChange: (FocusChange) -> Unit = {}): Releasable

    /** Requests `AUDIOFOCUS_GAIN` for long continuous playback; `null` if refused. */
    fun requestContinuousFocus(output: AudioOutput, onChange: (FocusChange) -> Unit = {}): Releasable?

    fun acquireWakeLock(timeoutMs: Long): Releasable

    /** Prepares a new player (blocking; call off the main thread). `null` if the resource cannot be played. */
    fun createVoice(@RawRes rawResId: Int, output: AudioOutput): BellVoice?
}

internal fun AudioOutput.audioAttributes(): AudioAttributes = AudioAttributes
    .Builder()
    .setUsage(
        when (this) {
            AudioOutput.ALARM -> AudioAttributes.USAGE_ALARM
            AudioOutput.MEDIA -> AudioAttributes.USAGE_MEDIA
        },
    ).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

/** `null` for changes that need no reaction: the platform ducks, and the app's own bells mix with the wave. */
internal fun focusChangeOf(change: Int): FocusChange? = when (change) {
    AudioManager.AUDIOFOCUS_GAIN -> FocusChange.REGAINED
    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> FocusChange.LOST_FOR_NOW
    AudioManager.AUDIOFOCUS_LOSS -> FocusChange.LOST
    else -> null
}

@Singleton
class AndroidAudioBackend
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : AudioBackend {
    private val audioManager: AudioManager = context.getSystemService(AudioManager::class.java)
    private val powerManager: PowerManager = context.getSystemService(PowerManager::class.java)

    override fun isInCall(): Boolean {
        val mode = audioManager.mode
        return mode != AudioManager.MODE_NORMAL && mode != AudioManager.MODE_RINGTONE
    }

    override fun streamVolume(output: AudioOutput): Int = audioManager.getStreamVolume(output.streamType())

    override fun requestTransientFocus(output: AudioOutput, onChange: (FocusChange) -> Unit): Releasable {
        val request = buildFocusRequest(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, output, onChange)
        audioManager.requestAudioFocus(request)
        return Releasable { audioManager.abandonAudioFocusRequest(request) }
    }

    override fun requestContinuousFocus(output: AudioOutput, onChange: (FocusChange) -> Unit): Releasable? {
        val request = buildFocusRequest(AudioManager.AUDIOFOCUS_GAIN, output, onChange)
        if (audioManager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return null
        return Releasable { audioManager.abandonAudioFocusRequest(request) }
    }

    private fun buildFocusRequest(focusGain: Int, output: AudioOutput, onChange: (FocusChange) -> Unit): AudioFocusRequest = AudioFocusRequest
        .Builder(focusGain)
        .setAudioAttributes(output.audioAttributes())
        .setOnAudioFocusChangeListener { change -> focusChangeOf(change)?.let(onChange) }
        .build()

    override fun acquireWakeLock(timeoutMs: Long): Releasable {
        val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
        wakeLock.setReferenceCounted(false)
        wakeLock.acquire(timeoutMs)
        return Releasable { if (wakeLock.isHeld) wakeLock.release() }
    }

    override fun createVoice(rawResId: Int, output: AudioOutput): BellVoice? {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(output.audioAttributes())
            val descriptor = context.resources.openRawResourceFd(rawResId) ?: error("Raw resource $rawResId is compressed")
            descriptor.use { player.setDataSource(it) }
            player.prepare()
            MediaPlayerVoice(player)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot prepare bell resource $rawResId", e)
            player.release()
            null
        }
    }

    private class MediaPlayerVoice(
        private val player: MediaPlayer,
    ) : BellVoice {
        private var released = false

        override fun start(onDone: () -> Unit) {
            player.setOnCompletionListener { onDone() }
            player.setOnErrorListener { _, _, _ ->
                onDone()
                true
            }
            player.start()
        }

        override fun setVolume(gain: Float) {
            synchronized(this) { if (!released) player.setVolume(gain, gain) }
        }

        override fun release() {
            synchronized(this) {
                if (released) return
                released = true
                player.release()
            }
        }
    }

    private companion object {
        const val TAG = "ZenBell"
        const val WAKE_LOCK_TAG = "zen:bell"
    }
}
