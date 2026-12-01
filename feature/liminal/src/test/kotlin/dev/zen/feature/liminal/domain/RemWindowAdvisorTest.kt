package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.testing.NightFixtures.MIN
import dev.zen.feature.liminal.testing.NightFixtures.WALL0
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import org.junit.Test

class RemWindowAdvisorTest {
    private fun stage(fromMin: Long, toMin: Long, stage: SleepStage) = SleepStageInterval(WALL0 + fromMin * MIN, WALL0 + toMin * MIN, stage)

    private fun at(min: Long) = WALL0 + min * MIN

    @Test
    fun hitRate_countsChimesInsideRemThatDidNotWakeTheSleeper() {
        val stages =
            listOf(
                stage(0, 280, SleepStage.LIGHT),
                stage(280, 310, SleepStage.REM),
                stage(310, 340, SleepStage.LIGHT),
                stage(340, 370, SleepStage.REM),
                stage(370, 372, SleepStage.AWAKE),
                stage(372, 420, SleepStage.LIGHT),
            )
        // 290: REM, nothing awake after -> hit. 320: light -> miss. 368: REM but awake at 370 (2 min later) -> miss.
        val rate = RemWindowAdvisor.remHitRate(listOf(at(290), at(320), at(368)), stages)
        assertThat(rate).isEqualTo(RemHitRate(hits = 1, cues = 3))
        assertThat(rate.pct).isWithin(0.01f).of(33.33f)
    }

    @Test
    fun hitRate_anAwakeningMoreThanThreeMinutesLaterIsStillAHit() {
        val stages = listOf(stage(280, 310, SleepStage.REM), stage(310, 312, SleepStage.AWAKE))
        assertThat(RemWindowAdvisor.remHitRate(listOf(at(306)), stages)).isEqualTo(RemHitRate(1, 1))
        assertThat(RemWindowAdvisor.remHitRate(listOf(at(307)), stages)).isEqualTo(RemHitRate(0, 1))
    }

    @Test
    fun hitRate_chimesOutsideTheRecordedSleepAreNotCounted() {
        val stages = listOf(stage(0, 300, SleepStage.LIGHT), stage(300, 330, SleepStage.REM))
        val rate = RemWindowAdvisor.remHitRate(listOf(at(310), at(400)), stages)
        assertThat(rate).isEqualTo(RemHitRate(1, 1))
    }

    @Test
    fun hitRate_withoutStagesOrChimesHasNoPercentage() {
        assertThat(RemWindowAdvisor.remHitRate(listOf(at(10)), emptyList()).pct).isNull()
        assertThat(RemWindowAdvisor.remHitRate(emptyList(), listOf(stage(0, 10, SleepStage.REM))).pct).isNull()
    }

    @Test
    fun lateRemOnset_isTheFirstRealRemBlockFromThreeAndAHalfHours() {
        val stages =
            listOf(
                // Early REM (before 3.5 h) is ignored.
                stage(90, 110, SleepStage.REM),
                // A 3-min fragment is too short to count.
                stage(215, 218, SleepStage.REM),
                stage(218, 290, SleepStage.LIGHT),
                stage(290, 300, SleepStage.REM),
            )
        assertThat(RemWindowAdvisor.lateRemOnsetMs(lightsOutWall = WALL0, stages)).isEqualTo(290 * MIN)
    }

    @Test
    fun lateRemOnset_mergesFragmentsSeparatedByShortGaps() {
        val stages =
            listOf(
                stage(250, 253, SleepStage.REM),
                stage(253, 254, SleepStage.AWAKE),
                stage(254, 257, SleepStage.REM),
            )
        // 3 + 3 minutes of REM with a 1-min gap: one 7-min block from 250.
        assertThat(RemWindowAdvisor.lateRemOnsetMs(WALL0, stages)).isEqualTo(250 * MIN)
    }

    @Test
    fun lateRemOnset_isNullWithoutLateRem() {
        assertThat(RemWindowAdvisor.lateRemOnsetMs(WALL0, listOf(stage(90, 120, SleepStage.REM)))).isNull()
        assertThat(RemWindowAdvisor.lateRemOnsetMs(WALL0, listOf(stage(460, 480, SleepStage.REM)))).isNull()
    }

    @Test
    fun advice_needsFiveNightsWithLateRem() {
        val four = (0 until 4).map { RemNight(lightsOutWall = WALL0, stages = listOf(stage(295, 320, SleepStage.REM))) }
        assertThat(RemWindowAdvisor.advise(four)).isNull()
        val noRem = RemNight(WALL0, listOf(stage(0, 400, SleepStage.LIGHT)))
        assertThat(RemWindowAdvisor.advise(four + noRem)).isNull()
    }

    @Test
    fun advice_isTheMedianOnsetPlusALeadIn_roundedToFiveMinutes() {
        val onsets = listOf(280L, 291L, 295L, 300L, 330L)
        val nights = onsets.map { onset -> RemNight(WALL0, listOf(stage(onset, onset + 20, SleepStage.REM))) }
        val advice = checkNotNull(RemWindowAdvisor.advise(nights))
        assertThat(advice.nights).isEqualTo(5)
        assertThat(advice.medianOnsetMs).isEqualTo(295 * MIN)
        // 295 + 5 min lead-in = 300 min = 5 h.
        assertThat(advice.silenceGateMs).isEqualTo(300 * MIN)
    }

    @Test
    fun advice_isClampedToTheSupportedGateRange() {
        val late = (0 until 5).map { RemNight(WALL0, listOf(stage(445, 450, SleepStage.REM))) }
        assertThat(RemWindowAdvisor.advise(late)?.silenceGateMs).isEqualTo(RemWindowAdvisor.MAX_GATE_MS)
    }

    @Test
    fun nightHelpers_pickTheNightsStagesAndScoreOnlyItsGhostChimes() {
        val wake = NightLogEvent(NightEventKind.WBTB_WAKE, at(300), -26f)
        val night = record(events = listOf(chime(300), chime(330), wake))
        val stages =
            listOf(
                // The evening before: outside the window.
                stage(-600, -500, SleepStage.REM),
                stage(280, 320, SleepStage.REM),
                stage(320, 360, SleepStage.LIGHT),
                // After the night ended (7 h) but within late REM (lights-out + 7.5 h).
                stage(430, 440, SleepStage.REM),
            )
        val own = RemWindowAdvisor.stagesFor(night, stages)
        assertThat(own).containsExactlyElementsIn(stages.drop(1)).inOrder()
        assertThat(RemWindowAdvisor.hitRate(night, own)).isEqualTo(RemHitRate(1, 2))
    }
}
