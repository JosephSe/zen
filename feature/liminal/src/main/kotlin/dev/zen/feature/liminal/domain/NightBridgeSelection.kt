package dev.zen.feature.liminal.domain

import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.ResonanceDescriptor
import dev.zen.core.common.AudioOutput
import kotlinx.serialization.Serializable

/** Only the opaque link identifies the sit. Resolve provenance through Room, including after deletion. */
@Serializable
data class NightBridgeSelection(
    val linkId: String,
    val descriptor: ResonanceDescriptor,
    val calibration: CalibrationFingerprint,
    val floorDb: Float,
    val boostDb: Float,
) {
    fun profile() = AcousticProfile(
        id = 0L,
        name = "Night bridge",
        totemSoundId = descriptor.soundId,
        whisperFloorDb = floorDb,
        cueBoostDb = boostDb,
        calibratedStreamStep = calibration.streamStep,
        audioOutput = AudioOutput.valueOf(calibration.audioOutputName),
    )

    fun matches(output: AudioOutput, placement: PlacementMode, route: AudioRouteInfo, step: Int): Boolean = step > 0 && calibration.audioOutputName == output.name &&
        descriptor in ResonanceCatalog.bowls && calibration.resonanceHash == descriptor.contentHash &&
        floorDb == AcousticLevels.clampFloor(floorDb) && boostDb == AcousticLevels.clampBoost(boostDb) &&
        CalibrationFingerprintMatcher.evaluate(calibration, profile(), route, step, placement) == CalibrationMatch.Matched
}
