package dev.zen.feature.liminal.data

import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.util.Log
import javax.inject.Inject

/** Morning playback of voice memos; one memo at a time. Main-thread calls except [durationOf]. */
interface VoiceMemoPlayer {
    /** The memo's length in ms, or `null` when its file is unreadable. Blocking: call off the main thread. */
    fun durationOf(name: String): Long?

    /** Plays [name] from [fromMs], replacing anything playing; [onComplete] runs when it ends. `false` on failure. */
    fun play(name: String, fromMs: Long, onComplete: () -> Unit): Boolean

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
    private val store: VoiceMemoStore,
) : VoiceMemoPlayer {
    private var player: MediaPlayer? = null
    private var loaded: String? = null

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

    override fun play(name: String, fromMs: Long, onComplete: () -> Unit): Boolean {
        val current = player.takeIf { loaded == name } ?: load(name) ?: return false
        current.setOnCompletionListener { onComplete() }
        current.seekTo(fromMs.toInt())
        current.start()
        return true
    }

    override fun pause() {
        player?.takeIf { it.isPlaying }?.pause()
    }

    override fun seekTo(ms: Long) {
        player?.seekTo(ms.toInt())
    }

    override fun positionMs(): Long = player?.currentPosition?.toLong() ?: 0L

    override fun release() {
        player?.release()
        player = null
        loaded = null
    }

    private fun load(name: String): MediaPlayer? {
        release()
        val file = store.fileFor(name)?.takeIf { it.isFile } ?: return null
        val next = MediaPlayer()
        return try {
            next.setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            next.setDataSource(file.absolutePath)
            next.prepare()
            player = next
            loaded = name
            next
        } catch (e: Exception) {
            Log.w(TAG, "Voice memo $name could not play", e)
            next.release()
            null
        }
    }

    private companion object {
        const val TAG = "ZenVoiceMemo"
    }
}
