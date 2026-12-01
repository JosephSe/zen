package dev.zen.feature.liminal.session

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.wrist.WristTapResult
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightEventKind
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

    // A tap can be what wakes a phone whose process was killed: the night is still on disk.
    @Test
    fun afterAColdStart_aWristTapRestoresTheNightFirst_andIsNotDropped() = runTest {
        controller.savedNight = LiminalConfig(profile = AcousticProfile(id = 1L, name = "Pillow"), runBedtimeConditioning = false)

        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.BOOKMARKED)
        assertThat(controller.restores).isEqualTo(1)
        assertThat(controller.taps).isEqualTo(1)
    }

    @Test
    fun whileConditioning_aWristTapSaysSo_andLogsNoBookmark() = runTest {
        controller.start(LiminalConfig(profile = AcousticProfile(id = 1L, name = "Pillow"), runBedtimeConditioning = true))

        // Not IGNORED: that tells the watch nothing is running on the phone.
        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.CONDITIONING)
        assertThat(controller.night.value?.runtime?.events.orEmpty().map { it.kind }).doesNotContain(NightEventKind.USER_BOOKMARK)
    }

    @Test
    fun duringTheNight_aWristTapBookmarksLikeThePhoneScreen() = runTest {
        controller.start(LiminalConfig(profile = AcousticProfile(id = 1L, name = "Pillow"), runBedtimeConditioning = false))
        clock.advanceBy(5.hours)

        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.BOOKMARKED)
        assertThat(controller.taps).isEqualTo(1)
        // The watch ticks; the phone on the nightstand does not.
        assertThat(controller.tapsFeltOnPhone).containsExactly(false)
    }
}
