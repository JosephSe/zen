package dev.zen.feature.liminal.domain

import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.AudioOutput
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Night protocols (plan 0002 §1.1). */
enum class LiminalMode { PASSIVE_TLR, WBTB_CANWILD }

/** Where the phone spends the night (plan 0002 §1.2). */
enum class PlacementMode { MATTRESS_PILLOW, NIGHTSTAND }

/** How Ghost Chimes reach the sleeper when a Pixel Watch is paired (plan 0003 §5.2). */
enum class WristCueMode {
    /** Bedside sound only. */
    OFF,

    /** Sound plus a feather-light wrist tap. */
    WITH_CHIME,

    /** Wrist tap only: no sound in the bedroom. Unavailable until transport and physical checks pass. */
    WRIST_ONLY,
}

/** A calibrated playback setup for Ghost Chimes (plan 0002 §3.2, §4.1). */
data class AcousticProfile(
    val id: Long,
    val name: String,
    val totemSoundId: String = BellCatalog.TOTEM_THETA_SHIMMER,
    /** Calibrated dBFS, `-54..-6`. */
    val whisperFloorDb: Float = AcousticLevels.DEFAULT_FLOOR_DB,
    /** dB above the whisper floor, `-1..+6`. */
    val cueBoostDb: Float = AcousticLevels.DEFAULT_BOOST_DB,
    /** System stream step at calibration; Zen warns when the stream is later set differently. */
    val calibratedStreamStep: Int = 1,
    val audioOutput: AudioOutput = AudioOutput.ALARM,
    val calibration: CalibrationFingerprint? = null,
    /** Scalar room-floor band RMS in dBFS. Null until Acoustic Horizon saves one. */
    val calibratedBandRms: Float? = null,
) {
    val calibratedPlacement: PlacementMode
        get() = PlacementMode.entries.find { it.name == calibration?.placementModeName } ?: PlacementMode.MATTRESS_PILLOW

    /** Default Ghost Chime level. */
    val cueLevelDb: Float get() = AcousticLevels.cueLevelDb(whisperFloorDb, cueBoostDb)

    /**
     * A copy whose cue is quieter by the achievable trim. The saved calibration is not this copy.
     */
    fun withRunTrim(trimDb: Int): AcousticProfile {
        val achieved = AcousticLevels.achievedTrimDb(whisperFloorDb, cueBoostDb, trimDb)
        if (achieved == 0) return this
        val target = cueLevelDb + achieved
        val floor = AcousticLevels.clampFloor(target - cueBoostDb)
        val lowered = copy(whisperFloorDb = floor)
        if (lowered.cueLevelDb <= target + 0.05f) return lowered
        return lowered.copy(cueBoostDb = AcousticLevels.clampBoost(target - lowered.whisperFloorDb))
    }
}

/** Everything one night needs (plan 0002 §4.1); consumed by `LiminalTimeline` from L2. */
data class LiminalConfig(
    val mode: LiminalMode = LiminalMode.PASSIVE_TLR,
    val profile: AcousticProfile,
    /** 3-min pre-sleep totem priming (4 pulses). */
    val runBedtimeConditioning: Boolean = true,
    val silenceGate: Duration = DEFAULT_SILENCE_GATE,
    val remWindowSpan: Duration = 2.hours,
    val cueWindowCount: Int = 3,
    /** `1..3` pulses, 90 s apart at the calibrated level. */
    val ladderPulsesPerWindow: Int = 1,
    val wbtbWakeAt: Duration = 5.hours,
    val wbtbBridgeDuration: Duration = 8.minutes,
    val wbtbReboundOffsets: List<Duration> = listOf(20.minutes, 35.minutes, 50.minutes),
    val placementMode: PlacementMode = PlacementMode.MATTRESS_PILLOW,
    /** 2-finger hold records a voice memo on the night screen (plan 0003 §3); needs the microphone. */
    val voiceRecall: Boolean = false,
    /**
     * Pixel Watch REM gate (plan 0003 §5.1): heart rate + wrist stillness decide each window, on
     * either placement. Without a verdict from the watch, the placement's own gate decides.
     */
    val wristGate: Boolean = false,
    val wristCue: WristCueMode = WristCueMode.OFF,
    val bridge: NightBridgeSelection? = null,
    val returnPolicy: ReturnAnchorPolicy = ReturnAnchorPolicy(),
    val glyphs: Boolean = false,
    val contract: SilenceContract = SilenceContract(),
    /**
     * Passive single-chime slot. `null` keeps the saved window spacing.
     * `0`, `1`, or `2` are First, Middle, and Last on the late-REM stave (plan 0006 E).
     */
    val singleChimeSlot: Int? = null,
) {
    /** A gate samples ahead of each window: the mattress accelerometer or the watch. */
    val sensesStillness: Boolean get() = placementMode == PlacementMode.MATTRESS_PILLOW || wristGate

    companion object {
        /** Lights-out to the first Ghost Chime window unless tuned to the wearable's REM (plan 0003 §4.2). */
        val DEFAULT_SILENCE_GATE: Duration = 4.hours + 45.minutes
    }
}
