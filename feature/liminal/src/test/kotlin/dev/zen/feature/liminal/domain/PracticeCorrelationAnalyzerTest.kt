package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.testing.NightFixtures.MIN
import dev.zen.feature.liminal.testing.NightFixtures.WALL0
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import org.junit.Test

class PracticeCorrelationAnalyzerTest {
    private val day = 24 * 60 * MIN

    /** A sit that ended [endedMinBefore] minutes before the night of [nightIndex] days ago started. */
    private fun sit(nightIndex: Int, endedMinBefore: Long, minutes: Int = 30, breaths: Int = 0): PracticeSit {
        val ended = WALL0 - nightIndex * day - endedMinBefore * MIN
        return PracticeSit(startedWall = ended - minutes * MIN, endedWall = ended, meditatedSeconds = minutes * 60, breaths = breaths)
    }

    private fun night(index: Int, tags: Set<NightTag> = emptySet(), events: List<NightLogEvent> = emptyList()): NightRecord {
        val shift = index * day
        return record(id = index + 1L, startedWall = WALL0 - shift, events = events.map { it.copy(atWall = it.atWall - shift) }).copy(tags = tags)
    }

    @Test
    fun sitsBefore_pairsSitsEndedWithinTheEightHoursBeforeTheNight() {
        val n = night(0)
        val evening = sit(0, endedMinBefore = 60)
        val edge = sit(0, endedMinBefore = 480)
        val morning = sit(0, endedMinBefore = 481)
        val tooShort = sit(0, endedMinBefore = 30, minutes = 4)
        val afterStart = PracticeSit(WALL0 + MIN, WALL0 + 20 * MIN, 19 * 60, 0)
        assertThat(PracticeCorrelationAnalyzer.sitsBefore(n, listOf(evening, edge, morning, tooShort, afterStart)))
            .containsExactly(evening, edge)
    }

    @Test
    fun analyze_splitsOutcomeRatesByEveningSadhana() {
        val nights =
            listOf(
                night(0, setOf(NightTag.OBE_EXIT, NightTag.VIBRATIONS), listOf(bookmark(300))),
                night(1, setOf(NightTag.VIBRATIONS)),
                night(2, setOf(NightTag.SLEPT_THROUGH)),
                night(3, setOf(NightTag.LUCID_DREAM), listOf(bookmark(320), bookmark(330))),
                night(4),
            )
        val sits = listOf(sit(0, 90), sit(1, 120), sit(2, 200))
        val insights = PracticeCorrelationAnalyzer.analyze(nights, sits)

        with(insights.withSadhana) {
            assertThat(this.nights).isEqualTo(3)
            assertThat(breakthrough).isEqualTo(2)
            assertThat(obeExit).isEqualTo(1)
            assertThat(vibrations).isEqualTo(2)
            assertThat(lucid).isEqualTo(0)
            assertThat(bookmarkedNights).isEqualTo(1)
            assertThat(bookmarks).isEqualTo(1)
            assertThat(rate(breakthrough)).isWithin(0.01f).of(66.67f)
        }
        with(insights.withoutSadhana) {
            assertThat(this.nights).isEqualTo(2)
            assertThat(breakthrough).isEqualTo(1)
            assertThat(lucid).isEqualTo(1)
            assertThat(bookmarkedNights).isEqualTo(1)
            assertThat(bookmarks).isEqualTo(2)
        }
    }

    @Test
    fun analyze_obeNightsReportTheMedianSitLengthAndBreathCount() {
        val nights =
            listOf(
                night(0, setOf(NightTag.OBE_EXIT)),
                night(1, setOf(NightTag.OBE_EXIT)),
                night(2, setOf(NightTag.OBE_EXIT)),
                night(3, setOf(NightTag.VIBRATIONS)),
                // An OBE night without a sit adds nothing to the medians.
                night(4, setOf(NightTag.OBE_EXIT)),
            )
        val sits =
            listOf(
                sit(0, 60, minutes = 40, breaths = 108),
                // Two sits before one night add up.
                sit(1, 60, minutes = 20, breaths = 0),
                sit(1, 200, minutes = 25, breaths = 54),
                sit(2, 90, minutes = 30, breaths = 0),
                sit(3, 60, minutes = 90, breaths = 400),
            )
        val insights = PracticeCorrelationAnalyzer.analyze(nights, sits)
        // Sit minutes on OBE nights: 40, 45, 30 -> 40.
        assertThat(insights.obeMedianSitMinutes).isEqualTo(40)
        // Breath counts on OBE nights, only where counted: 108, 54 -> 81.
        assertThat(insights.obeMedianBreaths).isEqualTo(81)
    }

    @Test
    fun analyze_withoutObeNightsHasNoMedians() {
        val insights = PracticeCorrelationAnalyzer.analyze(listOf(night(0, setOf(NightTag.VIBRATIONS))), listOf(sit(0, 60)))
        assertThat(insights.obeMedianSitMinutes).isNull()
        assertThat(insights.obeMedianBreaths).isNull()
    }

    @Test
    fun analyze_sweetSpotsGiveTheTypicalOffsetAfterLightsOutAndLevel() {
        // The fixture night conditions, so lights-out is 3 min after the start.
        val nights =
            listOf(
                night(0, events = listOf(chime(323, -34f), bookmark(325))),
                night(1, events = listOf(chime(303, -31f), bookmark(306))),
                night(2, events = listOf(chime(343, -28f), bookmark(350))),
                night(3, events = listOf(chime(300, -20f))),
            )
        val insights = PracticeCorrelationAnalyzer.analyze(nights, emptyList())
        assertThat(insights.sweetSpots).isEqualTo(3)
        // Offsets 320, 300, 340 min -> 320 min = +5 h 20 m.
        assertThat(insights.sweetSpotOffsetMs).isEqualTo(320 * MIN)
        assertThat(insights.sweetSpotLevelDb).isEqualTo(-31f)
    }

    @Test
    fun analyze_noNightsIsEmpty() {
        val insights = PracticeCorrelationAnalyzer.analyze(emptyList(), emptyList())
        assertThat(insights.withSadhana.nights).isEqualTo(0)
        assertThat(insights.withSadhana.rate(0)).isNull()
        assertThat(insights.sweetSpotOffsetMs).isNull()
        assertThat(insights.sweetSpotLevelDb).isNull()
    }

    @Test
    fun median_averagesTheMiddlePair() {
        assertThat(PracticeCorrelationAnalyzer.median(listOf(1L, 4L, 2L, 10L))).isEqualTo(3L)
        assertThat(PracticeCorrelationAnalyzer.median(emptyList())).isNull()
    }
}
