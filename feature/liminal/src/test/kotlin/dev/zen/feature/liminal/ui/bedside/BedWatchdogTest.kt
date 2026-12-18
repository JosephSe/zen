package dev.zen.feature.liminal.ui.bedside

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BedWatchdogTest {
    @Test
    fun missingFirstSampleAndStoppedStreamBothExpire() = runTest {
        var last = currentTime
        awaitBedStall({ currentTime }, { last })
        assertThat(currentTime).isEqualTo(1_000L)
        last = currentTime
        val watchdog = launch { awaitBedStall({ currentTime }, { last }) }
        advanceTimeBy(800)
        last = currentTime
        advanceTimeBy(999)
        assertThat(watchdog.isActive).isTrue()
        advanceTimeBy(1)
        runCurrent()
        assertThat(watchdog.isCompleted).isTrue()
    }
}
