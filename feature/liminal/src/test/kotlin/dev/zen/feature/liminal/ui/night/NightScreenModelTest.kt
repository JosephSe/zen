package dev.zen.feature.liminal.ui.night

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightPhase
import org.junit.Test

class NightScreenModelTest {
    private val t0 = 1_000_000L
    private val wall0 = 1_700_000_000_000L
    private val config = LiminalConfig(profile = AcousticProfile(id = 1L, name = "p"))

    @Test
    fun conditioning_countsDownToLightsOutAndCountsPulses() {
        val start = LiminalTimeline.start(config, t0, wall0)
        val atStart = NightScreenModel.from(start, t0)
        assertThat(atStart.phase).isEqualTo(NightPhase.CONDITIONING)
        assertThat(atStart.conditioningRemainingMs).isEqualTo(180_000L)
        assertThat(atStart.conditioningProgress).isEqualTo(0f)
        assertThat(atStart.conditioningPulseCount).isEqualTo(4)

        val afterTwo = LiminalTimeline.advanceDue(LiminalTimeline.advanceDue(start, t0 + 15_000L).runtime, t0 + 60_000L).runtime
        val model = NightScreenModel.from(afterTwo, t0 + 90_000L)
        assertThat(model.conditioningPulsesPlayed).isEqualTo(2)
        assertThat(model.conditioningRemainingMs).isEqualTo(90_000L)
        assertThat(model.conditioningProgress).isEqualTo(0.5f)
    }

    @Test
    fun afterLightsOut_showsTheNextGhostChimeAndBookmarks() {
        val start = LiminalTimeline.start(config.copy(runBedtimeConditioning = false), t0, wall0)
        val bookmarked = LiminalTimeline.tap(start, t0 + 1_000L).runtime
        val model = NightScreenModel.from(bookmarked, t0 + 2_000L)
        assertThat(model.phase).isEqualTo(NightPhase.SILENCE_GATE)
        assertThat(model.conditioningRemainingMs).isEqualTo(0L)
        assertThat(model.bookmarks).isEqualTo(1)
        assertThat(model.nextCueWall).isEqualTo(wall0 + config.silenceGate.inWholeMilliseconds)
        assertThat(model.isFinished).isFalse()
    }
}
