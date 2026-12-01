package dev.zen.core.designsystem.component

import android.media.AudioManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VolumeKeysTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // Calibrating an alarm profile, the keys moved the ringer, so the measured step never changed.
    @Test
    fun whileShown_theVolumeKeysSetTheProfilesStream_andLetGoAfterwards() {
        var output by mutableStateOf<AudioOutput?>(AudioOutput.ALARM)
        var shown by mutableStateOf(true)
        val activity = composeTestRule.activity
        val before = activity.volumeControlStream
        composeTestRule.setContent { if (shown) VolumeKeysAdjust(output) }

        assertThat(activity.volumeControlStream).isEqualTo(AudioManager.STREAM_ALARM)

        output = AudioOutput.MEDIA
        composeTestRule.waitForIdle()
        assertThat(activity.volumeControlStream).isEqualTo(AudioManager.STREAM_MUSIC)

        shown = false
        composeTestRule.waitForIdle()
        assertThat(activity.volumeControlStream).isEqualTo(before)
    }
}
