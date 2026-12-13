package dev.zen.core.wrist

import kotlin.math.sqrt

/** One heart-rate reading from the watch, stamped in its `elapsedRealtime` milliseconds. */
data class HrSample(
    val atElapsed: Long,
    val bpm: Float,
)

/**
 * The watch's pure REM read (plan 0003 §5.1). REM sleep keeps the body still (atonia) while the
 * heart rate wanders; deep NREM is still too, but with a slow, steady pulse. So:
 * - on the charger, or with fewer than [MIN_HR_SAMPLES] readings (a watch off the wrist, however
 *   it is knocked about) → [WristVerdict.UNKNOWN] (the phone decides);
 * - wrist movement in the last [MOVEMENT_LOOKBACK_MS] → [WristVerdict.DEFER];
 * - otherwise a heart rate whose spread over the last [HR_WINDOW_MS] is at least [MIN_SD_BPM] →
 *   [WristVerdict.FIRE_NOW], and a steadier one → [WristVerdict.DEFER].
 */
object WristRemClassifier {
    const val HR_WINDOW_MS = 3 * 60_000L
    const val MOVEMENT_LOOKBACK_MS = 5 * 60_000L

    /** About a quarter of a 1 Hz stream over [HR_WINDOW_MS]. */
    const val MIN_HR_SAMPLES = 45

    /** Beat-rate spread that separates REM's irregular pulse from deep sleep's steady one. */
    const val MIN_SD_BPM = 2.0f

    /** Gross wrist movement. Higher than the mattress threshold: a wrist moves more than a bed. */
    const val WRIST_THRESHOLD_MS2 = 1.5f

    fun classify(heartRate: List<HrSample>, lastMovementAt: Long?, nowElapsed: Long, charging: Boolean): WristVerdict {
        if (charging) return WristVerdict.UNKNOWN
        val recent = heartRate.filter { it.bpm > 0f && it.atElapsed > nowElapsed - HR_WINDOW_MS && it.atElapsed <= nowElapsed }
        if (recent.size < MIN_HR_SAMPLES) return WristVerdict.UNKNOWN
        if (lastMovementAt != null && lastMovementAt >= nowElapsed - MOVEMENT_LOOKBACK_MS) return WristVerdict.DEFER
        val mean = recent.sumOf { it.bpm.toDouble() } / recent.size
        val sd = sqrt(recent.sumOf { (it.bpm - mean) * (it.bpm - mean) } / recent.size)
        return if (sd >= MIN_SD_BPM) WristVerdict.FIRE_NOW else WristVerdict.DEFER
    }
}

/**
 * One sampling run on the watch, from the phone's `query_state` until its stop (or the cap).
 * Thread-safe: heart rate and motion arrive on different sensor threads.
 */
class WristSamplingSession(
    val startedElapsed: Long,
) {
    private val lock = Any()
    private val detector = StillnessDetector(thresholdMs2 = WristRemClassifier.WRIST_THRESHOLD_MS2)
    private val heartRate = ArrayDeque<HrSample>()
    private var latestSampleElapsedMs: Long? = null

    fun addHeartRate(sample: HrSample) = synchronized(lock) {
        heartRate.addLast(sample)
        latestSampleElapsedMs = maxOf(latestSampleElapsedMs ?: Long.MIN_VALUE, sample.atElapsed)
        // Keep only what a verdict can still look at.
        while (heartRate.isNotEmpty() && heartRate.first().atElapsed < sample.atElapsed - WristRemClassifier.HR_WINDOW_MS) heartRate.removeFirst()
    }

    fun addMotion(sample: AccelSample) = synchronized(lock) { detector.add(sample) }

    /** The first verdict is sent once a full heart-rate window has been sampled. */
    fun ready(nowElapsed: Long): Boolean = nowElapsed - startedElapsed >= WristRemClassifier.HR_WINDOW_MS

    fun verdict(nowElapsed: Long, charging: Boolean): WristVerdict = synchronized(lock) {
        val latest = latestSampleElapsedMs ?: return@synchronized WristVerdict.UNKNOWN
        if (nowElapsed - latest > WristVerdicts.MAX_AGE_MS) {
            return@synchronized WristVerdict.UNKNOWN
        }
        WristRemClassifier.classify(heartRate.toList(), detector.lastMovementAt, nowElapsed, charging)
    }
}
