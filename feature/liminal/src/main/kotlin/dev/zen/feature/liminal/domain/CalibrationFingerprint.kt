package dev.zen.feature.liminal.domain

import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.common.AudioOutput
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * Identity of a Floor Finder calibration (plan 0004 §3.6, U2.3).
 *
 * A calibration is valid only for the exact playback route, audio stream, stream volume step,
 * tone/envelope version, and phone placement it was captured under. Changing any invalidates the
 * match so Zen never claims "Calibrated" for a mismatched route or newly connected earbuds.
 */
@Serializable
data class CalibrationFingerprint(
    val routeId: String,
    val routeLabel: String,
    val audioOutputName: String,
    val streamStep: Int,
    val soundId: String,
    val envelopeVersion: Int = CURRENT_ENVELOPE_VERSION,
    val placementModeName: String,
    val bracketMinDb: Float? = null,
    val bracketMaxDb: Float? = null,
    val resonanceHash: String? = null,
) {
    companion object {
        const val CURRENT_ENVELOPE_VERSION = 1
    }
}

sealed interface CalibrationMatch {
    data object Matched : CalibrationMatch

    data object UnverifiedLegacy : CalibrationMatch

    data class Mismatch(val reason: String) : CalibrationMatch
}

object CalibrationFingerprintMatcher {
    fun evaluate(
        saved: CalibrationFingerprint?,
        profile: AcousticProfile,
        currentRoute: AudioRouteInfo,
        currentStreamStep: Int,
        currentPlacement: PlacementMode,
    ): CalibrationMatch {
        if (saved == null) {
            return if (currentStreamStep > 0 && currentStreamStep != profile.calibratedStreamStep) {
                CalibrationMatch.Mismatch(
                    "Volume step changed (${profile.calibratedStreamStep} → $currentStreamStep) — recalibrate floor.",
                )
            } else {
                CalibrationMatch.UnverifiedLegacy
            }
        }
        if (saved.routeId != currentRoute.routeId) {
            return CalibrationMatch.Mismatch(
                "Audio route changed (${saved.routeLabel} → ${currentRoute.label}) — recalibrate floor.",
            )
        }
        if (saved.audioOutputName != profile.audioOutput.name) {
            return CalibrationMatch.Mismatch("Audio stream changed — recalibrate floor.")
        }
        if (currentStreamStep > 0 && saved.streamStep != currentStreamStep) {
            return CalibrationMatch.Mismatch(
                "Volume step changed (${saved.streamStep} → $currentStreamStep) — recalibrate floor.",
            )
        }
        if (saved.soundId != profile.totemSoundId) {
            return CalibrationMatch.Mismatch("Cue tone changed — recalibrate floor for this tone.")
        }
        if (saved.envelopeVersion != CalibrationFingerprint.CURRENT_ENVELOPE_VERSION) {
            return CalibrationMatch.Mismatch("Tone envelope changed — recalibrate floor.")
        }
        if (saved.placementModeName != currentPlacement.name) {
            return CalibrationMatch.Mismatch("Phone placement changed — recalibrate floor.")
        }
        return CalibrationMatch.Matched
    }
}

/**
 * Second-pass audibility bracket evaluation (plan 0004 §3.6, U2.3).
 *
 * Two passes differing by `> 6 dB` flag room/placement instability and retain the quieter floor —
 * Zen never automatically raises output to compensate for uncertainty.
 */
data class AudibilityBracketResult(
    val quieterFloorDb: Float,
    val louderFloorDb: Float,
    val spreadDb: Float,
    val diverged: Boolean,
) {
    companion object {
        const val MAX_STABLE_SPREAD_DB = 6f

        fun evaluate(firstPassDb: Float, secondPassDb: Float): AudibilityBracketResult {
            val quieter = minOf(firstPassDb, secondPassDb)
            val louder = maxOf(firstPassDb, secondPassDb)
            val spread = abs(secondPassDb - firstPassDb)
            return AudibilityBracketResult(
                quieterFloorDb = quieter,
                louderFloorDb = louder,
                spreadDb = spread,
                diverged = spread > MAX_STABLE_SPREAD_DB,
            )
        }
    }
}

/**
 * Backward-compatible DataStore JSON map codec for per-profile [CalibrationFingerprint] records
 * while Room remains at v6 through U2 (plan 0004 §7.2).
 */
object CalibrationFingerprintCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun decode(raw: String): Map<Long, CalibrationFingerprint> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val map = json.decodeFromString<Map<String, CalibrationFingerprint>>(raw)
            map.mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }.toMap()
        }.getOrDefault(emptyMap())
    }

    fun encode(fingerprints: Map<Long, CalibrationFingerprint>): String {
        val stringMap = fingerprints.mapKeys { it.key.toString() }
        return json.encodeToString(stringMap)
    }

    fun put(raw: String, profileId: Long, fingerprint: CalibrationFingerprint): String {
        val updated = decode(raw).toMutableMap()
        updated[profileId] = fingerprint
        return encode(updated)
    }
}
