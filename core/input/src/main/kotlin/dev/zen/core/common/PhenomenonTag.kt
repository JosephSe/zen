package dev.zen.core.common

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Provisional self-reports. A plain bookmark has no tag. */
enum class PhenomenonTag(val label: String, val instruction: String) {
    VIBRATIONS("Vibrations", "Swipe left"),
    OBE_EXIT("OBE / exit", "Swipe right"),
    LUCID_DREAM("Lucid", "Swipe up"),
    FALSE_AWAKENING("False awakening", "Swipe down"),
    VOID_OR_STILLNESS("Void / profound stillness (your description)", "Press and release in 300–550 ms"),
}

/** Keep extrema so a reversal cannot turn into a tap or a different glyph on release. */
internal class GlyphStroke(wrist: Boolean) {
    private var direction: PhenomenonTag? = null
    private var reversed = false
    private var longest = 0f
    private val limit = if (wrist) 44f else 96f
    private val threshold = if (wrist) 14f else 24f

    fun move(x: Float, y: Float) {
        val distance = hypot(x, y)
        longest = maxOf(longest, distance)
        if (distance >= threshold) {
            val candidate = axis(x, y) ?: return
            if (direction != null && direction != candidate) reversed = true
            direction = candidate
        }
    }

    private fun axis(x: Float, y: Float): PhenomenonTag? = when {
        abs(x) >= 1.7f * abs(y) -> if (x < 0) PhenomenonTag.VIBRATIONS else PhenomenonTag.OBE_EXIT
        abs(y) >= 1.7f * abs(x) -> if (y < 0) PhenomenonTag.LUCID_DREAM else PhenomenonTag.FALSE_AWAKENING
        else -> null
    }

    fun release(x: Float, y: Float, duration: Long): PhenomenonTag? {
        move(x, y)
        if (longest < 12f && duration in 300L..550L) return PhenomenonTag.VOID_OR_STILLNESS
        if (duration !in 80L..450L || longest > limit || hypot(x, y) < threshold) return null
        return if (reversed) null else axis(x, y)
    }
}

data class GlyphSegment(val durationMs: Long, val amplitude: Int)

fun PhenomenonTag.motif(): List<GlyphSegment> = buildList {
    fun step(ms: Long, scale: Double) {
        add(GlyphSegment(ms, (255 * scale).roundToInt()))
    }
    fun ramp(ms: Int, peak: Double, rising: Boolean) {
        val last = ms / 20 - 1
        for (n in 0..last) {
            val fraction = (if (rising) n else last - n).toDouble() / last
            step(20, peak * (1 - cos(Math.PI * fraction)) / 2)
        }
    }
    when (this@motif) {
        PhenomenonTag.VIBRATIONS -> repeat(3) {
            if (it > 0) step(45, 0.0)
            step(8, 0.22)
        }

        PhenomenonTag.OBE_EXIT -> {
            ramp(120, 0.30, true)
            step(8, 0.30)
        }

        PhenomenonTag.LUCID_DREAM -> {
            step(8, 0.30)
            step(100, 0.0)
            step(8, 0.30)
        }

        PhenomenonTag.FALSE_AWAKENING -> {
            step(8, 0.30)
            ramp(160, 0.30, false)
        }

        PhenomenonTag.VOID_OR_STILLNESS -> {
            ramp(120, 0.25, true)
            ramp(120, 0.25, false)
            step(20, 0.0)
        }
    }
}
