package dev.zen.core.common

import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * The two stable faces of Sanctum (plan 0004 §2.1, §2.2, U2.1).
 *
 * Separate from [LightPolicy]: a daytime Tonight plan still enters Night-safe/Black, and an
 * evening Sit stays Night-safe without moving controls.
 */
enum class SanctumFace {
    SIT,
    TONIGHT,
}

/**
 * Editable circadian night window (plan 0004 §2.2).
 *
 * Defaults to the existing `21:00–07:00` Night Amber window and supports shift-work schedules
 * (both overnight windows like `21:00–07:00` and same-day windows like `09:00–17:00`).
 */
data class NightWindowSchedule(
    val startMinuteOfDay: Int = DEFAULT_START_MINUTES,
    val endMinuteOfDay: Int = DEFAULT_END_MINUTES,
) {
    val sanitizedStartMinute: Int get() = startMinuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)
    val sanitizedEndMinute: Int get() = endMinuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)

    fun startLocalTime(): LocalTime = LocalTime.of(sanitizedStartMinute / 60, sanitizedStartMinute % 60)

    fun endLocalTime(): LocalTime = LocalTime.of(sanitizedEndMinute / 60, sanitizedEndMinute % 60)

    /** Returns `true` when [localTime] falls inside `[start, end)`. */
    fun contains(localTime: LocalTime): Boolean {
        val minute = localTime.hour * 60 + localTime.minute
        val start = sanitizedStartMinute
        val end = sanitizedEndMinute
        if (start == end) return false
        return if (start > end) {
            minute >= start || minute < end
        } else {
            minute in start until end
        }
    }

    /**
     * Exact epoch-millisecond timestamp of the next configured schedule boundary (`start` or `end`)
     * strictly after [now]. Used to expire a manual Sanctum face choice on the next cold/idle entry
     * without rearranging an open screen underneath the practitioner's finger (plan 0004 §2.2).
     */
    fun nextBoundaryEpochMs(now: ZonedDateTime): Long {
        val startTime = startLocalTime()
        val endTime = endLocalTime()
        val candidates =
            listOf(startTime, endTime).flatMap { boundaryTime ->
                listOf(
                    now.toLocalDate().atTime(boundaryTime).atZone(now.zone),
                    now.toLocalDate().plusDays(1).atTime(boundaryTime).atZone(now.zone),
                )
            }
        val next = candidates.filter { it.toInstant().isAfter(now.toInstant()) }.minBy { it.toInstant() }
        return next.toInstant().toEpochMilli()
    }

    companion object {
        const val DEFAULT_START_MINUTES = 21 * 60
        const val DEFAULT_END_MINUTES = 7 * 60
        const val MINUTES_PER_DAY = 24 * 60
    }
}

enum class SanctumResolutionReason {
    ACTIVE_RUNTIME,
    EXPLICIT_ROUTE,
    UNEXPIRED_MANUAL_FACE,
    SCHEDULE_SUGGESTION,
    LAST_FACE,
}

data class SanctumEntryContext(
    val activePractice: ActivePracticeType = ActivePracticeType.NONE,
    val explicitRouteFace: SanctumFace? = null,
    val manualFace: SanctumFace? = null,
    val manualFaceExpiresAtEpochMs: Long? = null,
    val lastFace: SanctumFace? = null,
    val schedule: NightWindowSchedule = NightWindowSchedule(),
    val scheduleSuggestionEnabled: Boolean = true,
    val now: ZonedDateTime,
)

data class SanctumEntryResolution(
    val face: SanctumFace,
    val redirectActivePractice: ActivePracticeType,
    val reason: SanctumResolutionReason,
)

/**
 * Deterministic, inspectable Sanctum entry resolver (plan 0004 §2.2, U2.1).
 *
 * Priority: `activeRuntime > explicitRoute > unexpiredManualFace > userScheduleSuggestion > lastFace`.
 */
object SanctumFaceResolver {
    fun resolve(context: SanctumEntryContext): SanctumEntryResolution {
        // 1. Active runtime always wins.
        when (context.activePractice) {
            ActivePracticeType.SEQUENCE ->
                return SanctumEntryResolution(
                    face = SanctumFace.SIT,
                    redirectActivePractice = ActivePracticeType.SEQUENCE,
                    reason = SanctumResolutionReason.ACTIVE_RUNTIME,
                )

            ActivePracticeType.LIMINAL ->
                return SanctumEntryResolution(
                    face = SanctumFace.TONIGHT,
                    redirectActivePractice = ActivePracticeType.LIMINAL,
                    reason = SanctumResolutionReason.ACTIVE_RUNTIME,
                )

            ActivePracticeType.NONE -> Unit
        }

        // 2. Explicit deep-link / redirected route face.
        context.explicitRouteFace?.let { explicit ->
            return SanctumEntryResolution(
                face = explicit,
                redirectActivePractice = ActivePracticeType.NONE,
                reason = SanctumResolutionReason.EXPLICIT_ROUTE,
            )
        }

        // 3. Unexpired manual choice lasts until the next configured schedule boundary.
        val nowEpochMs = context.now.toInstant().toEpochMilli()
        if (context.manualFace != null &&
            context.manualFaceExpiresAtEpochMs != null &&
            nowEpochMs < context.manualFaceExpiresAtEpochMs
        ) {
            return SanctumEntryResolution(
                face = context.manualFace,
                redirectActivePractice = ActivePracticeType.NONE,
                reason = SanctumResolutionReason.UNEXPIRED_MANUAL_FACE,
            )
        }

        // 4. User-configured circadian schedule suggestion.
        if (context.scheduleSuggestionEnabled) {
            val suggested =
                if (context.schedule.contains(context.now.toLocalTime())) {
                    SanctumFace.TONIGHT
                } else {
                    SanctumFace.SIT
                }
            return SanctumEntryResolution(
                face = suggested,
                redirectActivePractice = ActivePracticeType.NONE,
                reason = SanctumResolutionReason.SCHEDULE_SUGGESTION,
            )
        }

        // 5. Fallback to last face (or Sit on fresh install).
        return SanctumEntryResolution(
            face = context.lastFace ?: SanctumFace.SIT,
            redirectActivePractice = ActivePracticeType.NONE,
            reason = SanctumResolutionReason.LAST_FACE,
        )
    }
}
