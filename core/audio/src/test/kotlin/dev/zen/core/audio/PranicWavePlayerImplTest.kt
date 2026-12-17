package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.Clock
import dev.zen.core.common.PranicWaveTiming
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class PranicWavePlayerImplTest {
    @Test fun boundedPacingTruncatesTheFinalPhaseAndCannotResumeAfterExpiry() = runTest {
        val player = player(this)
        val cue = PranicWaveCue(PranicWaveTiming(4000, 0, 5000, 0, 0f, 1f), tone = false, haptics = true, limitMs = 60000)
        player.start(cue, settings, offsetMs = 59000)
        runCurrent()
        assertThat(haptics.calls).containsExactly("down:1000")
        passTime(1000)
        assertThat(haptics.calls).containsExactly("down:1000", "cancel").inOrder()
        haptics.calls.clear()
        player.start(cue, settings, offsetMs = 60000)
        runCurrent()
        assertThat(haptics.calls).isEmpty()
    }

    private class FakeSink : WaveSink {
        val chunks: MutableList<ShortArray> = Collections.synchronizedList(mutableListOf())
        val firstWrite = CountDownLatch(1)
        val released = CountDownLatch(1)

        @Volatile var writerThread: String? = null

        @Volatile var halts = 0

        @Volatile var played = false

        /** Set before the first write to make the track report an error. */
        @Volatile var writeError = false

        override fun play() {
            played = true
        }

        override fun write(buffer: ShortArray, offset: Int, count: Int): Int {
            writerThread = Thread.currentThread().name
            chunks += buffer.copyOfRange(offset, offset + count)
            firstWrite.countDown()
            // Mimics a blocking AudioTrack write.
            Thread.sleep(2)
            return if (writeError) -6 else count
        }

        override fun halt() {
            halts++
        }

        override fun release() {
            released.countDown()
        }
    }

    private class FakeBackend : AudioBackend {
        var inCall = false
        var focusRequests = 0
        var focusReleases = 0
        var wakeLocks = 0
        var wakeLockReleases = 0
        var failFocus = false
        var refuseFocus = false
        var focusListener: (FocusChange) -> Unit = {}

        override fun isInCall() = inCall

        override fun streamVolume(output: AudioOutput) = 5

        override fun requestTransientFocus(output: AudioOutput, onChange: (FocusChange) -> Unit): Releasable {
            check(!failFocus) { "no audio service" }
            focusRequests++
            focusListener = onChange
            return Releasable { focusReleases++ }
        }

        override fun requestContinuousFocus(output: AudioOutput, onChange: (FocusChange) -> Unit): Releasable? {
            check(!failFocus) { "no audio service" }
            focusRequests++
            if (refuseFocus) return null
            focusListener = onChange
            return Releasable { focusReleases++ }
        }

        override fun acquireWakeLock(timeoutMs: Long): Releasable {
            wakeLocks++
            return Releasable { wakeLockReleases++ }
        }

        override fun createVoice(rawResId: Int, output: AudioOutput): BellVoice? = null
    }

    private class FakeHaptics : HapticCuePlayer {
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())

        override fun beadTick() = Unit

        override fun milestoneTick() = Unit

        override fun holdRamp() = Unit

        override fun bellPulse() = Unit

        override fun jyotiSwell() = Unit

        override fun breathWave(durationMs: Long, rising: Boolean) {
            calls += "${if (rising) "up" else "down"}:$durationMs"
        }

        override fun cancel() {
            calls += "cancel"
        }
    }

    private class ManualClock : Clock {
        @Volatile var elapsed = 50_000L

        override fun elapsedRealtime() = elapsed

        override fun currentTimeMillis() = 1_700_000_000_000L + elapsed
    }

    private val timing = PranicWaveTiming(10_000L, 2_000L, 10_000L, 1_000L, 2f, 1.30f)
    private val sinks: MutableList<FakeSink> = Collections.synchronizedList(mutableListOf())
    private val backend = FakeBackend()
    private val haptics = FakeHaptics()
    private val clock = ManualClock()
    private val settings = BellPlaybackSettings(volumePct = 100f)
    private var player: PranicWavePlayerImpl? = null

    /** What the next opened sinks do. */
    private var sinksFailWrites = false
    private var sinksRefuseToOpen = false

    private fun player(scope: TestScope = TestScope()) = PranicWavePlayerImpl(
        sinkFactory = { rate, _ ->
            assertThat(rate).isEqualTo(24_000)
            if (sinksRefuseToOpen) null else FakeSink().also { it.writeError = sinksFailWrites }.also { sinks += it }
        },
        backend = backend,
        haptics = haptics,
        clock = clock,
        scope = scope,
    ).also { player = it }

    private fun awaitSink(index: Int): FakeSink {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (sinks.size <= index) {
            check(System.nanoTime() < deadline) { "sink $index never opened" }
            Thread.sleep(1)
        }
        return sinks[index].also { assertThat(it.firstWrite.await(5, TimeUnit.SECONDS)).isTrue() }
    }

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "$what never happened" }
            Thread.sleep(1)
        }
    }

    /** Moves the wall clock and the test dispatcher together. */
    private fun TestScope.passTime(ms: Long) {
        clock.elapsed += ms
        advanceTimeBy(ms)
        runCurrent()
    }

    @After
    fun tearDown() {
        player?.stop()
    }

    @Test
    fun tone_streamsOnADedicatedThread_andStopHaltsImmediately() {
        val player = player()
        player.start(PranicWaveCue(timing), settings)
        val sink = awaitSink(0)

        assertThat(sink.played).isTrue()
        assertThat(sink.writerThread).isEqualTo(PranicWavePlayerImpl.THREAD_NAME)
        assertThat(player.isPlaying.value).isTrue()
        assertThat(backend.focusRequests).isEqualTo(1)

        player.stop()
        // The halt is synchronous: the sink is told before stop() returns.
        assertThat(sink.halts).isEqualTo(1)
        assertThat(player.isPlaying.value).isFalse()
        assertThat(sink.released.await(5, TimeUnit.SECONDS)).isTrue()
        val written = sink.chunks.size
        Thread.sleep(20)
        assertThat(sink.chunks.size).isEqualTo(written)
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(backend.wakeLocks)
    }

    @Test
    fun pause_halts_andResumeContinuesFromThePausedPosition() {
        val player = player()
        player.start(PranicWaveCue(timing), settings)
        val first = awaitSink(0)
        // The inhale begins silent and fades in.
        assertThat(first.chunks.first().maxOf { abs(it.toInt()) }).isLessThan(100)

        clock.elapsed += 5_000L
        player.pause()
        assertThat(first.halts).isEqualTo(1)
        assertThat(player.isPlaying.value).isFalse()
        assertThat(first.released.await(5, TimeUnit.SECONDS)).isTrue()

        player.resume()
        val second = awaitSink(1)
        // Resumed mid-inhale at full envelope: a short start ramp, then a loud tone straight away.
        val opening = second.chunks.first()
        assertThat(opening.first()).isEqualTo(0.toShort())
        assertThat(opening.maxOf { abs(it.toInt()) }).isGreaterThan(1_000)
        assertThat(player.isPlaying.value).isTrue()
    }

    @Test
    fun resume_withoutPause_andRepeatedStop_areNoOps() {
        val player = player()
        player.resume()
        player.stop()
        player.stop()
        assertThat(sinks).isEmpty()
        assertThat(backend.wakeLocks).isEqualTo(0)
    }

    @Test
    fun startReplacesTheRunningWave() {
        val player = player()
        player.start(PranicWaveCue(timing), settings)
        val first = awaitSink(0)
        player.start(PranicWaveCue(timing), settings, offsetMs = 12_000L)
        assertThat(first.halts).isEqualTo(1)
        awaitSink(1)
        assertThat(backend.wakeLocks).isEqualTo(2)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
    }

    @Test
    fun hapticsOnly_swellsEachGlide_silentOnHolds_andCancelsOnPause() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = false, haptics = true), settings)
        runCurrent()
        assertThat(haptics.calls).containsExactly("up:10000")

        passTime(10_000L)
        assertThat(haptics.calls).containsExactly("up:10000")
        passTime(2_000L)
        assertThat(haptics.calls).containsExactly("up:10000", "down:10000").inOrder()

        player.pause()
        assertThat(haptics.calls.last()).isEqualTo("cancel")
        advanceTimeBy(60_000L)
        runCurrent()
        assertThat(haptics.calls).containsExactly("up:10000", "down:10000", "cancel").inOrder()
        // No AudioTrack is opened for a haptic-only wave.
        assertThat(sinks).isEmpty()
        assertThat(backend.focusRequests).isEqualTo(0)
    }

    // #62: started with a bell, the wave keeps off the vibrator until the bell's haptics have played.
    @Test
    fun hapticsHeldForABell_startOnlyAfterTheHold_withWhatIsLeftOfTheGlide() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = false, haptics = true), settings, hapticsAfterMs = 2_000L)
        runCurrent()
        assertThat(haptics.calls).isEmpty()

        passTime(1_999L)
        assertThat(haptics.calls).isEmpty()
        passTime(1L)
        assertThat(haptics.calls).containsExactly("up:8000")

        passTime(8_000L + 2_000L)
        assertThat(haptics.calls).containsExactly("up:8000", "down:10000").inOrder()
        player.stop()
    }

    @Test
    fun aHapticHold_survivesAPauseInsideIt() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = false, haptics = true), settings, hapticsAfterMs = 2_000L)
        runCurrent()
        passTime(500L)
        player.pause()
        player.resume()
        runCurrent()
        assertThat(haptics.calls).containsExactly("cancel")

        passTime(1_500L)
        assertThat(haptics.calls).containsExactly("cancel", "up:8000").inOrder()
        player.stop()
    }

    @Test
    fun hapticsResumedMidGlide_swellOnlyForWhatIsLeft() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = false, haptics = true), settings, offsetMs = 16_000L)
        runCurrent()
        assertThat(haptics.calls).containsExactly("down:6000")
        player.stop()
    }

    @Test
    fun hapticsThatWakeLate_stayAnchoredToThePlaybackPosition() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = false, haptics = true), settings)
        runCurrent()

        // The crown hold's timer fires 500 ms late, and the exhale's a further 200 ms late.
        clock.elapsed += 500L
        passTime(10_000L)
        clock.elapsed += 700L
        passTime(1_500L)

        assertThat(haptics.calls).containsExactly("up:10000", "down:9300").inOrder()
        player.stop()
    }

    @Test
    fun hapticsThatWakeAMomentEarly_doNotPulseAgainForTheSameGlide() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = false, haptics = true), settings)
        runCurrent()

        // The dispatcher fires 1 ms before the clock reaches the end of the inhale.
        clock.elapsed -= 1L
        passTime(10_000L)

        assertThat(haptics.calls).containsExactly("up:10000")
        passTime(2_001L)
        assertThat(haptics.calls).containsExactly("up:10000", "down:10000").inOrder()
        player.stop()
    }

    @Test
    fun aTransientFocusLoss_silencesTheTone_andTheGainResumesItAtTheCurrentPosition() {
        val player = player()
        player.start(PranicWaveCue(timing), settings)
        val first = awaitSink(0)

        backend.focusListener(FocusChange.LOST_FOR_NOW)
        assertThat(first.halts).isEqualTo(1)
        assertThat(first.released.await(5, TimeUnit.SECONDS)).isTrue()
        assertThat(player.isPlaying.value).isTrue()

        clock.elapsed += 5_000L
        backend.focusListener(FocusChange.REGAINED)
        // Mid-inhale, so the tone returns at full envelope instead of starting the breath over.
        assertThat(awaitSink(1).chunks.first().maxOf { abs(it.toInt()) }).isGreaterThan(1_000)
        assertThat(backend.focusRequests).isEqualTo(1)
    }

    @Test
    fun aGainWithoutALoss_leavesTheRunningToneAlone() {
        val player = player()
        player.start(PranicWaveCue(timing), settings)
        val first = awaitSink(0)

        // What the app's own bell causes when it hands focus back.
        backend.focusListener(FocusChange.REGAINED)
        Thread.sleep(20)

        assertThat(first.halts).isEqualTo(0)
        assertThat(sinks).hasSize(1)
        player.stop()
    }

    @Test
    fun aPermanentFocusLoss_endsAToneOnlyWaveAndFreesTheWakeLock() {
        val player = player()
        player.start(PranicWaveCue(timing), settings)
        val sink = awaitSink(0)

        backend.focusListener(FocusChange.LOST)

        assertThat(sink.halts).isEqualTo(1)
        assertThat(player.isPlaying.value).isFalse()
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
        backend.focusListener(FocusChange.REGAINED)
        player.stop()
        assertThat(sinks).hasSize(1)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
    }

    @Test
    fun aPermanentFocusLoss_keepsHapticsPacing() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, haptics = true), settings)
        awaitSink(0)
        runCurrent()

        backend.focusListener(FocusChange.LOST)
        passTime(12_000L)

        assertThat(player.isPlaying.value).isTrue()
        assertThat(backend.wakeLockReleases).isEqualTo(0)
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(haptics.calls).containsExactly("up:10000", "down:10000").inOrder()
        player.stop()
        assertThat(backend.focusReleases).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(1)
    }

    @Test
    fun aTrackWriteError_releasesTheWakeLockAndFocus_andClearsIsPlaying() {
        sinksFailWrites = true
        val player = player()
        player.start(PranicWaveCue(timing), settings)

        awaitTrue("isPlaying = false") { !player.isPlaying.value }
        assertThat(sinks.single().released.await(5, TimeUnit.SECONDS)).isTrue()
        assertThat(backend.wakeLockReleases).isEqualTo(1)
        assertThat(backend.focusReleases).isEqualTo(1)
        player.stop()
        assertThat(backend.wakeLockReleases).isEqualTo(1)
    }

    @Test
    fun aTrackThatCannotOpen_releasesTheWakeLock() {
        sinksRefuseToOpen = true
        val player = player()
        player.start(PranicWaveCue(timing), settings)

        awaitTrue("isPlaying = false") { !player.isPlaying.value }
        assertThat(backend.wakeLockReleases).isEqualTo(1)
        assertThat(backend.focusReleases).isEqualTo(1)
    }

    @Test
    fun aFailureWhileStarting_releasesTheWakeLock() {
        backend.failFocus = true
        val player = player()

        assertThrows(IllegalStateException::class.java) { player.start(PranicWaveCue(timing), settings) }

        assertThat(player.isPlaying.value).isFalse()
        assertThat(backend.wakeLockReleases).isEqualTo(1)
    }

    @Test
    fun inCall_skipsTheToneButKeepsHaptics() = runTest {
        backend.inCall = true
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = true, haptics = true), settings)
        runCurrent()
        assertThat(backend.focusRequests).isEqualTo(0)
        assertThat(haptics.calls).containsExactly("up:10000")
        Thread.sleep(20)
        assertThat(sinks).isEmpty()
        player.stop()
    }

    @Test
    fun inCall_onToneOnlyWave_doesNotAcquireWakeLockOrPlay() = runTest {
        backend.inCall = true
        val player = player(this)

        player.start(PranicWaveCue(timing, tone = true, haptics = false), settings)
        runCurrent()

        assertThat(backend.wakeLocks).isEqualTo(0)
        assertThat(backend.focusRequests).isEqualTo(0)
        assertThat(sinks).isEmpty()
        assertThat(player.isPlaying.value).isFalse()
    }

    @Test
    fun refusedFocus_onToneOnlyWave_releasesWakeLockWithoutOpeningSink() {
        backend.refuseFocus = true
        val player = player()

        player.start(PranicWaveCue(timing, tone = true, haptics = false), settings)

        assertThat(backend.focusRequests).isEqualTo(1)
        assertThat(backend.wakeLockReleases).isEqualTo(backend.wakeLocks)
        assertThat(sinks).isEmpty()
        assertThat(player.isPlaying.value).isFalse()
    }

    @Test
    fun refusedFocus_onToneAndHaptics_skipsToneAndKeepsHapticsPacing() = runTest {
        backend.refuseFocus = true
        val player = player(this)

        player.start(PranicWaveCue(timing, tone = true, haptics = true), settings)
        runCurrent()

        assertThat(sinks).isEmpty()
        assertThat(player.isPlaying.value).isTrue()
        assertThat(haptics.calls).containsExactly("up:10000")
        player.stop()
        assertThat(backend.wakeLockReleases).isEqualTo(backend.wakeLocks)
    }
}
