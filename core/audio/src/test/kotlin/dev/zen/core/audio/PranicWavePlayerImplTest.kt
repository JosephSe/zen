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
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class PranicWavePlayerImplTest {
    private class FakeSink : WaveSink {
        val chunks: MutableList<ShortArray> = Collections.synchronizedList(mutableListOf())
        val firstWrite = CountDownLatch(1)
        val released = CountDownLatch(1)

        @Volatile var writerThread: String? = null

        @Volatile var halts = 0

        @Volatile var played = false

        override fun play() {
            played = true
        }

        override fun write(buffer: ShortArray, offset: Int, count: Int): Int {
            writerThread = Thread.currentThread().name
            chunks += buffer.copyOfRange(offset, offset + count)
            firstWrite.countDown()
            // Mimics a blocking AudioTrack write.
            Thread.sleep(2)
            return count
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

        override fun isInCall() = inCall

        override fun streamVolume(output: AudioOutput) = 5

        override fun requestTransientFocus(output: AudioOutput): Releasable {
            focusRequests++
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

    private fun player(scope: TestScope = TestScope()) = PranicWavePlayerImpl(
        sinkFactory = { rate, _ ->
            assertThat(rate).isEqualTo(24_000)
            FakeSink().also { sinks += it }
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

        advanceTimeBy(10_000L)
        runCurrent()
        assertThat(haptics.calls).containsExactly("up:10000")
        advanceTimeBy(2_000L)
        runCurrent()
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

    @Test
    fun hapticsResumedMidGlide_swellOnlyForWhatIsLeft() = runTest {
        val player = player(this)
        player.start(PranicWaveCue(timing, tone = false, haptics = true), settings, offsetMs = 16_000L)
        runCurrent()
        assertThat(haptics.calls).containsExactly("down:6000")
        player.stop()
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
}
