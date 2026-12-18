package dev.zen.core.designsystem.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MonochordFoldTest {
    @Test
    fun bookendKeepsTheEndsAndFoldsTheMiddle() {
        assertThat(staveOrder(3, expanded = false)).containsExactly(0, 1, 2).inOrder()
        assertThat(staveOrder(6, expanded = false)).containsExactly(0, 1, -1, 5).inOrder()
        assertThat(staveOrder(6, expanded = true)).containsExactly(0, 1, 2, 3, 4, 5).inOrder()
    }
}
