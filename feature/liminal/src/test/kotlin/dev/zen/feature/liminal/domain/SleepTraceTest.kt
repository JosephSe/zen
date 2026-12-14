package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SleepTraceTest {
    @Test
    fun genericSleepIsUnknownAndGapsStayEmpty() {
        val assembled =
            SleepTraceAssembler.assemble(
                listOf(
                    interval(0, 50, SleepStage.SLEEPING),
                    interval(80, 100, SleepStage.LIGHT),
                    interval(100, 140, SleepStage.UNKNOWN),
                ),
                windowStart = 0,
                windowEnd = 200,
            )

        assertThat(assembled.needsChoice).isFalse()
        assertThat(assembled.bands.map { it.kind }).containsExactly(
            SleepBandKind.UNKNOWN,
            SleepBandKind.LIGHT,
            SleepBandKind.UNKNOWN,
        ).inOrder()
        assertThat(assembled.bands[1].startWall).isEqualTo(80L)
        assertThat(assembled.bands.none { it.kind == SleepBandKind.LIGHT && it.startWall == 0L }).isTrue()
    }

    @Test
    fun overlappingProvidersAreNotSplicedUntilOneOriginIsChosen() {
        val fitbit = interval(0, 100, SleepStage.REM, origin = "fitbit", record = "1")
        val pixel = interval(50, 150, SleepStage.DEEP, origin = "pixel", record = "2")

        val unresolved = SleepTraceAssembler.assemble(listOf(fitbit, pixel), 0, 200, preferredOriginId = null)
        assertThat(unresolved.needsChoice).isTrue()
        assertThat(unresolved.bands).isEmpty()
        assertThat(unresolved.origins).containsExactly("fitbit", "pixel")

        val chosen = SleepTraceAssembler.assemble(listOf(fitbit, pixel), 0, 200, preferredOriginId = "fitbit")
        assertThat(chosen.needsChoice).isFalse()
        assertThat(chosen.selectedOriginId).isEqualTo("fitbit")
        assertThat(chosen.bands.map { it.kind }).containsExactly(SleepBandKind.REM)
    }

    @Test
    fun newerCopyOfARecordReplacesTheOlderOne() {
        val older =
            listOf(
                interval(0, 100, SleepStage.LIGHT, origin = "fitbit", record = "night", modified = 1),
                interval(100, 200, SleepStage.REM, origin = "fitbit", record = "night", modified = 1),
            )
        val newer =
            listOf(
                interval(0, 80, SleepStage.DEEP, origin = "fitbit", record = "night", modified = 5),
                interval(80, 200, SleepStage.REM, origin = "fitbit", record = "night", modified = 5),
            )

        val assembled = SleepTraceAssembler.assemble(older + newer, 0, 200)

        assertThat(assembled.bands.map { it.kind }).containsExactly(SleepBandKind.DEEP, SleepBandKind.REM).inOrder()
        assertThat(assembled.bands[0].endWall).isEqualTo(80L)
    }

    @Test
    fun contradictionInsideOneOriginIsUnknown() {
        val assembled =
            SleepTraceAssembler.assemble(
                listOf(
                    interval(0, 100, SleepStage.REM, origin = "fitbit", record = "a", modified = 2),
                    interval(50, 120, SleepStage.LIGHT, origin = "fitbit", record = "b", modified = 2),
                ),
                0,
                200,
            )

        assertThat(assembled.bands.map { it.kind }).containsExactly(
            SleepBandKind.REM,
            SleepBandKind.UNKNOWN,
            SleepBandKind.LIGHT,
        ).inOrder()
        assertThat(assembled.bands[1].startWall).isEqualTo(50L)
        assertThat(assembled.bands[1].endWall).isEqualTo(100L)
    }

    @Test
    fun lateImportFillsOnlyTheIntervalsThatArrived() {
        val first = SleepTraceAssembler.assemble(emptyList(), 0, 200)
        assertThat(first.bands).isEmpty()

        val later =
            SleepTraceAssembler.assemble(
                listOf(interval(20, 60, SleepStage.REM, origin = "fitbit", record = "late")),
                0,
                200,
            )
        assertThat(later.bands.map { it.kind }).containsExactly(SleepBandKind.REM)
        assertThat(later.bands.single().startWall).isEqualTo(20L)
    }

    @Test
    fun springForwardLeavesTheCivilGapEmpty() {
        val zone = ZoneId.of("America/New_York")
        val start = zoned(2026, 3, 8, 1, 30, zone)
        val end = zoned(2026, 3, 8, 4, 30, zone)
        assertThat(end - start).isEqualTo(2 * 3_600_000L)

        val assembled =
            SleepTraceAssembler.assemble(
                listOf(
                    interval(zoned(2026, 3, 8, 1, 40, zone), zoned(2026, 3, 8, 1, 55, zone), SleepStage.LIGHT, "fitbit", "a", 1),
                    interval(zoned(2026, 3, 8, 3, 10, zone), zoned(2026, 3, 8, 3, 40, zone), SleepStage.REM, "fitbit", "a", 1),
                ),
                start,
                end,
            )

        assertThat(assembled.bands).hasSize(2)
        assertThat(assembled.bands[0].kind).isEqualTo(SleepBandKind.LIGHT)
        assertThat(assembled.bands[1].kind).isEqualTo(SleepBandKind.REM)
        assertThat(assembled.bands[1].startWall).isGreaterThan(assembled.bands[0].endWall)
    }

    private fun interval(
        start: Long,
        end: Long,
        stage: SleepStage,
        origin: String? = null,
        record: String? = null,
        modified: Long? = null,
    ) = SleepStageInterval(start, end, stage, origin, record, modified)

    private fun zoned(year: Int, month: Int, day: Int, hour: Int, minute: Int, zone: ZoneId): Long = ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
}
