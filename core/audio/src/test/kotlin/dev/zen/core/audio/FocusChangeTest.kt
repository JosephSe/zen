package dev.zen.core.audio

import android.media.AudioManager
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FocusChangeTest {
    @Test
    fun callsAndTakeoversAreReported() {
        assertThat(focusChangeOf(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)).isEqualTo(FocusChange.LOST_FOR_NOW)
        assertThat(focusChangeOf(AudioManager.AUDIOFOCUS_LOSS)).isEqualTo(FocusChange.LOST)
        assertThat(focusChangeOf(AudioManager.AUDIOFOCUS_GAIN)).isEqualTo(FocusChange.REGAINED)
    }

    @Test
    fun duckingIsLeftToThePlatform() {
        assertThat(focusChangeOf(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)).isNull()
    }
}
