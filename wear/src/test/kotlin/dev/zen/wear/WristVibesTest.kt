package dev.zen.wear

import android.app.Application
import android.media.AudioAttributes
import android.os.VibrationAttributes
import android.os.Vibrator
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Bedtime mode and Do Not Disturb mute unlabelled vibrations; the wrist ones must be alarms. */
@RunWith(AndroidJUnit4::class)
class WristVibesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun onWearOs4AndLater_vibrationsAreAlarms() {
        val vibrator = app.getSystemService(VibratorManager::class.java).defaultVibrator
        shadowOf(vibrator).setHasVibrator(true)

        WristVibes(app).play(WristFeedback.ghostTap(0))

        val attributes = shadowOf(vibrator).vibrationAttributesFromLastVibration as VibrationAttributes
        assertThat(attributes.usage).isEqualTo(VibrationAttributes.USAGE_ALARM)
    }

    /** Pixel Watch 1st gen shipped on Wear OS 3.5 (API 30). */
    @Test
    @Config(sdk = [30])
    fun onWearOs3_vibrationsAreAlarms() {
        @Suppress("DEPRECATION")
        val vibrator = app.getSystemService(Vibrator::class.java)
        shadowOf(vibrator).setHasVibrator(true)

        WristVibes(app).play(WristFeedback.ghostTap(0))

        assertThat(shadowOf(vibrator).audioAttributesFromLastVibration?.usage).isEqualTo(AudioAttributes.USAGE_ALARM)
    }

    @Test
    fun featherCues_refusedWithoutLowTickOrAmplitudeControl_andPlayedWithAmplitudeControl() {
        val vibrator = app.getSystemService(VibratorManager::class.java).defaultVibrator
        shadowOf(vibrator).setHasVibrator(true)
        shadowOf(vibrator).setHasAmplitudeControl(false)

        val vibes = WristVibes(app)
        assertThat(vibes.supportsFeatherCues()).isFalse()
        assertThat(vibes.playFeather(WristFeedback.ghostTap(0))).isFalse()
        assertThat(shadowOf(vibrator).isVibrating).isFalse()

        shadowOf(vibrator).setHasAmplitudeControl(true)
        assertThat(vibes.supportsFeatherCues()).isTrue()
        assertThat(vibes.playFeather(WristFeedback.ghostTap(0))).isTrue()
    }
}
