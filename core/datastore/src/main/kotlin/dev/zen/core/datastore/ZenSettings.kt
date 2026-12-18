package dev.zen.core.datastore

import dev.zen.core.common.AudioOutput
import dev.zen.core.common.NightWindowSchedule
import dev.zen.core.common.SanctumFace
import dev.zen.core.common.ThemeMode

data class ZenSettings(
    val bellVolumePct: Float = 80f,
    val audioOutput: AudioOutput = AudioOutput.ALARM,
    val vibrateWithBell: Boolean = false,
    val keepScreenOn: Boolean = true,
    val zeroPhotonVeil: Boolean = true,
    val dimAfterSeconds: Int = 10,
    val theme: ThemeMode = ThemeMode.PAPER,
    val autoNightAmber: Boolean = true,
    /**
     * Durable Night-safe latch (plan 0004 §2.2, U1.2): once latched, Night-safe light persists across
     * 07:00 clock ticks, process restarts, and night completion until released by "Use daytime light".
     */
    val nightSafeLatched: Boolean = false,
    /** Editable circadian night-window start in minutes from midnight (default 21:00 = 1260). */
    val nightWindowStartMinutes: Int = NightWindowSchedule.DEFAULT_START_MINUTES,
    /** Editable circadian night-window end in minutes from midnight (default 07:00 = 420). */
    val nightWindowEndMinutes: Int = NightWindowSchedule.DEFAULT_END_MINUTES,
    /** Explicit manual Sanctum face choice, valid until [sanctumManualFaceExpiresAtEpochMs]. */
    val sanctumManualFace: SanctumFace? = null,
    val sanctumManualFaceExpiresAtEpochMs: Long? = null,
    /** Last Sanctum face visited; used when schedule suggestions are disabled. */
    val sanctumLastFace: SanctumFace = SanctumFace.SIT,
    /** Non-backed-up DataStore JSON map of acoustic profile ID → calibration fingerprint (U2.3; Room stays v6). */
    val calibrationFingerprintsJson: String = "",
    val bridgeDraftId: String? = null,
    val returnPolicyJson: String = "",
    val defaultStageBell: String = "bowl_soft",
    val defaultFinalBell: String = "gong_temple",
    val templatesSeeded: Boolean = false,
    val showCompletionNotification: Boolean = true,
    /** Liminal 2-finger hold voice recall (plan 0003 §3); off until the user turns it on. */
    val liminalVoiceRecall: Boolean = false,
    val silentGlyphs: Boolean = false,
    /**
     * Liminal silence gate tuned to the wearable's REM cycles (plan 0003 §4.2), in minutes;
     * `0` keeps the protocol default.
     */
    val liminalSilenceGateMinutes: Int = 0,
    /** Pixel Watch REM gate on Liminal nights (plan 0003 §5.1). */
    val liminalWristGate: Boolean = false,
    /** Ghost Chime delivery with a watch: `OFF`, `WITH_CHIME` or `WRIST_ONLY` (plan 0003 §5.2). */
    val liminalWristCue: String = "OFF",
    val captureOnly: Boolean = false,
    /**
     * Hold the black veil through the closing bowl. The control is ready; it stays off until a
     * physical T60 listen confirms the decay, then Instrument can turn it on.
     */
    val postBellAfterglow: Boolean = false,
    /** Zero-photon quarter readback on a manual Count stage. Off until the person opts in. */
    val feelMyPlace: Boolean = false,
    val nightPulses: Int = 1,
    val cutoffMinute: Int = 480,
    val nightConditioning: Boolean = true,
    /** Saved First / Middle / Last index for a one-chime night. */
    val singleChimeSlot: Int = 0,
    /** Ghost-chime windows. `1` with [singleChimeSlot] is the late-REM one-chime plan. */
    val nightWindows: Int = 3,
    /** Empty uses the profile's calibrated placement. */
    val liminalPlacement: String = "",
) {
    val nightWindowSchedule: NightWindowSchedule
        get() = NightWindowSchedule(nightWindowStartMinutes, nightWindowEndMinutes)
}
