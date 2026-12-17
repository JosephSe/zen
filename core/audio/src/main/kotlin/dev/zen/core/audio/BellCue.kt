package dev.zen.core.audio

import dev.zen.core.common.AudioOutput

/** One bell event: [strikes] overlapping strikes of [soundId] (a [BellCatalog] ID). */
data class BellCue(
    val soundId: String,
    val strikes: Int = 1,
    /** Gentle 250 ms pulse with every strike. */
    val vibrate: Boolean = false,
    /** Jyoti-safe 2 s haptic swell, felt through lap or cushion while the ears are sealed. */
    val earsSealed: Boolean = false,
)

/** How loud and on which stream a [BellCue] rings. */
data class BellPlaybackSettings(
    /** Perceptual volume, `0.1..100` %. */
    val volumePct: Float = 80f,
    val output: AudioOutput = AudioOutput.ALARM,
    /** Adds a bell pulse to every strike even when the cue itself does not vibrate. */
    val vibrateWithBell: Boolean = false,
    /** Extra bedside whisper attenuation in dB (`-54..0`); `0` means none. */
    val attenuationDb: Float = 0f,
    /** Software raised-cosine fade-in per strike; `0` keeps the synthesized attack. */
    val fadeInMs: Long = 0L,
    val nightDeadlineElapsed: Long? = null,
    val onNightEmission: (() -> Unit)? = null,
)

/**
 * How long ringing this cue keeps the shared vibrator busy under [settings]: the Jyoti-safe swell,
 * the pulse with each strike, or, for a cue without a swell, the pulse that stands in for the bell
 * during a call. Other haptics wait this long so they never replace the bell's.
 */
fun BellCue.hapticSpanMs(settings: BellPlaybackSettings): Long {
    val strikes = strikes.coerceIn(1, BellPlayerImpl.MAX_STRIKES)
    val swell = if (earsSealed) HapticPatterns.JYOTI_SWELL_MS else 0L
    // The first strike's pulse gives way to the swell; the in-call stand-in pulse never plays with one.
    val lastPulse =
        when {
            vibrate || settings.vibrateWithBell -> if (earsSealed && strikes == 1) 0L else (strikes - 1) * BellPlayerImpl.STRIKE_SPACING_MS + HapticPatterns.BELL_PULSE_MS
            earsSealed -> 0L
            else -> HapticPatterns.BELL_PULSE_MS
        }
    return maxOf(swell, lastPulse)
}
