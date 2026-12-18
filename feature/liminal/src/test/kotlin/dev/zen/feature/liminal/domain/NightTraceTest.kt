package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.testing.NightFixtures
import org.junit.Test
import java.time.Instant

class NightTraceTest {
    @Test
    fun crossMidnightNightKeepsThePrecedingSitAndTheBookmark() {
        val start = Instant.parse("2026-12-13T22:00:00Z").toEpochMilli()
        val bookmarkAt = start + 150 * NightFixtures.MIN
        val night =
            NightFixtures.record(
                startedWall = start,
                events = listOf(NightLogEvent(NightEventKind.USER_BOOKMARK, bookmarkAt, audioMemo = "memo.m4a")),
            )
        val sitEnd = start - 60 * NightFixtures.MIN
        val trace =
            NightTraceBuilder.build(
                night,
                sits = listOf(PracticeSit(sitEnd - 20 * NightFixtures.MIN, sitEnd, meditatedSeconds = 20 * 60, breaths = 0)),
            )

        assertThat(night.endedWall).isGreaterThan(Instant.parse("2026-12-14T00:00:00Z").toEpochMilli())
        assertThat(bookmarkAt).isGreaterThan(Instant.parse("2026-12-14T00:00:00Z").toEpochMilli())
        assertThat(trace.windowStart).isEqualTo(sitEnd - 20 * NightFixtures.MIN)
        assertThat(trace.practice.single().minutes).isEqualTo(20)
        assertThat(trace.recalls.single().hasMemo).isTrue()
        assertThat(trace.facts.filterIsInstance<TraceFact.Recall>()).hasSize(1)
        assertThat(trace.sleepRead).isFalse()
        assertThat(trace.sleepBands).isEmpty()
        assertThat(trace.facts.filterIsInstance<TraceFact.Gap>()).isEmpty()
    }

    @Test
    fun deniedSleepReadDoesNotInventAHypnogram() {
        val night = NightFixtures.record(events = listOf(NightFixtures.chime(300), NightFixtures.bookmark(304)))
        val unread = NightTraceBuilder.build(night, sits = emptyList(), sleepRead = false)
        val emptyRead = NightTraceBuilder.build(night, sits = emptyList(), sleepIntervals = emptyList(), sleepRead = true)

        assertThat(unread.sleepBands).isEmpty()
        assertThat(unread.facts.filterIsInstance<TraceFact.Gap>()).isEmpty()
        assertThat(emptyRead.sleepRead).isTrue()
        assertThat(emptyRead.sleepBands).isEmpty()
        assertThat(emptyRead.facts.filterIsInstance<TraceFact.Gap>()).isNotEmpty()
        assertThat(emptyRead.facts.filterIsInstance<TraceFact.Sleep>()).isEmpty()
    }

    @Test
    fun unknownSleepIsNotALightBandAndDeferredCuesAreSkipped() {
        val start = NightFixtures.WALL0
        val night =
            NightFixtures.record(
                events =
                listOf(
                    NightFixtures.chime(10),
                    NightLogEvent(NightEventKind.GHOST_CUE_DEFERRED, start + 20 * NightFixtures.MIN),
                ),
            ).copy(cuesFired = 2, cuesDeferred = 1)
        val trace =
            NightTraceBuilder.build(
                night,
                sits = emptyList(),
                sleepIntervals =
                listOf(
                    SleepStageInterval(start, start + 30 * NightFixtures.MIN, SleepStage.SLEEPING),
                    SleepStageInterval(start + 40 * NightFixtures.MIN, start + 60 * NightFixtures.MIN, SleepStage.LIGHT),
                ),
                sleepRead = true,
            )

        assertThat(trace.sleepBands.map { it.kind }).containsExactly(SleepBandKind.UNKNOWN, SleepBandKind.LIGHT).inOrder()
        assertThat(trace.outputs.map { it.kind }).containsExactly(OutputKind.EMITTED, OutputKind.DEFERRED).inOrder()
        assertThat(trace.uncertainOutputs).isEqualTo(1)
        assertThat(trace.facts.filterIsInstance<TraceFact.Gap>()).isNotEmpty()
    }

    @Test
    fun removingAMemoKeepsTheBookmarkFact() {
        val withMemo = NightFixtures.bookmark(10).copy(audioMemo = "a.m4a")
        val kept = NightTraceBuilder.build(NightFixtures.record(events = listOf(withMemo.copy(audioMemo = null))), emptyList())
        assertThat(kept.recalls.single().hasMemo).isFalse()
        assertThat(kept.facts.filterIsInstance<TraceFact.Recall>()).hasSize(1)
    }

    @Test
    fun nearestFactStaysInsideTheSlop() {
        val start = 0L
        val end = 1_000L
        val facts =
            listOf(
                TraceFact.Output(100, OutputKind.EMITTED, "a"),
                TraceFact.Recall(900, hasMemo = false),
            )
        assertThat(nearestFactIndex(facts, tapXPx = 900f, widthPx = 1_000f, start, end, slopPx = 24f)).isEqualTo(1)
        assertThat(nearestFactIndex(facts, tapXPx = 500f, widthPx = 1_000f, start, end, slopPx = 24f)).isNull()
    }
}
