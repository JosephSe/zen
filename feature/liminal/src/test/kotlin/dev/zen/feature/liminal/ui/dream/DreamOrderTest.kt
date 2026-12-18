package dev.zen.feature.liminal.ui.dream

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DreamOrderTest {
    @Test
    fun identicalTimestampsStillSwap() {
        val ids = listOf(4L, 9L)
        assertThat(moveSlip(ids, 1, earlier = true)).containsExactly(9L, 4L).inOrder()
        assertThat(moveSlip(ids, 0, earlier = true)).containsExactly(4L, 9L).inOrder()
    }
}
