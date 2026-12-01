package dev.zen.core.designsystem.component

import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * During a navigation transition the incoming screen starts its window effects before the outgoing
 * one has left; the outgoing screen's clean-up must not undo the incoming screen's request.
 */
@RunWith(AndroidJUnit4::class)
class WindowEffectsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var outgoing by mutableStateOf(true)
    private var incoming by mutableStateOf(false)

    private fun handOver() {
        incoming = true
        composeTestRule.waitForIdle()
        outgoing = false
        composeTestRule.waitForIdle()
    }

    @Test
    fun keepScreenOn_survivesTheOutgoingScreenLeaving_andEndsWithTheLastScreen() {
        lateinit var view: View
        composeTestRule.setContent {
            view = LocalView.current
            if (outgoing) KeepScreenOnEffect(true)
            if (incoming) KeepScreenOnEffect(true)
        }
        handOver()
        assertThat(view.keepScreenOn).isTrue()

        incoming = false
        composeTestRule.waitForIdle()
        assertThat(view.keepScreenOn).isFalse()
    }

    @Test
    fun aDimmedScreen_staysDimWhenTheScreenBeforeItLeaves_andTheWindowGetsItsOwnBrightnessBackAfter() {
        composeTestRule.setContent {
            if (outgoing) ScreenBrightnessEffect(dimmed = true)
            if (incoming) ScreenBrightnessEffect(dimmed = true)
        }
        handOver()
        assertThat(brightness()).isEqualTo(0.01f)

        incoming = false
        composeTestRule.waitForIdle()
        assertThat(brightness()).isEqualTo(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
    }

    @Test
    fun theNewestBrightnessRequestWins_andTheOneBeforeItReturnsWhenItGoes() {
        var undimmed by mutableStateOf(false)
        composeTestRule.setContent {
            ScreenBrightnessEffect(dimmed = true)
            if (undimmed) ScreenBrightnessEffect(dimmed = false)
        }
        assertThat(brightness()).isEqualTo(0.01f)

        undimmed = true
        composeTestRule.waitForIdle()
        assertThat(brightness()).isEqualTo(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)

        undimmed = false
        composeTestRule.waitForIdle()
        assertThat(brightness()).isEqualTo(0.01f)
    }

    @Test
    fun immersive_isWantedWhileAnyScreenAsksForIt() {
        val requests = WindowRequests()
        val a = Any()
        val b = Any()
        requests.setImmersive(a, true)
        requests.setImmersive(b, true)
        requests.setImmersive(a, false)
        assertThat(requests.immersive).isTrue()
        requests.setImmersive(b, false)
        assertThat(requests.immersive).isFalse()
    }

    private fun brightness(): Float = composeTestRule.activity.window.attributes.screenBrightness
}
