package dev.zen.core.testing

import dev.zen.core.audio.StreamStep
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.common.AudioOutput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Settable system stream steps (default: step 1 of 7 on every output); setting one is a volume key press. */
class FakeStreamVolumes(
    initial: Map<AudioOutput, StreamStep> = AudioOutput.entries.associateWith { StreamStep(1, 7) },
) : StreamVolumes {
    private val steps = MutableStateFlow(initial)

    operator fun set(output: AudioOutput, step: StreamStep) {
        steps.update { it + (output to step) }
    }

    override fun step(output: AudioOutput): StreamStep = steps.value.getValue(output)

    override fun observe(output: AudioOutput): Flow<StreamStep> = steps.map { it.getValue(output) }.distinctUntilChanged()
}
