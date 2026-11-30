package dev.zen.core.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

/** Pure gain math for bells (plan §7.1). All results are linear `MediaPlayer` volumes in `0..1`. */
object BellGain {
    const val MIN_VOLUME_PCT = 0.1f
    const val MAX_VOLUME_PCT = 100f
    const val MIN_ATTENUATION_DB = -54f
    const val MAX_ATTENUATION_DB = 0f

    /** Perceptual percentage → linear gain: `(pct / 100)²`, clamped to `0.1..100` %. */
    fun perceptual(volumePct: Float): Float = (volumePct.coerceIn(MIN_VOLUME_PCT, MAX_VOLUME_PCT) / 100f).pow(2)

    /** Decibel attenuation (`-54..0` dB) → linear gain: `10^(dB / 20)`. */
    fun decibels(attenuationDb: Float): Float = 10f.pow(attenuationDb.coerceIn(MIN_ATTENUATION_DB, MAX_ATTENUATION_DB) / 20f)

    /** Combined strike gain for [settings]. */
    fun of(settings: BellPlaybackSettings): Float = (perceptual(settings.volumePct) * decibels(settings.attenuationDb)).coerceIn(0f, 1f)

    /** Raised-cosine (Hann) envelope: `0 → 1` as [progress] goes `0 → 1`, with zero slope at both ends. */
    fun raisedCosine(progress: Float): Float = (0.5 - 0.5 * cos(PI * progress.coerceIn(0f, 1f))).toFloat()
}
