package dev.zen.core.testing

import dev.zen.core.audio.StreamStep
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.common.AudioOutput

/** Settable system stream steps (default: step 1 of 7 on every output). */
class FakeStreamVolumes(
    var steps: MutableMap<AudioOutput, StreamStep> = AudioOutput.entries.associateWith { StreamStep(1, 7) }.toMutableMap(),
) : StreamVolumes {
    override fun step(output: AudioOutput): StreamStep = steps.getValue(output)
}
