package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecallStatusTest {
    @Test
    fun parse_unknownTextStaysUnknown() {
        assertThat(RecallStatus.parse(null)).isEqualTo(RecallStatus.UNKNOWN)
        assertThat(RecallStatus.parse("LATER")).isEqualTo(RecallStatus.LATER)
        assertThat(RecallStatus.parse("COMPLETE")).isEqualTo(RecallStatus.COMPLETE)
        assertThat(RecallStatus.parse("DONE")).isEqualTo(RecallStatus.UNKNOWN)
    }

    @Test
    fun journalSurface_hidesTheChartUntilSaveLaterOrAnExplicitRequest() {
        assertThat(journalSurface(RecallStatus.UNKNOWN, evidenceRequested = false)).isEqualTo(JournalSurface.RECALL)
        assertThat(journalSurface(RecallStatus.UNKNOWN, evidenceRequested = true)).isEqualTo(JournalSurface.TRACE)
        assertThat(journalSurface(RecallStatus.LATER, evidenceRequested = false)).isEqualTo(JournalSurface.TRACE)
        assertThat(journalSurface(RecallStatus.COMPLETE, evidenceRequested = false)).isEqualTo(JournalSurface.TRACE)
    }
}
