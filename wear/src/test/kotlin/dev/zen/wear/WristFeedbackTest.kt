package dev.zen.wear

import com.google.common.truth.Truth.assertThat
import dev.zen.core.wrist.WristTapResult
import org.junit.Test

class WristFeedbackTest {
    @Test
    fun ghostTap_isFeatherLight_andGrowsWithTheLadder() {
        val scales = (0..2).map { WristFeedback.ghostTap(it).single().scale }

        assertThat(scales).isInStrictOrder()
        assertThat(scales.first()).isAtMost(0.3f)
        assertThat(scales.last()).isAtMost(0.6f)
        assertThat(WristFeedback.ghostTap(7)).isEqualTo(WristFeedback.ghostTap(2))
        assertThat(WristFeedback.ghostTap(0).single().fallbackMs).isEqualTo(60L)
    }

    @Test
    fun tapAnswers_tickOnceForABookmarkOrBead_twiceForMilestones_andNotAtAllWhenIgnored() {
        assertThat(WristFeedback.tapAnswer(WristTapResult.BOOKMARKED)).hasSize(1)
        assertThat(WristFeedback.tapAnswer(WristTapResult.BEAD)).hasSize(1)
        assertThat(WristFeedback.tapAnswer(WristTapResult.MILESTONE)).hasSize(2)
        assertThat(WristFeedback.tapAnswer(WristTapResult.IGNORED)).isEmpty()
        assertThat(WristFeedback.label(WristTapResult.IGNORED)).isEqualTo("Nothing running on the phone")
        assertThat(WristFeedback.label(null)).isNull()
    }
}
