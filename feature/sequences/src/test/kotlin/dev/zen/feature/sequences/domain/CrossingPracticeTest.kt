package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.BlindInputEvent
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class CrossingPracticeTest {
    @Test
    fun countCrossingAcceptsOneRealTapAndRejectsADrag() {
        val practice = CrossingPractice(StageSpec.Count(8), StageSpec.Timed(4.minutes), "bowl_soft")
        val dragged = practice.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 100), 100)
        practice.dispatch(BlindInputEvent.PointerMove(0, 40f, 0f, 140), 140)
        val rejected = practice.dispatch(BlindInputEvent.PointerUp(0, 40f, 0f, 180), 180)
        assertThat(dragged || rejected).isFalse()
        assertThat(practice.finished).isFalse()
        practice.dispatch(BlindInputEvent.PointerDown(0, 10f, 10f, 1_000), 1_000)
        val accepted = practice.dispatch(BlindInputEvent.PointerUp(0, 10f, 10f, 1_080), 1_080)
        assertThat(accepted).isTrue()
        assertThat(practice.explanation).isEqualTo("Your tap finished the mala. Nothing else is needed.")
    }

    @Test
    fun timedCrossingEndsTwoSecondsInWithoutASavedBead() {
        val practice = CrossingPractice(StageSpec.Timed(10.minutes), StageSpec.Count(12), "chime_wood")
        assertThat(practice.tick(1_000)).isFalse()
        assertThat(practice.tick(2_000)).isTrue()
        assertThat(practice.explanation).contains("timed stage")
    }
}
