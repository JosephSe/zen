package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.component.ScoreItem
import dev.zen.feature.sequences.data.SequenceTemplates
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SequenceScoreMapperTest {
    @Test
    fun truthfulSummary_neverConvertsCountOrOpenHorizonIntoFabricatedTotalMinutes() {
        val mixed =
            listOf(
                StageSpec.Timed(2.minutes),
                StageSpec.Count(targetCount = 24),
                StageSpec.Rounds(steps = listOf(RoundStep("Vishuddhi", 10.seconds), RoundStep("Nabhi", 30.seconds)), rounds = 3),
                StageSpec.OpenHorizon(minimumDuration = 5.minutes),
            )
        // Timed = 2 min + 2 min (rounds) + 5 min (open minimum) = 9 min timed; Count stays 24 breaths!
        assertThat(truthfulSummaryLabel(mixed)).isEqualTo("9 min timed + 24 breaths + open rest")
    }

    @Test
    fun truthfulSummary_countOnly_showsOnlyBreaths() {
        assertThat(truthfulSummaryLabel(listOf(StageSpec.Count(targetCount = 36)))).isEqualTo("36 breaths")
    }

    @Test
    fun truthfulSummary_openOnly_showsMinimumPlusOpenRest() {
        assertThat(truthfulSummaryLabel(listOf(StageSpec.OpenHorizon(minimumDuration = 10.minutes))))
            .isEqualTo("10 min minimum + open rest")
    }

    @Test
    fun toScoreItems_deepPreview_showsDeltasWithoutMutatingSavedSequenceAndKeepsRepeatUnchanged() {
        val saved =
            SequenceTemplates.kriyaSadhana().copy(
                stages =
                listOf(
                    Stage(StageId(1), "Prepare", StageSpec.Timed(10.minutes), Bell(soundId = "bowl_soft")),
                    Stage(StageId(2), "Spinal breath", StageSpec.Count(targetCount = 24), Bell(soundId = "bowl_soft")),
                    Stage(
                        StageId(3),
                        "Repeat",
                        StageSpec.Rounds(
                            steps = listOf(RoundStep("Vishuddhi", 10.seconds), RoundStep("Nabhi", 30.seconds)),
                            rounds = 3,
                            restBetween = 5.seconds,
                        ),
                        Bell(soundId = "bowl_soft"),
                    ),
                    Stage(StageId(4), "Paravastha", StageSpec.OpenHorizon(minimumDuration = 10.minutes), Bell(soundId = "bowl_soft")),
                ),
            )

        val items = saved.toScoreItems(depth = SadhanaDepth.DEEP, unchangedRepeatNote = "Repeat unchanged at Deep")

        val timed = items[0] as ScoreItem.Timed
        assertThat(timed.previousDurationLabel).isEqualTo("10 min")
        assertThat(timed.durationLabel).isEqualTo("15 min")

        val count = items[1] as ScoreItem.Count
        assertThat(count.previousCountLabel).isEqualTo("24 breaths")
        assertThat(count.countLabel).isEqualTo("48 breaths")

        val repeat = items[2] as ScoreItem.Repeat
        assertThat(repeat.rounds).isEqualTo(3)
        assertThat(repeat.unchangedNote).isEqualTo("Repeat unchanged at Deep")

        val open = items[3] as ScoreItem.OpenHorizon
        assertThat(open.previousMinimumLabel).isEqualTo("min 10 min → open")
        assertThat(open.minimumLabel).isEqualTo("min 15 min → open")

        // Saved sequence remains completely untouched
        assertThat((saved.stages[0].spec as StageSpec.Timed).duration).isEqualTo(10.minutes)
        assertThat((saved.stages[1].spec as StageSpec.Count).targetCount).isEqualTo(24)
    }
}
