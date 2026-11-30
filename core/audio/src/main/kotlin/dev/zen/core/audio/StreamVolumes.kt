package dev.zen.core.audio

import android.content.Context
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.AudioOutput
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
}

@Singleton
class AndroidStreamVolumes
@Inject
constructor(
    @param:ApplicationContext context: Context,
) : StreamVolumes {
    private val audioManager: AudioManager = context.getSystemService(AudioManager::class.java)

    override fun step(output: AudioOutput): StreamStep = StreamStep(
        current = audioManager.getStreamVolume(output.streamType()),
        max = audioManager.getStreamMaxVolume(output.streamType()),
    )
}
