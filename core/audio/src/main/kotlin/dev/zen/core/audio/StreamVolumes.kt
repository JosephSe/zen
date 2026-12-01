package dev.zen.core.audio

import android.content.Context
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.IoDispatcher
import dev.zen.core.common.streamType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

/** The hardware volume step of a system stream, e.g. alarm step `2` of `7`. */
data class StreamStep(
    val current: Int,
    val max: Int,
)

/**
 * Reads system stream steps. Liminal calibration (plan 0002 §3.2) stores the step it was
 * calibrated at, because every dB it measures is relative to that hardware step.
 */
interface StreamVolumes {
    fun step(output: AudioOutput): StreamStep

    /** The step of [output] now and after every change (volume keys, the system panel). */
    fun observe(output: AudioOutput): Flow<StreamStep>
}

@Singleton
class AndroidStreamVolumes
@Inject
constructor(
    @param:ApplicationContext context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : StreamVolumes {
    private val audioManager: AudioManager = context.getSystemService(AudioManager::class.java)

    override fun step(output: AudioOutput): StreamStep = StreamStep(
        current = audioManager.getStreamVolume(output.streamType()),
        max = audioManager.getStreamMaxVolume(output.streamType()),
    )

    /** Polled, like the muted-stream warning: Android has no public broadcast for a stream's volume changing. */
    override fun observe(output: AudioOutput): Flow<StreamStep> = flow {
        while (true) {
            emit(step(output))
            delay(POLL_MS)
        }
    }.distinctUntilChanged().flowOn(ioDispatcher)

    private companion object {
        const val POLL_MS = 1_000L
    }
}
