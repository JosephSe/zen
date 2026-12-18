package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.BellCatalog
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class SessionAfterglowTest {
    @Test
    fun completedReceiptWaitsForAcousticZeroAndAnEarlyDoneReleasesIt() {
        val sequence = sequence(timed(5.seconds)).copy(finalBell = Bell(BellCatalog.GONG_TEMPLE))
        val plan = sequence.toSessionPlan(tailResonance = true)
        val started = SessionTimeline.start(plan, 0L, 0L).runtime
        val atEnd = SessionTimeline.advanceDueTransitions(started, 5_000L).runtime
        assertThat(atEnd.cursor).isInstanceOf(RuntimeCursor.Tail::class.java)
        assertThat(atEnd.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat((atEnd.cursor as RuntimeCursor.Tail).untilElapsed).isEqualTo(5_000L + 16_000L + BellCatalog.TAIL_SILENCE_MS)
        val early = SessionTimeline.end(atEnd, 6_000L)
        assertThat(early.runtime.cursor).isEqualTo(RuntimeCursor.Finished)
        assertThat(early.bell).isNull()
        val restored = SessionTimeline.advanceDueTransitions(atEnd, atEnd.cursor.let { (it as RuntimeCursor.Tail).untilElapsed })
        assertThat(restored.runtime.cursor).isEqualTo(RuntimeCursor.Finished)
    }

    private fun timed(duration: kotlin.time.Duration) = StageSpec.Timed(duration)

    private fun sequence(vararg specs: StageSpec) = MeditationSequence(
        id = SequenceId(1),
        name = "Sit",
        stages = specs.mapIndexed { index, spec -> Stage(StageId(index + 1L), "Stage", spec, Bell(BellCatalog.BOWL_SOFT)) },
        prepDuration = kotlin.time.Duration.ZERO,
        startBell = null,
        finalBell = Bell(BellCatalog.GONG_TEMPLE),
        sortOrder = 0,
        createdAt = java.time.Instant.EPOCH,
        updatedAt = java.time.Instant.EPOCH,
    )
}
