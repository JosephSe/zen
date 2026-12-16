package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.wrist.AccelSample
import dev.zen.core.wrist.QuietMotion
import dev.zen.feature.liminal.session.NightRuntimeCodec
import dev.zen.feature.liminal.testing.AccelTraces
import dev.zen.feature.liminal.ui.night.validContact
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class ReturnAnchorReducerTest {
    private val plan = LiminalConfig(
        mode = LiminalMode.WBTB_CANWILD,
        profile = AcousticProfile(1, "Test"),
        runBedtimeConditioning = false,
        returnPolicy = ReturnAnchorPolicy(observe = true),
        placementMode = PlacementMode.NIGHTSTAND,
    )
    private val wake = plan.wbtbWakeAt.inWholeMilliseconds
    private val end = wake + 8.minutes.inWholeMilliseconds

    private fun bridge(config: LiminalConfig = plan): NightRuntime {
        val rt = LiminalTimeline.start(config, 0L, 42L)
        return LiminalTimeline.tap(LiminalTimeline.advanceDue(rt, wake).runtime, wake).runtime
    }

    private fun quiet(samples: List<AccelSample>, wrist: Boolean = false) = QuietMotion(0, wrist).apply { samples.forEach(::add) }.evaluate(180_000)

    @Test
    fun movementMissingGapsResetAndPartnerImpulseFailClosed() {
        val still = AccelTraces.stationary(0, 180_000)
        assertThat(quiet(still)).isNotNull()
        assertThat(quiet(emptyList())).isNull()
        val batched = QuietMotion(0)
        still.forEach { batched.add(it, arrival = it.atElapsed / 10_000L * 10_000L) }
        assertThat(batched.evaluate(180_000)).isNull()
        assertThat(quiet(AccelTraces.tossAndTurn(0, 180_000, 100_000))).isNull()
        assertThat(quiet(still.filterNot { it.atElapsed in 55_000..61_000 })).isNull()
        assertThat(quiet(still.filterIndexed { i, _ -> i % 5 != 0 })).isNull()
        assertThat(quiet(still + still)).isNull()
        val impulse = still.mapIndexed { i, sample -> if (i == 600) sample.copy(x = 1.9f) else sample }
        assertThat(quiet(impulse)).isNull()
        assertThat(quiet(impulse, wrist = true)).isNotNull()
    }

    @Test
    fun defaultSilentDeadlineAndExplicitFallbackAreDifferent() {
        val observation = LiminalTimeline.advanceDue(bridge(), end)
        assertThat(observation.cue).isNull()
        val rt = observation.runtime
        assertThat(rt.phase).isEqualTo(NightPhase.OBSERVING_RETURN)
        assertThat(rt.pendingCues).isEmpty()
        assertThat(rt.boundaries.single().atElapsed).isEqualTo(end + 900_000)
        val unknown = LiminalTimeline.advanceDue(rt, end + 900_000).runtime
        assertThat(unknown.anchor?.quality).isEqualTo(EvidenceQuality.UNKNOWN)
        assertThat(unknown.pendingCues).isEmpty()
        val optIn = plan.copy(returnPolicy = plan.returnPolicy.copy(fallbackToPreset = true, nod = true))
        val nod = LiminalTimeline.advanceDue(bridge(optIn), end)
        assertThat(nod.cue?.kind).isEqualTo(CueKind.NOD)
        val fallback = LiminalTimeline.advanceDue(nod.runtime, end + 900_000).runtime
        assertThat(fallback.anchor?.decision).isEqualTo(AnchorDecision.PRESET_FALLBACK)
        assertThat(fallback.pendingCues.first().atElapsed).isEqualTo(end + 1_200_000)
    }

    @Test
    fun releaseIsManualOnlyAndCannotRenewBudgetOrDeadline() {
        assertThat(validContact(1999)).isFalse()
        assertThat(validContact(2000)).isTrue()
        assertThat(validContact(90_000)).isFalse()
        val touch = LiminalTimeline.returnInput(bridge(), wake + 4000, ReturnAction.RECORD)
        assertThat(touch.anchor?.quality).isEqualTo(EvidenceQuality.TOUCH_ONLY)
        assertThat(touch.anchor?.chosen).isNull()
        assertThat(touch.anchor?.deadline).isEqualTo(end + 900_000)
        val manual = LiminalTimeline.returnInput(touch, wake + 5000, ReturnAction.MANUAL_TIMER)
        assertThat(manual.pendingCues.first().atElapsed).isEqualTo(wake + 5000 + 1_200_000)
        assertThat(manual.anchor?.quality).isEqualTo(EvidenceQuality.TOUCH_ONLY)
        assertThat(LiminalTimeline.tap(manual, end + 1).runtime.pendingCues).isEmpty()
    }

    @Test
    fun upperEndpointSurvivesCodecAndInputAfterFirstOutputDoesNotMoveIt() {
        val active = LiminalTimeline.advanceDue(bridge(plan.copy(placementMode = PlacementMode.MATTRESS_PILLOW)), end).runtime
        val reserved = active.copy(anchor = ReturnAnchorReducer.reserve(active.anchor!!, end))
        val evidence = QuietEvidence(end + 60_000, end + 180_000, wrist = false, settling = false)
        val locked = LiminalTimeline.finishObservation(reserved, evidence, evidence.end)
        assertThat(NightRuntimeCodec.decode(NightRuntimeCodec.encode(locked))).isEqualTo(locked)
        assertThat(locked.pendingCues.filter { it.pulseIndex == 0 }.map { it.atElapsed }).isEqualTo(listOf(20, 35, 50).map { evidence.end + it * 60_000 })
        val fired = LiminalTimeline.advanceDue(locked, locked.pendingCues.first().atElapsed)
        assertThat(fired.cue?.kind).isEqualTo(CueKind.GHOST)
        assertThat(LiminalTimeline.tap(fired.runtime, fired.cue!!.atElapsed + 1).runtime.anchor).isEqualTo(locked.anchor)
    }
}
