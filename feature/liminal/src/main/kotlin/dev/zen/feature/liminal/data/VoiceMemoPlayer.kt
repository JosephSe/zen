package dev.zen.feature.liminal.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Morning playback of voice memos; one memo at a time. Called on the main thread, except [durationOf]. */
interface VoiceMemoPlayer {
    /** The memo's length in ms, or `null` when its file is unreadable. Blocking: call off the main thread. */
    fun durationOf(name: String): Long?

    /**
     * Plays [name] from [fromMs], replacing anything playing; the file is prepared off the main
     * thread. [onComplete] runs when it ends, [onInterrupted] if playback had to pause by itself
     * (a call or another app took audio focus, or the file failed). `false` when it cannot play now.
     */
    suspend fun play(name: String, fromMs: Long, onComplete: () -> Unit, onInterrupted: () -> Unit): Boolean

    fun pause()

    fun seekTo(ms: Long)

    /** Position of the loaded memo, `0` when none. */
    fun positionMs(): Long

    fun release()
}

/** Unscoped: each summary screen owns its own player and releases it when it closes. */
class MediaVoiceMemoPlayer
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val store: VoiceMemoStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : VoiceMemoPlayer {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var loaded: String? = null
    private var focus: AudioFocusRequest? = null

    /** Bumped by [release], so a preparation that finishes afterwards is thrown away. */
    private var generation = 0

    override fun durationOf(name: String): Long? {
        val file = store.fileFor(name)?.takeIf { it.isFile } ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unreadable voice memo $name", e)
            null
        } finally {
            retriever.release()
        }
    }

    override suspend fun play(name: String, fromMs: Long, onComplete: () -> Unit, onInterrupted: () -> Unit): Boolean {
        val current = player.takeIf { loaded == name } ?: load(name) ?: return false
        val interrupted = {
            pause()
            onInterrupted()
        }
        // Refused during a call, among other times: the memo then stays silent.
        if (!requestFocus(interrupted)) return false
        current.setOnCompletionListener {
            abandonFocus()
            onComplete()
        }
        current.setOnErrorListener { _, what, extra ->
            Log.w(TAG, "Voice memo $name failed ($what, $extra)")
            discard()
            onInterrupted()
            true
        }
        return guarded {
            current.seekTo(fromMs.toInt())
            current.start()
        }
    }

    override fun pause() {
        guarded { player?.takeIf { it.isPlaying }?.pause() }
        abandonFocus()
    }

    override fun seekTo(ms: Long) {
        guarded { player?.seekTo(ms.toInt()) }
    }

    override fun positionMs(): Long {
        var position = 0L
        guarded { position = player?.currentPosition?.toLong() ?: 0L }
        return position
    }

    override fun release() {
        generation++
        discard()
    }

    private fun discard() {
        abandonFocus()
        player?.release()
        player = null
        loaded = null
    }

    /** A player that throws is in no usable state: it is dropped, and the next play loads a new one. */
    private fun guarded(action: () -> Unit): Boolean = try {
        action()
        true
    } catch (e: IllegalStateException) {
        Log.w(TAG, "Voice memo player was in the wrong state", e)
        discard()
        false
    }

    private fun requestFocus(onLoss: () -> Unit): Boolean {
        abandonFocus()
        val request =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(SPEECH)
                // Speech talked over is lost: pause rather than duck.
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener { change -> if (change in FOCUS_LOSSES) onLoss() }
                .build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focus = request
        return true
    }

    private fun abandonFocus() {
        focus?.let(audio::abandonAudioFocusRequest)
        focus = null
    }

    private suspend fun load(name: String): MediaPlayer? {
        release()
        val mine = generation
        val file = store.fileFor(name)?.takeIf { it.isFile } ?: return null
        // Made here, so its callbacks arrive on this thread; only the blocking work moves off it.
        val next = MediaPlayer()
        var kept = false
        try {
            withContext(io) {
                next.setAudioAttributes(SPEECH)
                next.setDataSource(file.absolutePath)
                next.prepare()
            }
            if (mine != generation) return null
            player = next
            loaded = name
            kept = true
            return next
        } catch (e: IOException) {
            Log.w(TAG, "Voice memo $name could not play", e)
            return null
        } catch (e: IllegalStateException) {
            // A cancellation is an IllegalStateException too, and must reach the caller.
            if (e is CancellationException) throw e
            Log.w(TAG, "Voice memo $name could not play", e)
            return null
        } finally {
            if (!kept) next.release()
        }
    }

    private companion object {
        const val TAG = "ZenVoiceMemo"
        val SPEECH: AudioAttributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        val FOCUS_LOSSES =
            setOf(
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            )
    }
}
