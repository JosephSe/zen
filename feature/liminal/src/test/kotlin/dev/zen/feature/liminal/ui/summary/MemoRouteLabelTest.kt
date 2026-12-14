package dev.zen.feature.liminal.ui.summary

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MemoRouteLabelTest {
    @Test
    fun namesTheRouteAndTheMediaStep() {
        assertThat(memoRouteLabel(MemoRoute(listOf("Pixel speaker"), 4, 15)))
            .isEqualTo("Playback: Pixel speaker. Media, step 4 of 15.")
    }

    @Test
    fun saysWhenTheRouteWasNotReported() {
        assertThat(memoRouteLabel(MemoRoute(emptyList(), null, null)))
            .isEqualTo("Playback: not reported. Media.")
    }
}
