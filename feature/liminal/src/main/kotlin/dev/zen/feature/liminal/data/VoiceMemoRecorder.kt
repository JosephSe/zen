package dev.zen.feature.liminal.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Whether Zen may use the microphone (asked only when voice recall is switched on). */
fun interface MicPermission {
    fun granted(): Boolean
}

class AndroidMicPermission
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : MicPermission {
    override fun granted(): Boolean = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
}

/** Records one voice memo at a time. Calls block briefly, so they run off the main thread. */
interface VoiceMemoRecorder {
    /** Starts recording into [file]; `false` when the microphone is unavailable or not allowed. */
    suspend fun start(file: File): Boolean

    /** Stops and finalizes the file; returns its length in ms, or `null` when nothing usable was written. */
    suspend fun stop(): Long?
}

/**
 * `MediaRecorder` per plan 0003 §3: MPEG-4 / AAC, 64 kbps, 24 kHz mono. The recorder also stops
 * itself just after [MAX_MS] as a backstop for the 3-minute ceiling the screen enforces.
 */
@Singleton
class MediaVoiceMemoRecorder
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val mic: MicPermission,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : VoiceMemoRecorder {
    private var recorder: MediaRecorder? = null
    private var startedAt = 0L

    @Volatile private var stoppedByCeilingAt: Long? = null

    private var holding = false

    override suspend fun start(file: File): Boolean = withContext(io) {
        if (recorder != null || !mic.granted() || !MicrophoneLease.tryAcquire()) return@withContext false
        holding = true
        val next = MediaRecorder(context)
        try {
            next.setAudioSource(MediaRecorder.AudioSource.MIC)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioEncodingBitRate(BIT_RATE)
            next.setAudioSamplingRate(SAMPLE_RATE)
            next.setAudioChannels(1)
            next.setMaxDuration((MAX_MS + BACKSTOP_MS).toInt())
            next.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stoppedByCeilingAt = SystemClock.elapsedRealtime()
            }
            next.setOutputFile(file)
            next.prepare()
            next.start()
        } catch (e: Exception) {
            Log.w(TAG, "Voice memo could not start", e)
            next.release()
            file.delete()
            holding = false
            MicrophoneLease.release()
            return@withContext false
        }
        recorder = next
        startedAt = SystemClock.elapsedRealtime()
        stoppedByCeilingAt = null
        true
    }

    override suspend fun stop(): Long? = withContext(io) {
        val current = recorder ?: return@withContext null
        recorder = null
        val ceiling = stoppedByCeilingAt
        val endedAt = ceiling ?: SystemClock.elapsedRealtime()
        // stop() throws when no audio frame was written yet (a very short hold).
        val finalized = runCatching { current.stop() }.isSuccess || ceiling != null
        current.release()
        if (holding) {
            holding = false
            MicrophoneLease.release()
        }
        (endedAt - startedAt).takeIf { finalized && it >= MIN_MS }
    }

    companion object {
        const val MAX_MS = 3 * 60 * 1_000L
        const val MIN_MS = 500L
        private const val BACKSTOP_MS = 5_000L
        private const val BIT_RATE = 64_000
        private const val SAMPLE_RATE = 24_000
        private const val TAG = "ZenVoiceMemo"
    }
}
