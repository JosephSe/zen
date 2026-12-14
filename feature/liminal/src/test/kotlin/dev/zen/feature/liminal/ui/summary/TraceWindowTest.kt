package dev.zen.feature.liminal.ui.summary

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TraceWindowTest {
    @Test
    fun wholeNight_previousAndNext_openEachHalf() {
        val (prevStart, prevEnd) = traceWindow(0, 100, 0, 100, step = -1)
        assertThat(prevStart).isEqualTo(0)
        assertThat(prevEnd).isEqualTo(50)
        val (nextStart, nextEnd) = traceWindow(0, 100, 0, 100, step = 1)
        assertThat(nextStart).isEqualTo(50)
        assertThat(nextEnd).isEqualTo(100)
    }

    @Test
    fun zoomedWindow_pansByHalfItsSpan_andWholeRestores() {
        val (start, end) = traceWindow(0, 100, 50, 100, step = -1)
        assertThat(start).isEqualTo(25)
        assertThat(end).isEqualTo(75)
        val (wholeStart, wholeEnd) = traceWindow(0, 100, 25, 75, step = 0)
        assertThat(wholeStart).isEqualTo(0)
        assertThat(wholeEnd).isEqualTo(100)
    }
}
