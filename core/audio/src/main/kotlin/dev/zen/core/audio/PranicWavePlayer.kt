package dev.zen.core.audio

import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.core.common.PranicWaveMath
import dev.zen.core.common.PranicWaveTiming
import dev.zen.core.common.WavePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** What to pace: the wave [timing], played as a harmonic [tone], as [haptics], or both. */
data class PranicWaveCue(
    val timing: PranicWaveTiming,
    val tone: Boolean = true,
    val haptics: Boolean = false,
)

/**
 * Organic Pranic Wave pacer (plan 0003 §1.2). Every call returns at once and is safe from any
 * thread, including inside a controller mutex; audio is produced on a dedicated thread and is
 * never awaited. [pause] and [stop] silence the wave immediately.
 */
interface PranicWavePlayer {
    val isPlaying: StateFlow<Boolean>

    /** Plays [cue] from [offsetMs] into its wave timeline, replacing any running or paused wave. */
    fun start(cue: PranicWaveCue, settings: BellPlaybackSettings, offsetMs: Long = 0L)

    /** Halts now and remembers the position for [resume]. */
    fun pause()

    /** Continues a paused wave from where it stopped; no-op otherwise. */
    fun resume()

    /** Halts now and forgets the wave. Idempotent. */
    fun stop()
}

@Singleton
class PranicWavePlayerImpl
@Inject
constructor(
    private val sinkFactory: WaveSinkFactory,
    private val backend: AudioBackend,
    private val haptics: HapticCuePlayer,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) : PranicWavePlayer {
    private val lock = Any()
    private var current: Playback? = null
    private var paused: Playback? = null

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    override fun start(cue: PranicWaveCue, settings: BellPlaybackSettings, offsetMs: Long) {
        synchronized(lock) {
            current?.halt()
            paused = null
            begin(Playback(cue, settings, offsetMs.coerceAtLeast(0L)))
        }
    }

    override fun pause() {
        synchronized(lock) {
            val playing = current ?: return
            playing.halt()
            paused = Playback(playing.cue, playing.settings, playing.positionMs())
            current = null
            _isPlaying.value = false
        }
    }

    override fun resume() {
        synchronized(lock) {
            if (current != null) return
            val resumable = paused ?: return
            paused = null
            begin(resumable)
        }
    }

    override fun stop() {
        synchronized(lock) {
            current?.halt()
            current = null
            paused = null
            _isPlaying.value = false
        }
    }

    private fun begin(playback: Playback) {
        current = playback
        playback.begin()
        _isPlaying.value = true
    }

    /** One uninterrupted stretch of playback; never restarted once halted. */
    private inner class Playback(
        val cue: PranicWaveCue,
        val settings: BellPlaybackSettings,
        private val offsetMs: Long,
    ) {
        private var anchorElapsed = 0L

        @Volatile private var halted = false
        private var sink: WaveSink? = null
        private var hapticJob: Job? = null
        private var focus: Releasable? = null
        private var wakeLock: Releasable? = null

        fun positionMs(): Long = offsetMs + (clock.elapsedRealtime() - anchorElapsed).coerceAtLeast(0L)

        fun begin() {
            anchorElapsed = clock.elapsedRealtime()
            // Keeps the haptic schedule and the writer thread running with the screen off.
            wakeLock = backend.acquireWakeLock(WAKE_LOCK_TIMEOUT_MS)
            // Like bells, the tone never plays over a call; haptics still pace the breath.
            if (cue.tone && !backend.isInCall()) {
                focus = backend.requestTransientFocus(settings.output)
                Thread(::stream, THREAD_NAME).apply { isDaemon = true }.start()
            }
            if (cue.haptics) hapticJob = scope.launch { pulseHaptics() }
        }

        fun halt() {
            synchronized(this) {
                halted = true
                sink?.halt()
            }
            hapticJob?.cancel()
            if (cue.haptics) haptics.cancel()
            focus?.release()
            wakeLock?.release()
        }

        /** Runs on the dedicated playback thread. */
        private fun stream() {
            val opened = sinkFactory.open(PcmWaveSynth.SAMPLE_RATE_HZ, settings.output) ?: return
            synchronized(this) {
                if (halted) {
                    opened.release()
                    return
                }
                sink = opened
            }
            try {
                val synth = PcmWaveSynth(cue.timing, startAtMs = offsetMs, peak = PcmWaveSynth.DEFAULT_PEAK * BellGain.of(settings))
                val buffer = ShortArray(CHUNK_SAMPLES)
                opened.play()
                while (!halted) {
                    synth.render(buffer)
                    var written = 0
                    while (written < buffer.size && !halted) {
                        val n = opened.write(buffer, written, buffer.size - written)
                        if (n <= 0) return
                        written += n
                    }
                }
            } finally {
                synchronized(this) {
                    sink = null
                    opened.release()
                }
            }
        }

        /** One swell per glide, timed by the same math as the tone; silence on the holds. */
        private suspend fun pulseHaptics() {
            var waveMs = offsetMs
            while (true) {
                val position = PranicWaveMath.positionAt(cue.timing, waveMs)
                val left = position.phaseDurationMs - position.phaseElapsedMs
                when (position.phase) {
                    WavePhase.INHALE -> haptics.breathWave(left, rising = true)
                    WavePhase.EXHALE -> haptics.breathWave(left, rising = false)
                    WavePhase.CROWN_HOLD, WavePhase.ROOT_HOLD -> Unit
                }
                delay(left)
                waveMs += left
            }
        }
    }

    companion object {
        /** 20 ms per write. */
        const val CHUNK_SAMPLES = 480
        const val THREAD_NAME = "zen-pranic-wave"

        /** Longest stage (4 h) plus margin; released as soon as the wave halts. */
        const val WAKE_LOCK_TIMEOUT_MS = 5 * 60 * 60 * 1_000L
    }
}
