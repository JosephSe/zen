package dev.zen.core.testing

import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.BellPlayer
import dev.zen.core.common.AudioOutput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/** Records bell requests; each event "rings" until [finishAll] or [stop]. */
class FakeBellPlayer : BellPlayer {
    val played = mutableListOf<Pair<BellCue, BellPlaybackSettings>>()
    var stopCount = 0
        private set

    /** Output → muted. */
    val mutedOutputs = MutableStateFlow<Set<AudioOutput>>(emptySet())

    private val jobs = mutableListOf<CompletableDeferred<Unit>>()
    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    override suspend fun play(cue: BellCue, settings: BellPlaybackSettings) {
        launch(cue, settings).join()
    }

    override fun launch(cue: BellCue, settings: BellPlaybackSettings): Job {
        jobs.forEach { it.cancel() }
        played += cue to settings
        settings.onNightEmission?.invoke()
        val job = CompletableDeferred<Unit>()
        jobs += job
        _isPlaying.value = true
        job.invokeOnCompletion { _isPlaying.value = jobs.any { it.isActive } }
        return job
    }

    override fun stop() {
        stopCount++
        jobs.forEach { it.cancel() }
    }

    fun finishAll() {
        jobs.forEach { it.complete(Unit) }
    }

    override fun isOutputStreamMuted(output: AudioOutput): Boolean = output in mutedOutputs.value

    override fun outputMuted(output: AudioOutput): Flow<Boolean> = mutedOutputs.map { output in it }
}
