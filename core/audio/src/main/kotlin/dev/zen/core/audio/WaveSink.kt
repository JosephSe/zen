package dev.zen.core.audio

import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import dev.zen.core.common.AudioOutput
import javax.inject.Inject
import kotlin.math.max

/** A streaming 16-bit mono PCM output. [halt] may be called from any thread and unblocks [write]. */
interface WaveSink {
    fun play()

    /** Blocking write; returns samples written, `< count` when halted, negative on error. */
    fun write(buffer: ShortArray, offset: Int, count: Int): Int

    /** Stops output at once and discards queued audio. Idempotent. */
    fun halt()

    /** Called once, from the writer thread, after the last [write]. */
    fun release()
}

/** Opens a [WaveSink]; called on the dedicated playback thread. `null` if the device refuses. */
fun interface WaveSinkFactory {
    fun open(sampleRate: Int, output: AudioOutput): WaveSink?
}

/**
 * `AudioTrack` in `MODE_STREAM` with `PERFORMANCE_MODE_POWER_SAVING` and a deep (~[BUFFER_MS])
 * buffer: the wave changes slowly, so latency matters far less than battery.
 */
class AudioTrackWaveSinkFactory
@Inject
constructor() : WaveSinkFactory {
    override fun open(sampleRate: Int, output: AudioOutput): WaveSink? {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        return try {
            val minBytes = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val track =
                AudioTrack
                    .Builder()
                    .setAudioAttributes(output.audioAttributes())
                    .setAudioFormat(
                        AudioFormat
                            .Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    ).setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
                    .setBufferSizeInBytes(max(minBytes, (sampleRate * BYTES_PER_SAMPLE * BUFFER_MS / 1_000L).toInt()))
                    .build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                null
            } else {
                AudioTrackWaveSink(track)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot open wave AudioTrack", e)
            null
        }
    }

    private class AudioTrackWaveSink(
        private val track: AudioTrack,
    ) : WaveSink {
        override fun play() = track.play()

        override fun write(buffer: ShortArray, offset: Int, count: Int): Int {
            val written = track.write(buffer, offset, count, AudioTrack.WRITE_BLOCKING)
            if (written < 0) Log.w(TAG, "Wave AudioTrack write failed: $written")
            return written
        }

        override fun halt() {
            // pause() returns a blocked write at once; the mixer ramps the last buffer down, then flush() drops the queue.
            runCatching {
                track.pause()
                track.flush()
            }
        }

        override fun release() = track.release()
    }

    private companion object {
        const val TAG = "ZenWave"
        const val BYTES_PER_SAMPLE = 2
        const val BUFFER_MS = 250L
    }
}
