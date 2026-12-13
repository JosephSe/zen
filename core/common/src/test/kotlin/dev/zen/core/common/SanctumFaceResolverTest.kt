package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SanctumFaceResolverTest {
    private val zone = ZoneId.of("America/Los_Angeles")

    private fun at(hour: Int, minute: Int, day: Int = 13): ZonedDateTime = ZonedDateTime.of(LocalDate.of(2026, 12, day), LocalTime.of(hour, minute), zone)

    @Test
    fun activeRuntime_alwaysOutranksExplicitRouteManualFaceAndSchedule() {
        val sitResolution =
            SanctumFaceResolver.resolve(
                SanctumEntryContext(
                    activePractice = ActivePracticeType.SEQUENCE,
                    explicitRouteFace = SanctumFace.TONIGHT,
                    manualFace = SanctumFace.TONIGHT,
                    manualFaceExpiresAtEpochMs = at(23, 59).toInstant().toEpochMilli(),
                    now = at(22, 30),
                ),
            )
        assertThat(sitResolution.face).isEqualTo(SanctumFace.SIT)
        assertThat(sitResolution.redirectActivePractice).isEqualTo(ActivePracticeType.SEQUENCE)
        assertThat(sitResolution.reason).isEqualTo(SanctumResolutionReason.ACTIVE_RUNTIME)

        val nightResolution =
            SanctumFaceResolver.resolve(
                SanctumEntryContext(
                    activePractice = ActivePracticeType.LIMINAL,
                    explicitRouteFace = SanctumFace.SIT,
                    manualFace = SanctumFace.SIT,
                    manualFaceExpiresAtEpochMs = at(21, 0).toInstant().toEpochMilli(),
                    now = at(10, 0),
                ),
            )
        assertThat(nightResolution.face).isEqualTo(SanctumFace.TONIGHT)
        assertThat(nightResolution.redirectActivePractice).isEqualTo(ActivePracticeType.LIMINAL)
        assertThat(nightResolution.reason).isEqualTo(SanctumResolutionReason.ACTIVE_RUNTIME)
    }

    @Test
    fun explicitRoute_outranksManualFaceAndSchedule() {
        val resolution =
            SanctumFaceResolver.resolve(
                SanctumEntryContext(
                    explicitRouteFace = SanctumFace.TONIGHT,
                    manualFace = SanctumFace.SIT,
                    manualFaceExpiresAtEpochMs = at(21, 0).toInstant().toEpochMilli(),
                    now = at(10, 0),
                ),
            )
        assertThat(resolution.face).isEqualTo(SanctumFace.TONIGHT)
        assertThat(resolution.reason).isEqualTo(SanctumResolutionReason.EXPLICIT_ROUTE)
    }

    @Test
    fun manualFace_persistsUntil0700BoundaryAndExpiresAt0700() {
        val schedule = NightWindowSchedule(startMinuteOfDay = 21 * 60, endMinuteOfDay = 7 * 60)
        val chosenAt = at(6, 50)
        val expiresAt = schedule.nextBoundaryEpochMs(chosenAt)
        assertThat(expiresAt).isEqualTo(at(7, 0).toInstant().toEpochMilli())

        // At 06:59, manual override to SIT is still active even inside 21:00–07:00.
        val at0659 =
            SanctumFaceResolver.resolve(
                SanctumEntryContext(
                    manualFace = SanctumFace.SIT,
                    manualFaceExpiresAtEpochMs = expiresAt,
                    schedule = schedule,
                    now = at(6, 59),
                ),
            )
        assertThat(at0659.face).isEqualTo(SanctumFace.SIT)
        assertThat(at0659.reason).isEqualTo(SanctumResolutionReason.UNEXPIRED_MANUAL_FACE)

        // At 07:00, manual override has expired and schedule suggestion takes over (SIT for daytime).
        val at0700 =
            SanctumFaceResolver.resolve(
                SanctumEntryContext(
                    manualFace = SanctumFace.TONIGHT,
                    manualFaceExpiresAtEpochMs = expiresAt,
                    schedule = schedule,
                    now = at(7, 0),
                ),
            )
        assertThat(at0700.face).isEqualTo(SanctumFace.SIT)
        assertThat(at0700.reason).isEqualTo(SanctumResolutionReason.SCHEDULE_SUGGESTION)
    }

    @Test
    fun scheduleSuggestion_respectsCustomShiftWorkWindow() {
        val shiftSchedule = NightWindowSchedule(startMinuteOfDay = 9 * 60, endMinuteOfDay = 17 * 60)
        val midday = SanctumFaceResolver.resolve(SanctumEntryContext(schedule = shiftSchedule, now = at(13, 0)))
        val evening = SanctumFaceResolver.resolve(SanctumEntryContext(schedule = shiftSchedule, now = at(22, 0)))

        assertThat(midday.face).isEqualTo(SanctumFace.TONIGHT)
        assertThat(evening.face).isEqualTo(SanctumFace.SIT)
    }

    @Test
    fun scheduleDisabled_fallsBackToLastFace() {
        val resolution =
            SanctumFaceResolver.resolve(
                SanctumEntryContext(
                    scheduleSuggestionEnabled = false,
                    lastFace = SanctumFace.TONIGHT,
                    now = at(10, 0),
                ),
            )
        assertThat(resolution.face).isEqualTo(SanctumFace.TONIGHT)
        assertThat(resolution.reason).isEqualTo(SanctumResolutionReason.LAST_FACE)
    }
}
