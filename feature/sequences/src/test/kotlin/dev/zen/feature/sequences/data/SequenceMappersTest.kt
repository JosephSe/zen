package dev.zen.feature.sequences.data

import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.entity.BellColumns
import dev.zen.core.database.entity.StageEntity
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import org.junit.Test

class SequenceMappersTest {
    private val bell = BellColumns(sound = "bowl_soft")

    // Only Repeat stages were sanitized on load; a malformed Count row reached the editor and the sit as stored.
    @Test
    fun aLoadedCountStage_isSanitizedLikeAnEditedOne() {
        val row = StageEntity(sequenceId = 1L, position = 0, specType = StageKind.COUNT.name, targetCount = 0, milestoneEvery = 99, minIntervalMs = 1L, bell = bell)

        val spec = row.toDomain().spec as StageSpec.Count

        assertThat(spec.targetCount).isEqualTo(SequenceRules.COUNT_MIN)
        assertThat(spec.milestoneEvery).isAtMost(spec.targetCount)
        assertThat(spec.minIntervalMs).isEqualTo(SequenceRules.MIN_INTERVAL_MS_MIN)
    }

    @Test
    fun aLoadedTimedStage_isSanitizedToo() {
        val row = StageEntity(sequenceId = 1L, position = 0, specType = StageKind.TIMED.name, durationSeconds = 0, bell = bell)

        assertThat((row.toDomain().spec as StageSpec.Timed).duration).isEqualTo(SequenceRules.TIMED_MIN)
    }
}
