package dev.zen.wear

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WristArmingTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var wallMs = 1_700_000_000_000L
    private var elapsedMs = 100_000L
    private var boots = 5

    private fun arming() = WristArming(
        context = app,
        nowWall = { wallMs },
        nowElapsed = { elapsedMs },
        bootCount = { boots },
    )

    @After
    fun tearDown() {
        arming().clear()
    }

    @Test
    fun sameBoot_wallClockJumpsDoNotShiftRemainingTime() {
        val a = arming()
        val duration = 12 * 60 * 60_000L
        a.armFor(duration)

        // Wall clock jumps forward past the nominal 12 h window and then backward by 6 h.
        wallMs += duration + 60_000L
        assertThat(a.remainingMs()).isEqualTo(duration)
        wallMs -= 2 * duration
        assertThat(a.remainingMs()).isEqualTo(duration)

        // Monotonic elapsed time still counts it down cleanly.
        elapsedMs += 60 * 60_000L
        assertThat(a.remainingMs()).isEqualTo(duration - 60 * 60_000L)
        elapsedMs += duration
        assertThat(a.remainingMs()).isEqualTo(0L)
    }

    @Test
    fun acrossReboot_fallsBackToWallClock_andClampsBackwardJumpsToArmedDuration() {
        val a = arming()
        val duration = 8 * 60 * 60_000L
        a.armFor(duration)

        boots++
        wallMs -= 24 * 60 * 60_000L
        assertThat(a.remainingMs()).isEqualTo(duration)

        wallMs += 25 * 60 * 60_000L
        assertThat(a.remainingMs()).isEqualTo(7 * 60 * 60_000L)
    }

    @Test
    fun nonPositiveDurationOrClear_leavesZeroRemaining() {
        val a = arming()
        a.armFor(-1L)
        assertThat(a.remainingMs()).isEqualTo(0L)

        a.armFor(60_000L)
        assertThat(a.remainingMs()).isEqualTo(60_000L)
        a.clear()
        assertThat(a.remainingMs()).isEqualTo(0L)
    }
}
