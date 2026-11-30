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
)
