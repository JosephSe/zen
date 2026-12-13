package dev.zen.core.datastore

import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ThemeMode

data class ZenSettings(
    val bellVolumePct: Float = 80f,
    val audioOutput: AudioOutput = AudioOutput.ALARM,
    val vibrateWithBell: Boolean = false,
    val keepScreenOn: Boolean = true,
    val zeroPhotonVeil: Boolean = true,
    val dimAfterSeconds: Int = 10,
    val theme: ThemeMode = ThemeMode.CALM_DARK,
    val autoNightAmber: Boolean = true,
    /**
     * Durable Night-safe latch (plan 0004 §2.2, U1.2): once latched, Night-safe light persists across
     * 07:00 clock ticks, process restarts, and night completion until released by "Use daytime light".
     */
    val nightSafeLatched: Boolean = false,
    val defaultStageBell: String = "bowl_soft",
    val defaultFinalBell: String = "gong_temple",
    val templatesSeeded: Boolean = false,
    val showCompletionNotification: Boolean = true,
    /** Liminal 2-finger hold voice recall (plan 0003 §3); off until the user turns it on. */
    val liminalVoiceRecall: Boolean = false,
    /**
     * Liminal silence gate tuned to the wearable's REM cycles (plan 0003 §4.2), in minutes;
     * `0` keeps the protocol default.
     */
    val liminalSilenceGateMinutes: Int = 0,
    /** Pixel Watch REM gate on Liminal nights (plan 0003 §5.1). */
    val liminalWristGate: Boolean = false,
    /** Ghost Chime delivery with a watch: `OFF`, `WITH_CHIME` or `WRIST_ONLY` (plan 0003 §5.2). */
    val liminalWristCue: String = "OFF",
)
