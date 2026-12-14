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

    @Test
    fun panKeepsTheSpanAndFollowsARightwardFingerTowardEarlierTime() {
        val (fullStart, fullEnd) = panWindow(0, 100, 0, 100, dxFraction = 0.4f)
        assertThat(fullStart).isEqualTo(0)
        assertThat(fullEnd).isEqualTo(100)
        val (earlier, earlierEnd) = panWindow(0, 100, 20, 60, dxFraction = 0.5f)
        assertThat(earlier).isEqualTo(0)
        assertThat(earlierEnd).isEqualTo(40)
        val (later, laterEnd) = panWindow(0, 100, 20, 60, dxFraction = -0.5f)
        assertThat(later).isEqualTo(40)
        assertThat(laterEnd).isEqualTo(80)
    }

    @Test
    fun nextAtTheRightEdgeDoesNotShrinkTheWindow() {
        val (start, end) = traceWindow(0, 100, 50, 100, step = 1)
        assertThat(end - start).isEqualTo(50)
        assertThat(start).isEqualTo(50)
        assertThat(end).isEqualTo(100)
    }
}
