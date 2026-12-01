package dev.zen.feature.liminal.session

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.wrist.WristTapResult
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.testing.FakeLiminalController
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.hours

class LiminalWristTapHandlerTest {
    private val clock = FakeClock()
    private val controller = FakeLiminalController(clock)
    private val handler = LiminalWristTapHandler(controller)

    @Test
    fun withNoNight_theTapIsLeftForOtherPractices() = runTest {
        assertThat(handler.onWristTap()).isNull()
        assertThat(controller.taps).isEqualTo(0)
    }

    @Test
    fun duringTheNight_aWristTapBookmarksLikeThePhoneScreen() = runTest {
        controller.start(LiminalConfig(profile = AcousticProfile(id = 1L, name = "Pillow"), runBedtimeConditioning = false))
        clock.advanceBy(5.hours)

        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.BOOKMARKED)
        assertThat(controller.taps).isEqualTo(1)
    }
}
