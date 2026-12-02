package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BellPlayerImplTest {
    private class FakeVoice(
        val rawResId: Int,
        val output: AudioOutput,
    ) : BellVoice {
        val volumes = mutableListOf<Float>()
        var started = false
        var released = false
        private var onDone: (() -> Unit)? = null

        override fun start(onDone: () -> Unit) {
            started = true
            this.onDone = onDone
        }

        override fun setVolume(gain: Float) {
            volumes += gain
        }

        override fun release() {
            released = true
        }

        fun finish() = onDone?.invoke()
    }

    private class FakeBackend : AudioBackend {
        var inCall = false
        var volume = 5
        var failVoices = false

        /** Runs while a voice is being made, as a cancellation arriving mid-creation would. */
        var whileCreating: (() -> Unit)? = null
        val voices = mutableListOf<FakeVoice>()
        var focusRequests = 0
        var focusReleases = 0
        val wakeLockTimeouts = mutableListOf<Long>()
        var wakeLockReleases = 0

        override fun isInCall() = inCall

        override fun streamVolume(output: AudioOutput) = volume

        override fun requestTransientFocus(output: AudioOutput, onChange: (FocusChange) -> Unit): Releasable {
            focusRequests++
            return Releasable { focusReleases++ }
        }

        override fun requestContinuousFocus(output: AudioOutput, onChange: (FocusChange) -> Unit): Releasable {
            focusRequests++
            return Releasable { focusReleases++ }
        }

        override fun acquireWakeLock(timeoutMs: Long): Releasable {
            wakeLockTimeouts += timeoutMs
            return Releasable { wakeLockReleases++ }
        }

        override fun createVoice(rawResId: Int, output: AudioOutput): BellVoice? {
            if (failVoices) return null
            return FakeVoice(rawResId, output).also {
                voices += it
                whileCreating?.invoke()
            }
        }
    }

    private class FakeHaptics : HapticCuePlayer {
        val calls = mutableListOf<String>()

        override fun beadTick() {
            calls += "bead"
        }

        override fun milestoneTick() {
            calls += "milestone"
        }

        override fun holdRamp() {
            calls += "hold"
        }

        override fun bellPulse() {
            calls += "pulse"
        }

        override fun jyotiSwell() {
            calls += "swell"
        }

        override fun breathWave(durationMs: Long, rising: Boolean) {
            calls += if (rising) "wave_up" else "wave_down"
        }

        override fun cancel() {
            calls += "cancel"
        }
    }

    private val backend = FakeBackend()
    private val haptics = FakeHaptics()

    private fun TestScope.player() = BellPlayerImpl(backend, haptics, scope = this, ioDispatcher = StandardTestDispatcher(testScheduler))

    @Test
    fun threeStrikes_spawnOnePlayerPerStrike_withSingleFocusHeldUntilLastDecay() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.GONG_TEMPLE, strikes = 3), BellPlaybackSettings(volumePct = 50f))
        runCurrent()

        assertThat(player.isPlaying.value).isTrue()
        assertThat(backend.voices).hasSize(1)
        assertThat(backend.voices[0].rawResId).isEqualTo(R.raw.gong_temple)
        assertThat(backend.voices[0].output).isEqualTo(AudioOutput.ALARM)
        assertThat(backend.voices[0].started).isTrue()
        assertThat(backend.voices[0].volumes).containsExactly(0.25f)
        assertThat(backend.wakeLockTimeouts).containsExactly(BellPlayerImpl.wakeLockTimeoutMs(3))

        advanceTimeBy(BellPlayerImpl.STRIKE_SPACING_MS)
        runCurrent()
        assertThat(backend.voices).hasSize(2)
        advanceTimeBy(BellPlayerImpl.STRIKE_SPACING_MS)
        runCurrent()
        assertThat(backend.voices).hasSize(3)

        // Earlier strikes finishing never releases focus while a later one is still decaying.
        backend.voices[0].finish()
        backend.voices[1].finish()
        runCurrent()
        assertThat(backend.voices[0].released).isTrue()
        assertThat(backend.focusReleases).isEqualTo(0)
        assertThat(player.isPlaying.value).isTrue()

        backend.voices[2].finish()
        runCurrent()
        assertThat(backend.focusRequests).isEqualTo(1)
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
        assertThat(backend.voices.all { it.released }).isTrue()
        assertThat(player.isPlaying.value).isFalse()
    }

    @Test
    fun stop_fadesOutAndReleasesEverything_andCancelsPendingStrikes() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.BOWL_SOFT, strikes = 3), BellPlaybackSettings(volumePct = 100f))
        runCurrent()
        assertThat(backend.voices).hasSize(1)

        player.stop()
        advanceUntilIdle()

        val voice = backend.voices.single()
        assertThat(voice.released).isTrue()
        assertThat(voice.volumes.last()).isWithin(1e-6f).of(0f)
        assertThat(voice.volumes.size).isGreaterThan(2)
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
        assertThat(haptics.calls).contains("cancel")
        assertThat(player.isPlaying.value).isFalse()
    }

    @Test
    fun newEvent_replacesThePreviousOne() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.GONG_TEMPLE, strikes = 3), BellPlaybackSettings())
        runCurrent()
        player.launch(BellCue(BellCatalog.CHIME_WOOD), BellPlaybackSettings())
        runCurrent()
        advanceTimeBy(BellPlayerImpl.STRIKE_SPACING_MS * 3)
        runCurrent()

        assertThat(backend.voices.map { it.rawResId }).containsExactly(R.raw.gong_temple, R.raw.chime_wood).inOrder()
        assertThat(backend.voices[0].released).isTrue()
        assertThat(player.isPlaying.value).isTrue()

        backend.voices[1].finish()
        advanceUntilIdle()
        assertThat(player.isPlaying.value).isFalse()
        assertThat(backend.focusReleases).isEqualTo(backend.focusRequests)
    }

    @Test
    fun inCall_skipsAudioAndFallsBackToVibration() = runTest {
        backend.inCall = true
        val player = player()
        player.play(BellCue(BellCatalog.BOWL_SOFT), BellPlaybackSettings())

        assertThat(backend.voices).isEmpty()
        assertThat(backend.focusRequests).isEqualTo(0)
        assertThat(haptics.calls).containsExactly("pulse")
        assertThat(player.isPlaying.value).isFalse()
    }

    @Test
    fun earsSealed_swellsFirst_andPulsesOnLaterStrikesOnly() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.BOWL_SOFT, strikes = 2, vibrate = true, earsSealed = true), BellPlaybackSettings())
        runCurrent()
        assertThat(haptics.calls).containsExactly("swell")

        advanceTimeBy(BellPlayerImpl.STRIKE_SPACING_MS)
        runCurrent()
        assertThat(haptics.calls).containsExactly("swell", "pulse").inOrder()
        backend.voices.forEach { it.finish() }
        advanceUntilIdle()
    }

    @Test
    fun vibrateWithBellSetting_pulsesEveryStrike() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.BOWL_SOFT, strikes = 2), BellPlaybackSettings(vibrateWithBell = true))
        advanceTimeBy(BellPlayerImpl.STRIKE_SPACING_MS + 1)
        assertThat(haptics.calls).containsExactly("pulse", "pulse")
        backend.voices.forEach { it.finish() }
        advanceUntilIdle()
    }

    @Test
    fun fadeIn_rampsFromSilenceToTargetGain() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.BOWL_SOFT), BellPlaybackSettings(volumePct = 100f, attenuationDb = -20f, fadeInMs = 200L))
        advanceTimeBy(250L)
        val volumes = backend.voices.single().volumes
        assertThat(volumes.first()).isEqualTo(0f)
        assertThat(volumes.last()).isWithin(1e-6f).of(0.1f)
        assertThat(volumes).isInOrder()
        backend.voices.single().finish()
        advanceUntilIdle()
    }

    // A player prepared on the IO thread and then abandoned would hold its native resources for good.
    @Test
    fun cancelledWhileAVoiceIsBeingCreated_releasesIt() = runTest {
        val player = player()
        lateinit var ringing: kotlinx.coroutines.Job
        backend.whileCreating = { ringing.cancel() }
        ringing = player.launch(BellCue(BellCatalog.BOWL_SOFT), BellPlaybackSettings())

        advanceUntilIdle()

        assertThat(backend.voices.single().released).isTrue()
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
    }

    @Test
    fun stoppedPartWayThroughAFadeIn_fadesOutFromWhereItHadGot_notFromFullGain() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.BOWL_SOFT), BellPlaybackSettings(volumePct = 100f, attenuationDb = -20f, fadeInMs = 1_000L))
        advanceTimeBy(500L)
        val voice = backend.voices.single()
        val reached = voice.volumes.last()
        val before = voice.volumes.size
        assertThat(reached).isGreaterThan(0f)
        assertThat(reached).isLessThan(0.1f)

        player.stop()
        advanceUntilIdle()

        val fadeOut = voice.volumes.drop(before)
        assertThat(fadeOut).isNotEmpty()
        assertThat(fadeOut.max()).isAtMost(reached + 1e-6f)
        assertThat(fadeOut.last()).isWithin(1e-6f).of(0f)
    }

    @Test
    fun unknownSound_fallsBackToSoftBowl_andStrikesAreClamped() = runTest {
        val player = player()
        player.launch(BellCue("retired_sound", strikes = 9), BellPlaybackSettings(output = AudioOutput.MEDIA))
        advanceTimeBy(BellPlayerImpl.STRIKE_SPACING_MS * 5)
        assertThat(backend.voices).hasSize(BellPlayerImpl.MAX_STRIKES)
        assertThat(backend.voices.all { it.rawResId == R.raw.bowl_soft && it.output == AudioOutput.MEDIA }).isTrue()
        backend.voices.forEach { it.finish() }
        advanceUntilIdle()
        assertThat(player.isPlaying.value).isFalse()
    }

    @Test
    fun unplayableResource_stillReleasesFocusAndWakeLock() = runTest {
        backend.failVoices = true
        val player = player()
        player.play(BellCue(BellCatalog.BOWL_SOFT, strikes = 2), BellPlaybackSettings())
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
        assertThat(player.isPlaying.value).isFalse()
    }

    @Test
    fun decayNeverReported_isCappedBySafetyTimeout() = runTest {
        val player = player()
        player.launch(BellCue(BellCatalog.BOWL_SOFT), BellPlaybackSettings())
        advanceTimeBy(BellPlayerImpl.MAX_DECAY_MS + 1_000L)
        assertThat(player.isPlaying.value).isFalse()
        assertThat(backend.voices.single().released).isTrue()
    }

    @Test
    fun mutedStream_isDetected() = runTest {
        val player = player()
        assertThat(player.isOutputStreamMuted(AudioOutput.ALARM)).isFalse()
        backend.volume = 0
        assertThat(player.isOutputStreamMuted(AudioOutput.ALARM)).isTrue()
    }
}
