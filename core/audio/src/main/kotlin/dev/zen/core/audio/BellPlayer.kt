package dev.zen.core.audio

import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.IoDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rings synthesized bells (plan §7.1).
 *
 * Only one bell event rings at a time: starting a new one stops the previous (with a short
 * fade). Callers on a timing-critical path (receivers, controller mutex) must use [launch] and
 * never wait on audio.
 */
interface BellPlayer {
    /** True while any bell event is ringing or fading out; drives the service "ringing out" tail. */
    val isPlaying: StateFlow<Boolean>

    /** Rings [cue] and suspends until every strike has decayed (or the event is stopped). Cancelling the caller stops the bell. */
    suspend fun play(cue: BellCue, settings: BellPlaybackSettings)

    /** Fire-and-forget variant of [play] on the application scope; cancel the returned job to stop just this event. */
    fun launch(cue: BellCue, settings: BellPlaybackSettings): Job

    /** Stops the current event immediately (short fade-out); never blocks. */
    fun stop()

    /** True if the selected system stream is at volume `0`, so bells would be inaudible. */
    fun isOutputStreamMuted(output: AudioOutput): Boolean

    /** [isOutputStreamMuted], re-checked about once a second while collected. */
    fun outputMuted(output: AudioOutput): Flow<Boolean>
}

@Singleton
class BellPlayerImpl
@Inject
constructor(
    private val backend: AudioBackend,
    private val haptics: HapticCuePlayer,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : BellPlayer {
    private val lock = Any()
    private var current: Job? = null
    private var activeEvents = 0

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    override suspend fun play(cue: BellCue, settings: BellPlaybackSettings) {
        val job = launch(cue, settings)
        try {
            job.join()
        } catch (e: CancellationException) {
            job.cancel()
            throw e
        }
    }

    override fun launch(cue: BellCue, settings: BellPlaybackSettings): Job = synchronized(lock) {
        current?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) { ring(cue, settings) }
        current = job
        activeEvents++
        _isPlaying.value = true
        job.invokeOnCompletion {
            synchronized(lock) {
                activeEvents--
                if (current === job) current = null
                _isPlaying.value = activeEvents > 0
            }
        }
        job.start()
        job
    }

    override fun stop() {
        synchronized(lock) { current?.cancel() }
        haptics.cancel()
    }

    override fun isOutputStreamMuted(output: AudioOutput): Boolean = backend.streamVolume(output) == 0

    override fun outputMuted(output: AudioOutput): Flow<Boolean> = flow {
        while (true) {
            emit(isOutputStreamMuted(output))
            delay(MUTE_POLL_MS)
        }
    }.distinctUntilChanged().flowOn(ioDispatcher)

    private suspend fun ring(cue: BellCue, settings: BellPlaybackSettings) {
        val strikes = cue.strikes.coerceIn(1, MAX_STRIKES)
        val pulse = cue.vibrate || settings.vibrateWithBell
        if (cue.earsSealed) haptics.jyotiSwell()
        if (backend.isInCall()) {
            // In-call guard: never ring over a call; a gentle vibration stands in for the bell.
            if (!cue.earsSealed && settings.nightDeadlineElapsed == null) haptics.bellPulse()
            return
        }

        val wakeLock = backend.acquireWakeLock(wakeLockTimeoutMs(strikes))
        // One focus request per bell event, held until the last strike decays.
        val focus = backend.requestTransientFocus(settings.output)
        val gain = BellGain.of(settings)
        val strikesRinging = mutableListOf<Strike>()
        try {
            val rawResId = BellCatalog.resolve(cue.soundId).rawResId
            coroutineScope {
                repeat(strikes) { index ->
                    if (index > 0) delay(STRIKE_SPACING_MS)
                    // A pulse would replace the swell on the shared actuator; strike 1 keeps the swell.
                    if (pulse && !(cue.earsSealed && index == 0)) haptics.bellPulse()
                    val voice = createVoice(rawResId, settings.output) ?: return@repeat
                    val strike = Strike(voice)
                    strikesRinging += strike
                    strike.setLevel(if (settings.fadeInMs > 0) 0f else gain)
                    val deadline = settings.nightDeadlineElapsed
                    if (deadline != null && android.os.SystemClock.elapsedRealtime() >= deadline) return@repeat
                    voice.start {
                        strike.done.complete(Unit)
                        voice.release()
                    }
                    settings.onNightEmission?.invoke()
                    if (settings.fadeInMs > 0) launch { fade(strike, to = gain, durationMs = settings.fadeInMs) }
                }
            }
            withTimeoutOrNull(settings.nightDeadlineElapsed?.let { minOf(MAX_DECAY_MS, it - android.os.SystemClock.elapsedRealtime()) } ?: MAX_DECAY_MS) { strikesRinging.forEach { it.done.await() } }
        } finally {
            withContext(NonCancellable) {
                val ringing = strikesRinging.filterNot { it.done.isCompleted }
                if (ringing.isNotEmpty() && settings.nightDeadlineElapsed == null) {
                    // From wherever each strike has got to: one stopped mid-fade-in must not jump up to full gain first.
                    coroutineScope { ringing.forEach { strike -> launch { fade(strike, to = 0f, durationMs = STOP_FADE_MS) } } }
                }
                strikesRinging.forEach { it.voice.release() }
                focus.release()
                wakeLock.release()
            }
        }
    }

    /** One strike and the volume it was last set to, which a fade-out starts from. */
    private class Strike(
        val voice: BellVoice,
    ) {
        val done = CompletableDeferred<Unit>()

        @Volatile var level = 0f
            private set

        fun setLevel(gain: Float) {
            level = gain
            voice.setVolume(gain)
        }
    }

    /**
     * Makes a voice on the IO dispatcher. If the bell is cancelled while that runs, the finished
     * voice is released here: it would otherwise be lost, native player and all.
     */
    private suspend fun createVoice(rawResId: Int, output: AudioOutput): BellVoice? {
        var made: BellVoice? = null
        try {
            return withContext(ioDispatcher) { backend.createVoice(rawResId, output).also { made = it } }
        } catch (e: CancellationException) {
            made?.release()
            throw e
        }
    }

    /** Raised-cosine software fade from the strike's current level to [to], in [FADE_STEP_MS] steps. */
    private suspend fun fade(strike: Strike, to: Float, durationMs: Long) {
        val from = strike.level
        val steps = (durationMs / FADE_STEP_MS).coerceAtLeast(1L)
        for (step in 1..steps) {
            delay(FADE_STEP_MS)
            strike.setLevel(from + (to - from) * BellGain.raisedCosine(step / steps.toFloat()))
        }
    }

    companion object {
        const val MAX_STRIKES = 3
        const val STRIKE_SPACING_MS = 2_500L

        /** Safety cap on waiting for the last strike to decay (assets are ≤ 16 s). */
        const val MAX_DECAY_MS = 25_000L
        const val STOP_FADE_MS = 300L
        const val FADE_STEP_MS = 20L
        const val MUTE_POLL_MS = 1_000L

        fun wakeLockTimeoutMs(strikes: Int): Long = (strikes - 1) * STRIKE_SPACING_MS + MAX_DECAY_MS + 5_000L
    }
}
