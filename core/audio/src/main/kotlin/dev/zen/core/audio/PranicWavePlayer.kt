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
    val limitMs: Long? = null,
    val lockedCarrierHz: Double? = null,
)

/**
 * Organic Pranic Wave pacer (plan 0003 §1.2). Every call returns at once and is safe from any
 * thread, including inside a controller mutex; audio is produced on a dedicated thread and is
 * never awaited. [pause] and [stop] silence the wave immediately.
 */
interface PranicWavePlayer {
    val isPlaying: StateFlow<Boolean>

    /**
     * Plays [cue] from [offsetMs] into its wave timeline, replacing any running or paused wave. Its
     * haptics keep off the vibrator for the first [hapticsAfterMs] of wave time (a bell's swell is
     * playing there), then join the glide already under way.
     */
    fun start(cue: PranicWaveCue, settings: BellPlaybackSettings, offsetMs: Long = 0L, hapticsAfterMs: Long = 0L)

    /** Halts now and remembers the position for [resume]. */
    fun pause()

    /** Continues a paused wave from where it stopped; no-op otherwise. */
    fun resume()

    /** Halts now and forgets the wave. Idempotent. */
    fun stop()

    /**
     * Fades the running wave out smoothly over [fadeMs] before stopping (plan 0004 §3.5: 120 ms
     * release fade on Wave Sculptor preview). Defaults to immediate [stop] for fakes.
     */
    fun stopWithFade(fadeMs: Long = 120L) = stop()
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
    private val sensoryArbiter: SensoryArbiter,
) : PranicWavePlayer {
    constructor(
        sinkFactory: WaveSinkFactory,
        backend: AudioBackend,
        haptics: HapticCuePlayer,
        clock: Clock,
        scope: CoroutineScope,
    ) : this(sinkFactory, backend, haptics, clock, scope, SensoryArbiterImpl(haptics, clock))
    private val lock = Any()
    private var current: Playback? = null
    private var paused: Playback? = null

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    override fun start(cue: PranicWaveCue, settings: BellPlaybackSettings, offsetMs: Long, hapticsAfterMs: Long) {
        synchronized(lock) {
            current?.halt()
            paused = null
            val from = offsetMs.coerceAtLeast(0L)
            begin(Playback(cue, settings, from, hapticsFromMs = from + hapticsAfterMs.coerceAtLeast(0L)))
        }
    }

    override fun pause() {
        synchronized(lock) {
            val playing = current ?: return
            playing.halt()
            paused = Playback(playing.cue, playing.settings, playing.positionMs(), playing.hapticsFromMs)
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

    override fun stopWithFade(fadeMs: Long) {
        val fading =
            synchronized(lock) {
                val active = current ?: run {
                    paused = null
                    _isPlaying.value = false
                    return
                }
                paused = null
                _isPlaying.value = false
                active
            }
        fading.requestToneFadeOut(fadeMs)
        scope.launch {
            delay(fadeMs.coerceAtLeast(0L) + 25L)
            synchronized(lock) {
                if (current === fading) {
                    fading.halt()
                    current = null
                } else {
                    fading.halt()
                }
            }
        }
    }

    private fun begin(playback: Playback) {
        current = playback
        var started = false
        try {
            started = playback.begin()
        } finally {
            if (!started) end(playback)
        }
        if (started) _isPlaying.value = true
    }

    /** Halts [playback] and leaves nothing playing; call while holding [lock]. */
    private fun end(playback: Playback) {
        playback.halt()
        current = null
        _isPlaying.value = false
    }

    /** One stretch of playback between start or resume and pause or stop; never restarted once halted. */
    private inner class Playback(
        val cue: PranicWaveCue,
        val settings: BellPlaybackSettings,
        private val offsetMs: Long,
        /** Wave time before which the haptics stay off the vibrator. */
        val hapticsFromMs: Long = offsetMs,
    ) {
        private var anchorElapsed = 0L

        // The tone, its focus and the interruption flag are guarded by [lock].
        private var tone: ToneStream? = null
        private var interrupted = false
        private var focus: Releasable? = null
        private var hapticJob: Job? = null
        private var limitJob: Job? = null
        private var wakeLock: Releasable? = null

        fun positionMs(): Long = offsetMs + (clock.elapsedRealtime() - anchorElapsed).coerceAtLeast(0L)

        fun begin(): Boolean {
            anchorElapsed = clock.elapsedRealtime()
            if (cue.limitMs != null && offsetMs >= cue.limitMs) return false
            // Like bells, the tone never plays over a call; haptics still pace the breath.
            val willRunTone = cue.tone && !backend.isInCall()
            if (!willRunTone && !cue.haptics) return false
            // Keeps the haptic schedule and the writer thread running with the screen off.
            wakeLock = backend.acquireWakeLock(WAKE_LOCK_TIMEOUT_MS)
            if (willRunTone) {
                val granted = backend.requestContinuousFocus(settings.output, ::onFocusChange)
                if (granted != null) {
                    focus = granted
                    playTone(offsetMs)
                } else if (!cue.haptics) {
                    return false
                }
            }
            if (cue.haptics) hapticJob = scope.launch { pulseHaptics() }
            cue.limitMs?.let { limit ->
                limitJob = scope.launch {
                    delay((limit - positionMs()).coerceAtLeast(0))
                    synchronized(lock) { if (current === this@Playback) end(this@Playback) }
                }
            }
            return true
        }

        fun requestToneFadeOut(fadeMs: Long) {
            tone?.requestFadeOut(fadeMs)
        }

        fun halt() {
            silenceTone()
            interrupted = false
            hapticJob?.cancel()
            limitJob?.cancel()
            if (hapticJob != null) haptics.cancel()
            releaseFocus()
            wakeLock?.release()
        }

        private fun playTone(fromMs: Long) {
            tone = ToneStream(cue.timing, settings, fromMs, cue.lockedCarrierHz, ::onToneFailed).also { it.start() }
        }

        private fun silenceTone() {
            tone?.halt()
            tone = null
        }

        private fun releaseFocus() {
            focus?.release()
            focus = null
        }

        /** No more tone for this playback. Without haptics there is nothing left to play. */
        private fun dropTone() {
            silenceTone()
            interrupted = false
            if (cue.haptics) releaseFocus() else end(this)
        }

        private fun onFocusChange(change: FocusChange) {
            synchronized(lock) {
                if (current !== this) return
                when (change) {
                    FocusChange.LOST_FOR_NOW -> {
                        if (tone != null) interrupted = true
                        silenceTone()
                    }

                    FocusChange.REGAINED -> {
                        if (!interrupted) return
                        interrupted = false
                        // From where the breath is now, so the tone stays with the haptics and the session.
                        playTone(positionMs())
                    }

                    FocusChange.LOST -> if (focus != null) dropTone()
                }
            }
        }

        private fun onToneFailed(failed: ToneStream) {
            synchronized(lock) {
                if (current === this && tone === failed) dropTone()
            }
        }

        /**
         * One swell per glide, timed by the same math as the tone; silence on the holds. Every wait is
         * measured from [positionMs], so a late timer shortens the next swell instead of adding up.
         */
        private suspend fun pulseHaptics() {
            val held = hapticsFromMs - positionMs()
            if (held > 0L) delay(held)
            var boundaryMs = maxOf(offsetMs, hapticsFromMs)
            while (true) {
                // A timer that fires a moment early still belongs to the phase it was waiting for.
                val waveMs = maxOf(positionMs(), boundaryMs)
                val position = PranicWaveMath.positionAt(cue.timing, waveMs)
                val left = minOf(position.phaseDurationMs - position.phaseElapsedMs, (cue.limitMs ?: Long.MAX_VALUE) - waveMs)
                if (left <= 0) return
                when (position.phase) {
                    WavePhase.INHALE ->
                        sensoryArbiter.request(SensoryPriority.WAVE, clock.elapsedRealtime(), left) {
                            it.breathWave(left, rising = true)
                        }

                    WavePhase.EXHALE ->
                        sensoryArbiter.request(SensoryPriority.WAVE, clock.elapsedRealtime(), left) {
                            it.breathWave(left, rising = false)
                        }

                    WavePhase.CROWN_HOLD, WavePhase.ROOT_HOLD -> Unit
                }
                boundaryMs = waveMs + left
                delay(boundaryMs - positionMs())
            }
        }
    }

    /** One writer thread and its sink; replaced, never restarted, after an interruption. */
    private inner class ToneStream(
        private val timing: PranicWaveTiming,
        private val settings: BellPlaybackSettings,
        private val fromMs: Long,
        private val lockedCarrierHz: Double?,
        private val onFailed: (ToneStream) -> Unit,
    ) {
        @Volatile private var halted = false

        @Volatile private var activeSynth: PcmWaveSynth? = null
        private var sink: WaveSink? = null

        fun start() {
            Thread(::run, THREAD_NAME).apply { isDaemon = true }.start()
        }

        fun requestFadeOut(fadeMs: Long) {
            activeSynth?.beginFadeOut(fadeMs)
        }

        fun halt() {
            synchronized(this) {
                halted = true
                sink?.halt()
            }
        }

        /** Runs on the dedicated playback thread. Ending without [halt] means the track failed. */
        private fun run() {
            try {
                stream()
            } catch (_: IllegalStateException) {
                // An AudioTrack that died under us; reported like any other failure below.
            } finally {
                if (!halted) onFailed(this)
            }
        }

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
                val synth = PcmWaveSynth(timing, startAtMs = fromMs, peak = PcmWaveSynth.DEFAULT_PEAK * BellGain.of(settings), lockedCarrierHz = lockedCarrierHz)
                activeSynth = synth
                val buffer = ShortArray(CHUNK_SAMPLES)
                opened.play()
                while (!halted && !synth.fadeOutFinished) {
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
                    activeSynth = null
                    sink = null
                    opened.release()
                }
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
