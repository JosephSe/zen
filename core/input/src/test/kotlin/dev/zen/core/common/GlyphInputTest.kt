package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GlyphInputTest {
    private fun stroke(
        x: Float,
        y: Float,
        ms: Long = 200,
        watch: Boolean = false,
        mode: BlindInputMode = BlindInputMode.NIGHT_ACTIVE,
        interior: Boolean = true,
        enabled: Boolean = true,
    ): Pair<BlindInputAction, PhenomenonTag?> {
        val reducer = BlindInputReducer(mode, glyphsEnabled = enabled, wrist = watch)
        reducer.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 0, interior))
        val action = reducer.dispatch(BlindInputEvent.PointerUp(0, x, y, ms))
        return action to reducer.releasedTag
    }

    @Test
    fun displacementAxisAndTimingAreInclusiveOnlyWithinTheField() {
        for ((watch, min, max) in listOf(Triple(false, 24f, 96f), Triple(true, 14f, 44f))) {
            assertThat(stroke(-min, 0f, 80, watch).second).isEqualTo(PhenomenonTag.VIBRATIONS)
            assertThat(stroke(max, 0f, 450, watch).second).isEqualTo(PhenomenonTag.OBE_EXIT)
            assertThat(stroke(0f, -min, 200, watch).second).isEqualTo(PhenomenonTag.LUCID_DREAM)
            assertThat(stroke(0f, max, 200, watch).second).isEqualTo(PhenomenonTag.FALSE_AWAKENING)
            for (distance in listOf(min - 0.01f, max + 0.01f)) assertThat(stroke(distance, 0f, 200, watch).first).isEqualTo(BlindInputAction.NONE)
            for (duration in listOf(79L, 451L)) assertThat(stroke(min, 0f, duration, watch).second).isNull()
            assertThat(stroke(34f, 20f, 200, watch).second).isEqualTo(PhenomenonTag.OBE_EXIT)
            assertThat(stroke(33.99f, 20f, 200, watch).second).isNull()
        }
        assertThat(stroke(40f, 0f, interior = false).first).isEqualTo(BlindInputAction.NONE)
        assertThat(stroke(0f, 0f, interior = false).first).isEqualTo(BlindInputAction.NIGHT_BOOKMARK)
        assertThat(stroke(40f, 0f, enabled = false).first).isEqualTo(BlindInputAction.NONE)
        assertThat(stroke(40f, 0f, mode = BlindInputMode.NIGHT_WBTB_WAKE)).isEqualTo(BlindInputAction.NIGHT_WAKE_ACK to null)
        for (mode in listOf(BlindInputMode.COUNT_SIT, BlindInputMode.NIGHT_CONDITIONING, BlindInputMode.OTHER_SIT)) {
            assertThat(stroke(40f, 0f, mode = mode).first).isEqualTo(BlindInputAction.NONE)
        }
    }

    @Test
    fun deadBandsNeverGuessStillness() {
        assertThat(stroke(11.99f, 0f, 220)).isEqualTo(BlindInputAction.NIGHT_BOOKMARK to null)
        for (ms in listOf(221L, 299L, 551L, 899L)) assertThat(stroke(0f, 0f, ms).first).isEqualTo(BlindInputAction.NONE)
        for (ms in listOf(300L, 550L)) assertThat(stroke(11.99f, 0f, ms).second).isEqualTo(PhenomenonTag.VOID_OR_STILLNESS)
        assertThat(stroke(12f, 0f, 400).first).isEqualTo(BlindInputAction.NONE)
    }

    @Test
    fun reversalCancellationVoiceAndRevealCannotLeakAGlyph() {
        val reducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE, voiceEnabled = true, glyphsEnabled = true)
        fun down() = reducer.dispatch(BlindInputEvent.PointerDown(1, 0f, 0f, 0))
        fun up() = reducer.dispatch(BlindInputEvent.PointerUp(1, 35f, 0f, 450))
        down()
        reducer.dispatch(BlindInputEvent.PointerMove(1, -35f, 0f, 100))
        assertThat(up()).isEqualTo(BlindInputAction.NONE)
        down()
        reducer.dispatch(BlindInputEvent.PointerCancel(10))
        assertThat(up()).isEqualTo(BlindInputAction.NONE)
        down()
        reducer.dispatch(BlindInputEvent.PointerDown(2, 0f, 0f, 10))
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(410))).isEqualTo(BlindInputAction.START_MEMO)
        assertThat(reducer.dispatch(BlindInputEvent.PointerDown(3, 0f, 0f, 420))).isEqualTo(BlindInputAction.STOP_MEMO)
        reducer.dispatch(BlindInputEvent.PointerUp(3, 0f, 0f, 430))
        reducer.dispatch(BlindInputEvent.PointerUp(2, 0f, 0f, 440))
        assertThat(up()).isEqualTo(BlindInputAction.NONE)
        down()
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(900))).isEqualTo(BlindInputAction.REVEAL_CONTROLS)
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(1, 0f, 0f, 920))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.releasedTag).isNull()
    }

    @Test
    fun silentMotifsKeepTheirTimingAndAmplitude() {
        assertThat(PhenomenonTag.entries.map { tag -> tag.motif().sumOf { it.durationMs } }).containsExactly(114L, 128L, 116L, 168L, 260L).inOrder()
        assertThat(PhenomenonTag.VIBRATIONS.motif().map { it.amplitude }).containsExactly(56, 0, 56, 0, 56).inOrder()
        assertThat(PhenomenonTag.VOID_OR_STILLNESS.motif().last().amplitude).isEqualTo(0)
    }
}
