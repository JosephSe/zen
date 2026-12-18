package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MalaWhisperInputTest {
    @Test
    fun liftAfterTheWhisperCountsNothingAndKeepsTheScreenClosed() {
        val reducer = BlindInputReducer(BlindInputMode.COUNT_SIT, whisperEnabled = true)
        assertThat(reducer.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 0L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(520L))).isEqualTo(BlindInputAction.WHISPER)
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(0, 0f, 0f, 800L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.state.revealed).isFalse()
    }

    @Test
    fun shieldDropsTouchesAndKeepsVolumeDown() {
        val reducer = BlindInputReducer(BlindInputMode.COUNT_SIT)
        reducer.setShielded(true)
        assertThat(reducer.dispatch(BlindInputEvent.PointerDown(0, 1f, 1f, 10L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(0, 1f, 1f, 40L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.dispatch(BlindInputEvent.VolumeDown(0, 50L))).isEqualTo(BlindInputAction.COUNT_TAP)
        reducer.setShielded(false)
        assertThat(reducer.dispatch(BlindInputEvent.PointerDown(0, 1f, 1f, 100L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(0, 1f, 1f, 140L))).isEqualTo(BlindInputAction.COUNT_TAP)
    }
}
