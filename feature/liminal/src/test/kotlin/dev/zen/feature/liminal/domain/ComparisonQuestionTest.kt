package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.testing.NightFixtures
import org.junit.Test

class ComparisonQuestionTest {
    @Test
    fun experienceRateUsesCompletedRecallAndShowsTheExclusions() {
        val withSit = night(id = 1, status = RecallStatus.COMPLETE, notes = "a doorway", bookmarks = 1)
        val blank = night(id = 2, status = RecallStatus.COMPLETE, notes = "", bookmarks = 0)
        val later = night(id = 3, status = RecallStatus.LATER, notes = "draft", bookmarks = 0)
        val unknown = night(id = 4, status = RecallStatus.UNKNOWN, notes = "", bookmarks = 0)
        val noSit = night(id = 5, status = RecallStatus.COMPLETE, notes = "", bookmarks = 1, startedShiftMin = 0)
        val sits =
            listOf(
                PracticeSit(withSit.startedWall - 2 * NightFixtures.MIN * 60, withSit.startedWall - NightFixtures.MIN * 60, 20 * 60, 0),
                PracticeSit(blank.startedWall - 2 * NightFixtures.MIN * 60, blank.startedWall - NightFixtures.MIN * 60, 20 * 60, 0),
            )

        val report = ComparisonQuestions.recollections(listOf(withSit, blank, later, unknown, noSit), sits)

        assertThat(report.withEveningSit).isEqualTo(CountFraction(numerator = 1, denominator = 2))
        assertThat(report.withoutEveningSit).isEqualTo(CountFraction(numerator = 1, denominator = 1))
        assertThat(report.recallNotCompleted).isEqualTo(2)
        assertThat(report.excludedFromExperienceRate).isEqualTo(2)
        assertThat(report.noRecollectionReported).isEqualTo(1)
        assertThat(report.noBookmark).isEqualTo(3)
        assertThat(report.rem).isNull()
        assertThat(report.periodStartWall).isEqualTo(noSit.startedWall)
        assertThat(report.periodEndWall).isEqualTo(listOf(withSit, blank, later, unknown, noSit).maxOf { it.endedWall })
    }

    @Test
    fun protocolFilterChangesTheDenominatorWithoutRanking() {
        val passive = night(1, RecallStatus.COMPLETE, notes = "yes", mode = LiminalMode.PASSIVE_TLR)
        val wbtb = night(2, RecallStatus.COMPLETE, notes = "", bookmarks = 0, mode = LiminalMode.WBTB_CANWILD)
        val report =
            ComparisonQuestions.recollections(
                listOf(passive, wbtb),
                sits = emptyList(),
                protocol = LiminalMode.PASSIVE_TLR,
            )

        assertThat(report.withoutEveningSit).isEqualTo(CountFraction(1, 1))
        assertThat(report.protocolMix.keys).containsExactly(LiminalMode.PASSIVE_TLR)
        assertThat(report.noRecollectionReported).isEqualTo(0)
    }

    @Test
    fun remOverlapExcludesSkipsUncertaintyAndUnknownStages() {
        val start = NightFixtures.WALL0
        val emitted = NightFixtures.chime(10)
        val duplicate = emitted.copy()
        val outside = NightFixtures.chime(80)
        val deferred = NightLogEvent(NightEventKind.GHOST_CUE_DEFERRED, start + 15 * NightFixtures.MIN)
        val night =
            NightFixtures.record(
                id = 7,
                events = listOf(emitted, duplicate, outside, deferred),
            ).copy(cuesFired = 4, cuesDeferred = 2, recallStatus = RecallStatus.COMPLETE, notes = "x")
        val bands =
            listOf(
                SleepBand(start, start + 30 * NightFixtures.MIN, SleepBandKind.REM),
                SleepBand(start + 30 * NightFixtures.MIN, start + 40 * NightFixtures.MIN, SleepBandKind.UNKNOWN),
                SleepBand(start + 50 * NightFixtures.MIN, start + 70 * NightFixtures.MIN, SleepBandKind.LIGHT),
            )

        val report =
            ComparisonQuestions.recollections(
                listOf(night),
                sits = emptyList(),
                sleepByNightId = mapOf(night.id to bands),
                sleepRead = true,
            )
        val rem = report.rem ?: error("overlap")

        assertThat(rem.inRem).isEqualTo(1)
        assertThat(rem.knownStage).isEqualTo(1)
        assertThat(rem.unknownStage).isEqualTo(1)
        assertThat(rem.skipped).isEqualTo(1)
        assertThat(rem.uncertainDelivery).isEqualTo(3)
        assertThat(rem.fullyCoveredFollowUp).isEqualTo(1)
        assertThat(rem.awakeLabelWithin3Min).isEqualTo(0)
    }

    @Test
    fun awakeLabelCountsOnlyAFullyCoveredFollowUp() {
        val start = NightFixtures.WALL0
        val cue = NightFixtures.chime(10)
        val night = NightFixtures.record(id = 3, events = listOf(cue)).copy(recallStatus = RecallStatus.COMPLETE)
        val covered =
            listOf(
                SleepBand(cue.atWall, cue.atWall + 2 * NightFixtures.MIN, SleepBandKind.REM),
                SleepBand(cue.atWall + 2 * NightFixtures.MIN, cue.atWall + 4 * NightFixtures.MIN, SleepBandKind.AWAKE),
            )
        val gapped =
            listOf(
                SleepBand(cue.atWall, cue.atWall + NightFixtures.MIN, SleepBandKind.REM),
            )

        val withAwake =
            ComparisonQuestions.recollections(
                listOf(night),
                emptyList(),
                sleepByNightId = mapOf(night.id to covered),
                sleepRead = true,
            ).rem ?: error("awake")
        val missing =
            ComparisonQuestions.recollections(
                listOf(night),
                emptyList(),
                sleepByNightId = mapOf(night.id to gapped),
                sleepRead = true,
            ).rem ?: error("gap")

        assertThat(withAwake.fullyCoveredFollowUp).isEqualTo(1)
        assertThat(withAwake.awakeLabelWithin3Min).isEqualTo(1)
        assertThat(withAwake.inRem).isEqualTo(1)
        assertThat(missing.fullyCoveredFollowUp).isEqualTo(0)
        assertThat(missing.awakeLabelWithin3Min).isEqualTo(0)
    }

    @Test
    fun unknownBandDoesNotCountAsACoveredFollowUp() {
        val cue = NightFixtures.chime(10)
        val night = NightFixtures.record(id = 11, events = listOf(cue)).copy(recallStatus = RecallStatus.COMPLETE, cuesFired = 1)
        val bands = listOf(SleepBand(cue.atWall, cue.atWall + 4 * NightFixtures.MIN, SleepBandKind.UNKNOWN))
        val rem =
            ComparisonQuestions.recollections(
                listOf(night),
                emptyList(),
                sleepByNightId = mapOf(night.id to bands),
                sleepRead = true,
            ).rem ?: error("unknown")
        assertThat(rem.fullyCoveredFollowUp).isEqualTo(0)
        assertThat(rem.awakeLabelWithin3Min).isEqualTo(0)
        assertThat(rem.unknownStage).isEqualTo(1)
    }

    private fun night(
        id: Long,
        status: RecallStatus,
        notes: String = "",
        bookmarks: Int = 0,
        startedShiftMin: Long = id * 24 * 60,
        mode: LiminalMode = LiminalMode.PASSIVE_TLR,
    ): NightRecord {
        val started = NightFixtures.WALL0 + startedShiftMin * NightFixtures.MIN
        val events = List(bookmarks) { NightFixtures.bookmark(10).copy(atWall = started + 10 * NightFixtures.MIN) }
        return NightFixtures.record(id = id, startedWall = started, events = events, mode = mode).copy(
            notes = notes,
            bookmarksCount = bookmarks,
            recallStatus = status,
        )
    }
}
