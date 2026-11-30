package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.sequences.data.SequenceTemplates
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SequenceRulesAndSummaryTest {
    @Test
    fun summary_allTimed_isExact() {
        val summary = summarize(listOf(StageSpec.Timed(5.minutes), StageSpec.Timed(10.minutes), StageSpec.Timed(5.minutes)))

        assertThat(summary.label()).isEqualTo("20 min")
        assertThat(summary.isEstimate).isFalse()
        assertThat(summary.endsOpen).isFalse()
    }

    @Test
    fun summary_countEstimatesThirtySecondsPerStep() {
        val summary = summarize(listOf(StageSpec.Timed(10.minutes), StageSpec.Count(targetCount = 24)))

        assertThat(summary.total).isEqualTo(22.minutes)
        assertThat(summary.label()).isEqualTo("~22 min")
    }

    @Test
    fun summary_kriyaTemplate_isEstimateEndingOpen() {
        assertThat(SequenceTemplates.kriyaSadhana().summary().label()).isEqualTo("~46 min + Open")
    }

    @Test
    fun summary_formatsSecondsAndHours() {
        assertThat(summarize(listOf(StageSpec.Timed(45.seconds))).label()).isEqualTo("45 s")
        assertThat(summarize(listOf(StageSpec.Timed(90.minutes))).label()).isEqualTo("1 h 30 min")
        assertThat(summarize(listOf(StageSpec.Timed(2.hours))).label()).isEqualTo("2 h")
        assertThat(summarize(listOf(StageSpec.Timed(65.seconds))).label()).isEqualTo("1 min 5 s")
    }

    @Test
    fun formatClock_padsMinutesAndSeconds() {
        assertThat(formatClock(5.minutes)).isEqualTo("5:00")
        assertThat(formatClock(45.seconds)).isEqualTo("0:45")
        assertThat(formatClock(1.hours + 2.minutes + 3.seconds)).isEqualTo("1:02:03")
    }

    @Test
    fun sanitize_clampsEveryLimit() {
        assertThat(StageSpec.Timed(1.seconds).sanitized()).isEqualTo(StageSpec.Timed(5.seconds))
        assertThat(StageSpec.Timed(5.hours).sanitized()).isEqualTo(StageSpec.Timed(4.hours))
        assertThat(StageSpec.Timed(90.seconds + 400.milliseconds).sanitized()).isEqualTo(StageSpec.Timed(90.seconds))
        assertThat(StageSpec.Count(targetCount = 500, milestoneEvery = 12, minIntervalMs = 100).sanitized())
            .isEqualTo(StageSpec.Count(targetCount = 216, milestoneEvery = 12, minIntervalMs = 500))
        assertThat(StageSpec.Count(targetCount = 0, milestoneEvery = 12, minIntervalMs = 20_000).sanitized())
            .isEqualTo(StageSpec.Count(targetCount = 1, milestoneEvery = 1, minIntervalMs = 10_000))
        assertThat(Bell(soundId = "", strikes = 9).sanitized()).isEqualTo(Bell(soundId = "bowl_soft", strikes = 3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sanitize_rejectsEmptySequence() {
        SequenceTemplates.quickCalm().copy(stages = emptyList()).sanitized()
    }

    @Test
    fun convertTo_carriesDurationsWhereMeaningful() {
        assertThat(StageSpec.Timed(12.minutes).convertTo(StageKind.OPEN_HORIZON))
            .isEqualTo(StageSpec.OpenHorizon(minimumDuration = 12.minutes))
        assertThat(StageSpec.OpenHorizon(minimumDuration = 7.minutes).convertTo(StageKind.TIMED))
            .isEqualTo(StageSpec.Timed(7.minutes))
        assertThat(StageSpec.OpenHorizon(minimumDuration = Duration.ZERO).convertTo(StageKind.TIMED))
            .isEqualTo(StageSpec.Timed(SequenceRules.DEFAULT_STAGE_DURATION))
        assertThat(StageSpec.Timed(3.minutes).convertTo(StageKind.COUNT)).isEqualTo(StageSpec.Count(targetCount = 24))
        val same = StageSpec.Count(targetCount = 3)
        assertThat(same.convertTo(StageKind.COUNT)).isSameInstanceAs(same)
    }

    @Test
    fun templates_areAlreadyValid() {
        SequenceTemplates.all().forEach { template ->
            assertThat(template.sanitized()).isEqualTo(template)
            assertThat(template.id.isNew).isTrue()
        }
    }

    @Test
    fun kriyaTemplate_jyotiStageIsEarsSealedAndEndsOpen() {
        val kriya = SequenceTemplates.kriyaSadhana()

        assertThat(kriya.stages.map { it.spec.kind }).containsExactly(
            StageKind.TIMED,
            StageKind.COUNT,
            StageKind.TIMED,
            StageKind.COUNT,
            StageKind.TIMED,
            StageKind.OPEN_HORIZON,
        ).inOrder()
        assertThat(kriya.stages[4].endBell.earsSealed).isTrue()
        assertThat(kriya.usesFinalBellForStage(5)).isFalse()
    }
}
