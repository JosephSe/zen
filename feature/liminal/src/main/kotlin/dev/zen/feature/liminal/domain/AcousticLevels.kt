package dev.zen.feature.liminal.domain

import dev.zen.core.audio.BellGain
import java.util.Locale
import kotlin.math.abs

/** Decibel ranges and display helpers for whisper-level cues (plan 0002 §3.2). */
object AcousticLevels {
    const val MIN_FLOOR_DB = -54f
    const val MAX_FLOOR_DB = -6f
    const val DEFAULT_FLOOR_DB = -36f

    const val MIN_BOOST_DB = -1f
    const val MAX_BOOST_DB = 6f
    const val BOOST_STEP_DB = 0.5f
    const val DEFAULT_BOOST_DB = 2f

    fun clampFloor(db: Float): Float = db.coerceIn(MIN_FLOOR_DB, MAX_FLOOR_DB)

    /** Clamps to the slider range and snaps to [BOOST_STEP_DB]. */
    fun clampBoost(db: Float): Float = (Math.round(db / BOOST_STEP_DB) * BOOST_STEP_DB).coerceIn(MIN_BOOST_DB, MAX_BOOST_DB)

    /** Ghost Chime level: floor + boost, never above full scale. */
    fun cueLevelDb(floorDb: Float, boostDb: Float): Float = (floorDb + boostDb).coerceIn(BellGain.MIN_ATTENUATION_DB, 0f)

    /**
     * How many decibels [requestedDb] can actually lower the cue.
     * The floor and the −54 dB safety limit can make −3 and −6 impossible.
     */
    fun achievedTrimDb(floorDb: Float, boostDb: Float, requestedDb: Int): Int {
        if (requestedDb >= 0) return 0
        val base = cueLevelDb(floorDb, boostDb)
        val target = (base + requestedDb).coerceIn(BellGain.MIN_ATTENUATION_DB, 0f)
        return (target - base).toInt()
    }

    /** Linear gain as a percentage of full scale: `10^(dB / 20) × 100` (−54 dB ≈ 0.2 %). */
    fun percentOf(db: Float): Float = BellGain.decibels(db) * 100f

    /** `"−36 dB"` with a true minus sign; `"+2 dB"`/`"+2.5 dB"` when [signed]. */
    fun formatDb(db: Float, locale: Locale, signed: Boolean = false): String {
        val magnitude = abs(db)
        val number = if (magnitude % 1f == 0f) String.format(locale, "%.0f", magnitude) else String.format(locale, "%.1f", magnitude)
        val sign =
            when {
                db < 0f -> "−"
                signed && db > 0f -> "+"
                else -> ""
            }
        return "$sign$number dB"
    }

    /** `"0.2 %"`, `"1.6 %"`, `"50 %"`. */
    fun formatPercent(db: Float, locale: Locale): String {
        val pct = percentOf(db)
        return if (pct < 10f) String.format(locale, "%.1f %%", pct) else String.format(locale, "%.0f %%", pct)
    }
}
