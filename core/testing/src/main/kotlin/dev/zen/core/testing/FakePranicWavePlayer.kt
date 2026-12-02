package dev.zen.core.testing

import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.PranicWaveCue
import dev.zen.core.audio.PranicWavePlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Records wave calls as `start@<offsetMs>`, `pause`, `resume`, `stop`; [lastCue] is the latest started cue. */
class FakePranicWavePlayer : PranicWavePlayer {
    val calls = mutableListOf<String>()

    /** Runs synchronously inside every call, e.g. to observe what the caller had committed at that moment. */
    var onCall: ((String) -> Unit)? = null
    var lastCue: PranicWaveCue? = null
        private set
    var lastSettings: BellPlaybackSettings? = null
        private set

    /** The haptic hold the latest [start] asked for. */
    var lastHapticsAfterMs: Long = 0L
        private set

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    override fun start(cue: PranicWaveCue, settings: BellPlaybackSettings, offsetMs: Long, hapticsAfterMs: Long) {
        calls += "start@$offsetMs"
        onCall?.invoke("start@$offsetMs")
        lastCue = cue
        lastSettings = settings
        lastHapticsAfterMs = hapticsAfterMs
        _isPlaying.value = true
    }

    override fun pause() {
        calls += "pause"
        onCall?.invoke("pause")
        _isPlaying.value = false
    }

    override fun resume() {
        calls += "resume"
        onCall?.invoke("resume")
        _isPlaying.value = true
    }

    override fun stop() {
        calls += "stop"
        onCall?.invoke("stop")
        _isPlaying.value = false
    }
}
