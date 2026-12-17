package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The pure side of the L4 stillness gate: when the sensor listens and how a deferral reshapes the night. */
class StillnessGateTimelineTest {
    private val t0 = 1_000_000L
    private val wall0 = 1_700_000_000_000L
    private val profile = AcousticProfile(id = 1L, name = "Pillow", whisperFloorDb = -36f, cueBoostDb = 2f)
    private val gate = ms(4.hours + 45.minutes)
    private val slot = ms(40.minutes)
    private val lead = LiminalTimeline.STILLNESS_LEAD_MS
    private val tenMinutes = ms(10.minutes)

    private fun ms(d: kotlin.time.Duration) = d.inWholeMilliseconds

    private fun start(
        placement: PlacementMode = PlacementMode.MATTRESS_PILLOW,
        mode: LiminalMode = LiminalMode.PASSIVE_TLR,
    ) = LiminalTimeline.start(
        LiminalConfig(mode = mode, profile = profile, ladderPulsesPerWindow = 3, runBedtimeConditioning = false, placementMode = placement),
        t0,
        wall0,
    )

    private fun samples(night: NightRuntime) = night.boundaries.filter { it.kind == NightBoundaryKind.STILLNESS_SAMPLE }.map { it.atElapsed }

    /** Delivers the next alarm on time. */
    private fun step(night: NightRuntime): NightTransition {
        val at = LiminalTimeline.nextBoundaryAt(night) ?: error("no alarm")
        return LiminalTimeline.advanceDue(night, at)
    }

    @Test
    fun mattress_listensOnlySixMinutesBeforeTheFirstWindow() {
        val night = start()

        assertThat(samples(night)).containsExactly(t0 + gate - lead)
        assertThat(night.stillnessSampling).isFalse()
        assertThat(LiminalTimeline.nextBoundaryAt(night)).isEqualTo(t0 + gate - lead)
    }

    @Test
    fun nightstand_neverSamples() {
        val night = start(PlacementMode.NIGHTSTAND)

        assertThat(samples(night)).isEmpty()
        assertThat(LiminalTimeline.nextBoundaryAt(night)).isEqualTo(t0 + gate)
    }

    @Test
    fun sampleBoundary_startsListening_firstPulseStopsIt_andArmsTheNextWindow() {
        val sampling = step(start())
        assertThat(sampling.cue).isNull()
        assertThat(sampling.runtime.stillnessSampling).isTrue()
        assertThat(samples(sampling.runtime)).isEmpty()

        val opened = step(sampling.runtime)
        assertThat(opened.cue?.windowIndex).isEqualTo(0)
        assertThat(opened.runtime.stillnessSampling).isFalse()
        assertThat(samples(opened.runtime)).containsExactly(t0 + gate + slot - lead)
    }

    @Test
    fun onlyTheFirstPulseOfAWindowIsGated() {
        val night = start()
        val window0 = night.pendingCues.filter { it.windowIndex == 0 }

        assertThat(window0.map { LiminalTimeline.isGated(night, it) }).containsExactly(true, false, false).inOrder()
    }

    @Test
    fun defer_slidesThisAndLaterWindowsTenMinutes_logsTheDeferralAndPlaysNothing() {
        val opened = step(step(start()).runtime)
        val before = opened.runtime.pendingCues

        val deferred = LiminalTimeline.defer(opened, 10.minutes)

        assertThat(deferred.cue).isNull()
        val night = deferred.runtime
        assertThat(night.events.map { it.kind }).containsExactly(NightEventKind.GHOST_CUE_DEFERRED)
        val event = night.events.single()
        assertThat(event.atElapsed).isEqualTo(t0 + gate)
        assertThat(event.windowIndex).isEqualTo(0)
        assertThat(event.levelDb).isEqualTo(-34f)
        // Window 0 now opens 10 min later with its whole ladder; windows 1 and 2 slide too.
        assertThat(night.pendingCues.first().atElapsed).isEqualTo(t0 + gate + tenMinutes)
        assertThat(night.pendingCues.first().pulseIndex).isEqualTo(0)
        assertThat(night.pendingCues.drop(1).map { it.atElapsed }).isEqualTo(before.map { it.atElapsed + tenMinutes })
        // The sensor listens again from 6 min before the new time (4 min from now).
        assertThat(night.stillnessSampling).isFalse()
        assertThat(samples(night)).containsExactly(t0 + gate + tenMinutes - lead)
        assertThat(night.transitionSeq).isEqualTo(opened.runtime.transitionSeq)
    }

    @Test
    fun afterThreeDeferrals_theWindowOpensRegardless() {
        var night = start()
        repeat(LiminalTimeline.MAX_DEFERRALS_PER_WINDOW) {
            night = step(night).runtime // sample
            night = LiminalTimeline.defer(step(night)).runtime
        }
        assertThat(LiminalTimeline.deferrals(night, 0)).isEqualTo(3)
        assertThat(night.pendingCues.first().atElapsed).isEqualTo(t0 + gate + 3 * tenMinutes)
        // No more sampling for window 0: the next listening run belongs to window 1.
        assertThat(samples(night)).containsExactly(t0 + gate + slot + 3 * tenMinutes - lead)

        val forced = step(night)
        assertThat(forced.cue?.windowIndex).isEqualTo(0)
        assertThat(LiminalTimeline.defer(forced)).isEqualTo(forced)
        assertThat(forced.runtime.count(NightEventKind.GHOST_CUE_FIRED)).isEqualTo(1)
    }

    @Test
    fun deferringTheLastWindow_pushesTheNightsEndSoItsLadderStillPlays() {
        var night = start()
        val originalEnd = requireNotNull(night.endsAtElapsed)
        // Walk to the last window's sample, then defer its first pulse three times.
        while (LiminalTimeline.deferrals(night, 2) < 3) {
            val transition = step(night)
            night = if (transition.cue?.windowIndex == 2) LiminalTimeline.defer(transition).runtime else transition.runtime
        }

        assertThat(night.endsAtElapsed).isEqualTo(originalEnd + 3 * tenMinutes)
        assertThat(night.boundaries.single { it.kind == NightBoundaryKind.NIGHT_END }.atElapsed).isEqualTo(originalEnd + 3 * tenMinutes)
        var rung = 0
        while (!night.isFinished) {
            val transition = step(night)
            if (transition.cue?.windowIndex == 2) rung++
            night = transition.runtime
        }
        assertThat(rung).isEqualTo(3)
        assertThat(night.outcome).isEqualTo(NightOutcome.COMPLETED)
    }

    @Test
    fun wbtbRebound_samplesBeforeItsFirstWindowAfterTheWakeIsAcknowledged() {
        var night = start(mode = LiminalMode.WBTB_CANWILD)
        assertThat(samples(night)).isEmpty() // nothing to gate until the rebound windows exist
        night = step(night).runtime // wake bowl rings
        val acknowledgedAt = t0 + ms(5.hours) + 5_000L
        night = LiminalTimeline.tap(night, acknowledgedAt).runtime

        val nod = acknowledgedAt + ms(8.minutes)
        assertThat(samples(night)).containsExactly(nod + ms(20.minutes) - lead)
    }

    @Test
    fun aBookmarkJustAsAWindowOpens_stopsListening_andArmsTheNextWindow() {
        val sampling = step(start()).runtime

        // The tap beats the window's own alarm.
        val night = LiminalTimeline.tap(sampling, t0 + gate + 1_000L).runtime

        assertThat(night.pendingCues.none { it.windowIndex == 0 }).isTrue()
        assertThat(night.stillnessSampling).isFalse()
        assertThat(samples(night)).containsExactly(t0 + gate + slot - lead)
        val gateOver = step(night).runtime // the silence gate's own alarm, due as the window opened
        val listening = step(gateOver).runtime
        assertThat(listening.stillnessSampling).isTrue()
        assertThat(step(listening).cue?.windowIndex).isEqualTo(1)
    }

    @Test
    fun aBookmarkAsAWindowOpensBeforeItsSampleWasDelivered_dropsThatSample() {
        val night = LiminalTimeline.tap(start(), t0 + gate).runtime

        assertThat(night.stillnessSampling).isFalse()
        assertThat(samples(night)).containsExactly(t0 + gate + slot - lead)
    }

    @Test
    fun aBookmarkBeforeTheWindow_leavesTheSensorListening() {
        val sampling = step(start()).runtime

        val night = LiminalTimeline.tap(sampling, t0 + gate - 60_000L).runtime

        assertThat(night.stillnessSampling).isTrue()
        assertThat(night.boundaries).isEqualTo(sampling.boundaries)
    }

    @Test
    fun aBookmarkInAnOpenWindow_leavesTheNextWindowsSampleAlone() {
        val opened = step(step(start()).runtime).runtime

        val night = LiminalTimeline.tap(opened, t0 + gate + 30_000L).runtime

        assertThat(night.boundaries).isEqualTo(opened.boundaries)
        assertThat(night.stillnessSampling).isFalse()
    }

    @Test
    fun endingTheNight_stopsSampling() {
        val sampling = step(start()).runtime

        val ended = LiminalTimeline.end(sampling, sampling.startedElapsed + gate - 60_000L)

        assertThat(ended.stillnessSampling).isFalse()
        assertThat(ended.boundaries).isEmpty()
    }
}
