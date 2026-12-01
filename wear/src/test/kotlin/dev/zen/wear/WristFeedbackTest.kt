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

    // A practice is running but did not take the tap: the watch must not claim the phone is idle.
    @Test
    fun aTapThePhoneDidNotTake_isSilent_andLabelledTruthfully() {
        assertThat(WristFeedback.tapAnswer(WristTapResult.CONDITIONING)).isEmpty()
        assertThat(WristFeedback.tapAnswer(WristTapResult.NOT_COUNTED)).isEmpty()
        assertThat(WristFeedback.label(WristTapResult.CONDITIONING)).isEqualTo("Conditioning, not bookmarked")
        assertThat(WristFeedback.label(WristTapResult.NOT_COUNTED)).isEqualTo("Not counted now")
    }
}
