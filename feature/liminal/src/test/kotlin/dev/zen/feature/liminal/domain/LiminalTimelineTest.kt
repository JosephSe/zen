package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class LiminalTimelineTest {
    private val t0 = 1_000_000L
    private val wall0 = 1_700_000_000_000L
    private val profile = AcousticProfile(id = 1L, name = "Pillow", whisperFloorDb = -36f, cueBoostDb = 2f)

    private fun config(
        mode: LiminalMode = LiminalMode.PASSIVE_TLR,
        conditioning: Boolean = true,
        windows: Int = 3,
        pulses: Int = 3,
        floor: Float = -36f,
        boost: Float = 2f,
        rebound: List<Duration> = listOf(20.minutes, 35.minutes, 50.minutes),
    ) = LiminalConfig(
        mode = mode,
        profile = profile.copy(whisperFloorDb = floor, cueBoostDb = boost),
        runBedtimeConditioning = conditioning,
        cueWindowCount = windows,
        ladderPulsesPerWindow = pulses,
        wbtbReboundOffsets = rebound,
    )

    private fun start(config: LiminalConfig = config()) = LiminalTimeline.start(config, t0, wall0)

    private fun ms(d: Duration) = d.inWholeMilliseconds

    /** Delivers every alarm exactly on time up to [until]; returns the runtime and the cues rung. */
    private fun runUntil(runtime: NightRuntime, until: Long): Pair<NightRuntime, List<PlannedCue>> {
        var current = runtime
        val rung = mutableListOf<PlannedCue>()
        while (true) {
            val next = LiminalTimeline.nextBoundaryAt(current) ?: break
            if (next > until) break
            val transition = LiminalTimeline.advanceDue(current, next)
            transition.cue?.let(rung::add)
            current = transition.runtime
        }
        return current to rung
    }

    @Test
    fun start_schedulesFourConditioningPulsesAtFloorPlusFour() {
        val night = start()

        assertThat(night.phase).isEqualTo(NightPhase.CONDITIONING)
        val conditioning = night.pendingCues.filter { it.kind == CueKind.CONDITIONING }
        assertThat(conditioning.map { it.atElapsed - t0 }).containsExactly(15_000L, 60_000L, 105_000L, 150_000L).inOrder()
        assertThat(conditioning.map { it.levelDb }.distinct()).containsExactly(-32f)
        assertThat(LiminalTimeline.nextBoundaryAt(night)).isEqualTo(t0 + 15_000L)
        assertThat(night.sleepStartElapsed).isEqualTo(t0 + 180_000L)
    }

    @Test
    fun conditioning_firesEachPulseThenSilenceGateBeginsAtThreeMinutesWithoutATouch() {
        val (night, rung) = runUntil(start(), t0 + 180_000L)

        assertThat(rung.map { it.kind }).containsExactly(CueKind.CONDITIONING, CueKind.CONDITIONING, CueKind.CONDITIONING, CueKind.CONDITIONING)
        assertThat(night.phase).isEqualTo(NightPhase.SILENCE_GATE)
        assertThat(night.conditioningCompleted).isTrue()
        assertThat(night.events.map { it.kind }.distinct()).containsExactly(NightEventKind.CONDITIONING_PULSE)
        assertThat(night.events.map { it.pulseIndex }).containsExactly(0, 1, 2, 3).inOrder()
        assertThat(night.events.map { it.levelDb }.distinct()).containsExactly(-32f)
    }

    @Test
    fun withoutConditioning_theNightStartsInTheSilenceGate() {
        val night = start(config(conditioning = false))

        assertThat(night.phase).isEqualTo(NightPhase.SILENCE_GATE)
        assertThat(night.sleepStartElapsed).isEqualTo(t0)
        assertThat(night.pendingCues.none { it.kind == CueKind.CONDITIONING }).isTrue()
        assertThat(night.conditioningCompleted).isFalse()
    }

    @Test
    fun passive_spreadsThreeWindowsAcrossTheRemSpanWithAThreePulseLadder() {
        val night = start()
        val sleep = t0 + 180_000L
        val ghost = night.pendingCues.filter { it.kind == CueKind.GHOST }

        val windowStarts = ghost.filter { it.pulseIndex == 0 }.map { it.atElapsed - sleep }
        assertThat(windowStarts).containsExactly(ms(4.hours + 45.minutes), ms(5.hours + 25.minutes), ms(6.hours + 5.minutes)).inOrder()
        val firstWindow = ghost.filter { it.windowIndex == 0 }
        assertThat(firstWindow.map { it.atElapsed - firstWindow.first().atElapsed }).containsExactly(0L, 90_000L, 180_000L).inOrder()
        assertThat(firstWindow.map { it.levelDb }).containsExactly(-34f, -34f, -34f).inOrder()
        assertThat(ghost).hasSize(9)
        assertThat(night.endsAtElapsed).isEqualTo(ghost.last().atElapsed + ms(30.minutes))
    }

    @Test
    fun passive_honoursWindowAndPulseCounts() {
        val night = start(config(windows = 2, pulses = 1))
        val ghost = night.pendingCues.filter { it.kind == CueKind.GHOST }
        val sleep = night.sleepStartElapsed

        assertThat(ghost.map { it.atElapsed - sleep }).containsExactly(ms(4.hours + 45.minutes), ms(5.hours + 45.minutes)).inOrder()
        assertThat(ghost.map { it.pulseIndex }.distinct()).containsExactly(0)
    }

    @Test
    fun cueLevels_neverExceedFullScale() {
        val night = start(config(floor = -6f, boost = 6f))

        assertThat(night.pendingCues.maxOf { it.levelDb }).isEqualTo(0f)
        assertThat(night.pendingCues.filter { it.kind == CueKind.CONDITIONING }.map { it.levelDb }.distinct()).containsExactly(-2f)
    }

    @Test
    fun passive_fullNightRunsConditioningSilenceGateGhostChimesThenCompletes() {
        val start = start()
        val firstWindow = start.pendingCues.first { it.kind == CueKind.GHOST }.atElapsed

        val (beforeGate, quiet) = runUntil(start, firstWindow - 1L)
        assertThat(beforeGate.phase).isEqualTo(NightPhase.SILENCE_GATE)
        assertThat(quiet.filter { it.kind == CueKind.GHOST }).isEmpty()

        val (atGate, _) = runUntil(beforeGate, firstWindow)
        assertThat(atGate.phase).isEqualTo(NightPhase.REM_WINDOWS)

        val (finished, rung) = runUntil(atGate, Long.MAX_VALUE)
        assertThat(rung.filter { it.kind == CueKind.GHOST }).hasSize(8)
        assertThat(finished.phase).isEqualTo(NightPhase.FINISHED)
        assertThat(finished.outcome).isEqualTo(NightOutcome.COMPLETED)
        assertThat(finished.endedElapsed).isEqualTo(start.endsAtElapsed)
        assertThat(finished.events.count { it.kind == NightEventKind.GHOST_CUE_FIRED }).isEqualTo(9)
        assertThat(LiminalTimeline.nextBoundaryAt(finished)).isNull()
    }

    @Test
    fun voiceMemoTargetsItsUuidEvenWithAnotherBookmarkAtTheSameInstant() {
        val (night, _) = runUntil(start(), t0 + ms(1.hours))
        val at = t0 + ms(1.hours)
        val mark = LiminalTimeline.tap(night, at).runtime.events.last()
        val pair = night.copy(events = listOf(mark.copy(eventUuid = "first"), mark.copy(eventUuid = "second")))
        val linked = LiminalTimeline.attachMemo(pair, at, "clip.m4a", "second")
        assertThat(linked.events.map { it.audioMemo }).containsExactly(null, "clip.m4a").inOrder()
        assertThat(LiminalTimeline.attachMemo(pair, at, "clip.m4a", "missing")).isSameInstanceAs(pair)
    }

    @Test
    fun attachMemo_linksTheBookmarkMadeAtThatMoment_once() {
        val (night, _) = runUntil(start(), t0 + ms(1.hours))
        val bookmarked = LiminalTimeline.tap(night, t0 + ms(1.hours)).runtime
        val other = LiminalTimeline.tap(bookmarked, t0 + ms(2.hours)).runtime

        val linked = LiminalTimeline.attachMemo(other, t0 + ms(1.hours), "night_a.m4a")

        val bookmarks = linked.events.filter { it.kind == NightEventKind.USER_BOOKMARK }
        assertThat(bookmarks.map { it.audioMemo }).containsExactly("night_a.m4a", null).inOrder()
        assertThat(linked.transitionSeq).isEqualTo(other.transitionSeq)
        assertThat(LiminalTimeline.attachMemo(linked, t0 + ms(1.hours), "night_b.m4a")).isEqualTo(linked)
        assertThat(LiminalTimeline.attachMemo(linked, t0 + ms(3.hours), "night_c.m4a")).isEqualTo(linked)
    }

    @Test
    fun bookmark_cancelsTheRestOfTheCurrentWindowOnly() {
        val start = start()
        val firstPulse = start.pendingCues.first { it.kind == CueKind.GHOST }.atElapsed
        val (afterPulse1, _) = runUntil(start, firstPulse)

        val result = LiminalTimeline.tap(afterPulse1, firstPulse + 30_000L)

        assertThat(result.kind).isEqualTo(NightTapKind.BOOKMARKED)
        assertThat(result.cancelledPulses).isEqualTo(2)
        val night = result.runtime
        assertThat(night.pendingCues.filter { it.windowIndex == 0 }).isEmpty()
        assertThat(night.pendingCues.filter { it.windowIndex == 1 }).hasSize(3)
        assertThat(night.pendingCues.filter { it.windowIndex == 2 }).hasSize(3)
        assertThat(night.events.last().kind).isEqualTo(NightEventKind.USER_BOOKMARK)
        assertThat(night.events.last().atElapsed).isEqualTo(firstPulse + 30_000L)
        assertThat(night.pulsesCancelled).isEqualTo(2)
        assertThat(night.transitionSeq).isGreaterThan(afterPulse1.transitionSeq)
    }

    // The phone screen ignores taps while the 3-minute conditioning counts down; so does a wrist tap.
    @Test
    fun aTapDuringConditioning_isIgnored_andChangesNothing() {
        val night = start()

        val duringConditioning = LiminalTimeline.tap(night, t0 + 20_000L)

        assertThat(duringConditioning.kind).isEqualTo(NightTapKind.IGNORED)
        assertThat(duringConditioning.runtime).isEqualTo(night)
    }

    @Test
    fun bookmark_betweenWindows_cancelsNothing() {
        val night = start()
        val (asleep, _) = runUntil(night, t0 + ms(1.hours))
        val between = LiminalTimeline.tap(asleep, t0 + ms(1.hours))
        assertThat(between.cancelledPulses).isEqualTo(0)
        assertThat(between.runtime.events.count { it.kind == NightEventKind.USER_BOOKMARK }).isEqualTo(1)
    }

    @Test
    fun wbtb_wakeBowlCrescendoesThreeTimesOverFortyFiveSeconds() {
        val night = start(config(mode = LiminalMode.WBTB_CANWILD))
        val wake = night.pendingCues.filter { it.kind == CueKind.WAKE }

        assertThat(night.pendingCues.none { it.kind == CueKind.GHOST }).isTrue()
        assertThat(wake.map { it.atElapsed - night.sleepStartElapsed }).containsExactly(ms(5.hours), ms(5.hours) + 22_500L, ms(5.hours) + 45_000L).inOrder()
        assertThat(wake.map { it.levelDb }).containsExactly(-26f, -26f, -26f).inOrder()
        assertThat(night.endsAtElapsed).isNull()

        val (waking, rung) = runUntil(night, wake.first().atElapsed)
        assertThat(waking.phase).isEqualTo(NightPhase.WBTB_WAKE)
        assertThat(rung.last().kind).isEqualTo(CueKind.WAKE)
        assertThat(waking.events.last().kind).isEqualTo(NightEventKind.WBTB_WAKE)
    }

    @Test
    fun wbtb_tapAcknowledgesTheWakeThenBridgeNodAndReboundWindows() {
        val night = start(config(mode = LiminalMode.WBTB_CANWILD))
        val wakeAt = night.pendingCues.first { it.kind == CueKind.WAKE }.atElapsed
        val (waking, _) = runUntil(night, wakeAt + 22_500L)
        val ackAt = wakeAt + 30_000L

        val ack = LiminalTimeline.tap(waking, ackAt)

        assertThat(ack.kind).isEqualTo(NightTapKind.WAKE_ACKNOWLEDGED)
        val bridge = ack.runtime
        assertThat(bridge.phase).isEqualTo(NightPhase.WBTB_BRIDGE)
        assertThat(bridge.wakeAcknowledgedElapsed).isEqualTo(ackAt)
        assertThat(bridge.pendingCues.none { it.kind == CueKind.WAKE }).isTrue()
        assertThat(bridge.events.none { it.kind == NightEventKind.USER_BOOKMARK }).isTrue()
        val nod = bridge.pendingCues.single { it.kind == CueKind.NOD }
        assertThat(nod.atElapsed).isEqualTo(ackAt + ms(8.minutes))
        assertThat(nod.levelDb).isEqualTo(-32f)
        val windowStarts = bridge.pendingCues.filter { it.kind == CueKind.GHOST && it.pulseIndex == 0 }.map { it.atElapsed - nod.atElapsed }
        assertThat(windowStarts).containsExactly(ms(20.minutes), ms(35.minutes), ms(50.minutes)).inOrder()
        assertThat(bridge.endsAtElapsed).isEqualTo(nod.atElapsed + ms(50.minutes) + 180_000L + ms(30.minutes))

        val (rebound, rung) = runUntil(bridge, nod.atElapsed)
        assertThat(rung.single().kind).isEqualTo(CueKind.NOD)
        assertThat(rebound.phase).isEqualTo(NightPhase.REM_WINDOWS)

        val (done, _) = runUntil(rebound, Long.MAX_VALUE)
        assertThat(done.outcome).isEqualTo(NightOutcome.COMPLETED)
        assertThat(done.events.count { it.kind == NightEventKind.GHOST_CUE_FIRED }).isEqualTo(9)
        assertThat(done.events.count { it.kind == NightEventKind.WBTB_WAKE }).isEqualTo(2)
    }

    @Test
    fun wbtb_unacknowledgedWake_fallsBackToPassiveGhostChimesAndNeverRingsOn() {
        val night = start(config(mode = LiminalMode.WBTB_CANWILD))
        val wakeAt = night.pendingCues.first { it.kind == CueKind.WAKE }.atElapsed

        val (fallback, rung) = runUntil(night, wakeAt + 60_000L)

        assertThat(rung.count { it.kind == CueKind.WAKE }).isEqualTo(3)
        assertThat(fallback.phase).isEqualTo(NightPhase.REM_WINDOWS)
        assertThat(fallback.wakeAcknowledgedElapsed).isNull()
        assertThat(fallback.pendingCues.none { it.kind == CueKind.WAKE || it.kind == CueKind.NOD }).isTrue()
        val windowStarts = fallback.pendingCues.filter { it.pulseIndex == 0 }.map { it.atElapsed - wakeAt }
        assertThat(windowStarts).containsExactly(ms(20.minutes), ms(35.minutes), ms(50.minutes)).inOrder()
        assertThat(LiminalTimeline.tap(fallback, wakeAt + 70_000L).kind).isEqualTo(NightTapKind.BOOKMARKED)
    }

    @Test
    fun overdueRecovery_ringsOnlyTheLatestCueStillWithinToleranceAndCountsTheRestMissed() {
        val start = start(config(conditioning = false))
        val firstPulse = start.pendingCues.first().atElapsed

        // Process died: the alarm arrives 100 s late, after pulses 0 and 1 of window 0 were due.
        val late = LiminalTimeline.advanceDue(start, firstPulse + 100_000L)

        assertThat(late.cue?.windowIndex).isEqualTo(0)
        assertThat(late.cue?.pulseIndex).isEqualTo(1)
        assertThat(late.runtime.cuesMissed).isEqualTo(1)
        assertThat(late.runtime.phase).isEqualTo(NightPhase.REM_WINDOWS)
        assertThat(late.runtime.events.count { it.kind == NightEventKind.GHOST_CUE_FIRED }).isEqualTo(1)
        assertThat(late.runtime.transitionSeq).isEqualTo(start.transitionSeq + 1)
        assertThat(LiminalTimeline.nextBoundaryAt(late.runtime)).isEqualTo(firstPulse + 180_000L)
    }

    @Test
    fun overdueRecovery_beyondTolerance_ringsNothing() {
        val start = start(config(conditioning = false))
        val firstPulse = start.pendingCues.first().atElapsed

        val late = LiminalTimeline.advanceDue(start, firstPulse + 300_000L)

        assertThat(late.cue).isNull()
        assertThat(late.runtime.cuesMissed).isEqualTo(3)
        assertThat(late.runtime.pendingCues.first().windowIndex).isEqualTo(1)
    }

    @Test
    fun earlyDelivery_changesNothing() {
        val night = start()

        val early = LiminalTimeline.advanceDue(night, t0 + 10_000L)

        assertThat(early.cue).isNull()
        assertThat(early.runtime).isEqualTo(night)
    }

    @Test
    fun endBeforeTheLastCue_isCancelled_endInTheAfterglowIsCompleted() {
        val night = start()
        val cancelled = LiminalTimeline.end(night, t0 + ms(2.hours))
        assertThat(cancelled.outcome).isEqualTo(NightOutcome.CANCELLED)
        assertThat(cancelled.phase).isEqualTo(NightPhase.FINISHED)
        assertThat(cancelled.pendingCues).isEmpty()
        assertThat(cancelled.endedElapsed).isEqualTo(t0 + ms(2.hours))
        assertThat(LiminalTimeline.tap(cancelled, t0 + ms(3.hours)).kind).isEqualTo(NightTapKind.IGNORED)

        val lastCue = night.pendingCues.last().atElapsed
        val (afterglow, _) = runUntil(night, lastCue + 1_000L)
        assertThat(LiminalTimeline.end(afterglow, lastCue + 60_000L).outcome).isEqualTo(NightOutcome.COMPLETED)
    }

    @Test
    fun interrupted_isRecordedAsSuch() {
        val night = start()
        val interrupted = LiminalTimeline.end(night, t0 + 5.seconds.inWholeMilliseconds, NightOutcome.INTERRUPTED)
        assertThat(interrupted.outcome).isEqualTo(NightOutcome.INTERRUPTED)
    }

    @Test
    fun wallTimeOf_mapsElapsedOntoTheStartWallClock() {
        val night = start()
        assertThat(night.wallTimeOf(t0 + 15_000L)).isEqualTo(wall0 + 15_000L)
    }
}
