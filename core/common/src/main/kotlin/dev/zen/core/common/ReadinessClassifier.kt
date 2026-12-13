package dev.zen.core.common

/**
 * Actionable readiness classification (plan 0004 §2.2, §6.1, §6.2, U2.1).
 *
 * Sanctum renders only [BLOCKING] and [DEGRADED] exceptions immediately above the primary action;
 * healthy checks and [INFORMATIONAL] items live in Instrument/Settings rather than cluttering arrival.
 */
enum class ReadinessSeverity {
    /** Prevents reliable execution (e.g., missing exact alarms blocks arming a night). */
    BLOCKING,

    /** Practice can proceed with an explicit, disclosed limit or quick fix (e.g., muted stream). */
    DEGRADED,

    /** Optional or background context that never blocks phone practice (e.g., unavailable watch/HR). */
    INFORMATIONAL,
}

enum class ReadinessAction {
    FIX_EXACT_ALARMS,
    FIX_AUDIO_VOLUME,
    RECALIBRATE_FLOOR,
    REVIEW_TONIGHT,
    OPEN_INSTRUMENT,
}

data class ReadinessException(
    val id: String,
    val severity: ReadinessSeverity,
    val message: String,
    val action: ReadinessAction,
)

object ReadinessClassifier {
    /**
     * Actionable exceptions for Sanctum's Sit face (plan 0004 §6.1).
     * Returns an empty list when bells can be scheduled and the selected stream is audible.
     */
    fun forSit(
        exactAlarmsAllowed: Boolean,
        mutedStreamLabel: String?,
    ): List<ReadinessException> = buildList {
        if (!exactAlarmsAllowed) {
            add(
                ReadinessException(
                    id = "sit_exact_alarms",
                    severity = ReadinessSeverity.BLOCKING,
                    message = "Bells cannot be scheduled reliably.",
                    action = ReadinessAction.FIX_EXACT_ALARMS,
                ),
            )
        }
        if (!mutedStreamLabel.isNullOrBlank()) {
            add(
                ReadinessException(
                    id = "sit_stream_muted",
                    severity = ReadinessSeverity.DEGRADED,
                    message = "$mutedStreamLabel volume is at zero — bells will be silent.",
                    action = ReadinessAction.FIX_AUDIO_VOLUME,
                ),
            )
        }
    }

    /**
     * Actionable exceptions for Sanctum's Tonight face (plan 0004 §2.2, §6.2).
     *
     * Missing exact alarms blocks arming. Unavailable optional watch HR or Health Connect never
     * blocks or degrades phone-only Tonight arming.
     */
    fun forTonight(
        exactAlarmsAllowed: Boolean,
        mutedStreamLabel: String?,
        calibrationMismatchReason: String?,
        chargingOnBedding: Boolean,
    ): List<ReadinessException> = buildList {
        if (!exactAlarmsAllowed) {
            add(
                ReadinessException(
                    id = "night_exact_alarms",
                    severity = ReadinessSeverity.BLOCKING,
                    message = "Night cues cannot be scheduled reliably.",
                    action = ReadinessAction.FIX_EXACT_ALARMS,
                ),
            )
        }
        if (chargingOnBedding) {
            add(
                ReadinessException(
                    id = "night_charging_bedding",
                    severity = ReadinessSeverity.DEGRADED,
                    message = "Phone is charging — unplug before placing on bedding, or use nightstand mode.",
                    action = ReadinessAction.REVIEW_TONIGHT,
                ),
            )
        }
        if (!mutedStreamLabel.isNullOrBlank()) {
            add(
                ReadinessException(
                    id = "night_stream_muted",
                    severity = ReadinessSeverity.DEGRADED,
                    message = "$mutedStreamLabel volume is at zero — Ghost Chimes will be silent.",
                    action = ReadinessAction.FIX_AUDIO_VOLUME,
                ),
            )
        }
        if (!calibrationMismatchReason.isNullOrBlank()) {
            add(
                ReadinessException(
                    id = "night_calibration_mismatch",
                    severity = ReadinessSeverity.DEGRADED,
                    message = calibrationMismatchReason,
                    action = ReadinessAction.RECALIBRATE_FLOOR,
                ),
            )
        }
    }
}
