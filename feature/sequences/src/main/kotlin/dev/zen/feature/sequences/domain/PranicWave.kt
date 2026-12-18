package dev.zen.feature.sequences.domain

import dev.zen.core.audio.PranicWaveCue
import dev.zen.core.common.PranicWaveTiming

/** How the Organic Pranic Wave is felt (plan 0003 §1.2). */
enum class WaveModality {
    HARMONIC_AUDIO,
    HAPTIC,
    BOTH,
}

/**
 * Optional spinal breath rail for a Timed or Count stage: an ascending inhale glide, a crown
 * stillness, a descending exhale glide and a root stillness, slowing by
 * [lengtheningPctPerSixCycles] every six cycles up to [maxScaleFactor].
 */
data class PranicWaveConfig(
    val inhaleMs: Long = 10_000L,
    val crownHoldMs: Long = 2_000L,
    val exhaleMs: Long = 10_000L,
    val rootHoldMs: Long = 1_000L,
    val lengtheningPctPerSixCycles: Float = 2f,
    val maxScaleFactor: Float = 1.30f,
    val modality: WaveModality = WaveModality.HARMONIC_AUDIO,
    /** Snap this stage's carrier to its closing bowl (plan 0006 J). Off leaves free Hz. */
    val harmonicLock: Boolean = false,
) {
    val isValid: Boolean
        get() = inhaleMs in PranicWaveRules.BREATH_MS_MIN..PranicWaveRules.BREATH_MS_MAX &&
            exhaleMs in PranicWaveRules.BREATH_MS_MIN..PranicWaveRules.BREATH_MS_MAX &&
            crownHoldMs in PranicWaveRules.HOLD_MS_MIN..PranicWaveRules.HOLD_MS_MAX &&
            rootHoldMs in PranicWaveRules.HOLD_MS_MIN..PranicWaveRules.HOLD_MS_MAX &&
            lengtheningPctPerSixCycles in PranicWaveRules.LENGTHENING_PCT_MIN..PranicWaveRules.LENGTHENING_PCT_MAX &&
            maxScaleFactor in PranicWaveRules.MAX_SCALE_MIN..PranicWaveRules.MAX_SCALE_MAX

    /** Base duration of one unslowed cycle. */
    val cycleMs: Long get() = inhaleMs + crownHoldMs + exhaleMs + rootHoldMs
}

/** Ranges from plan 0003 §1.2. */
object PranicWaveRules {
    const val BREATH_MS_MIN = 2_000L
    const val BREATH_MS_MAX = 30_000L
    const val HOLD_MS_MIN = 0L
    const val HOLD_MS_MAX = 15_000L
    const val LENGTHENING_PCT_MIN = 0f
    const val LENGTHENING_PCT_MAX = 5f
    const val MAX_SCALE_MIN = 1f
    const val MAX_SCALE_MAX = 1.30f
}

fun PranicWaveConfig.sanitized(): PranicWaveConfig = copy(
    inhaleMs = inhaleMs.coerceIn(PranicWaveRules.BREATH_MS_MIN, PranicWaveRules.BREATH_MS_MAX),
    crownHoldMs = crownHoldMs.coerceIn(PranicWaveRules.HOLD_MS_MIN, PranicWaveRules.HOLD_MS_MAX),
    exhaleMs = exhaleMs.coerceIn(PranicWaveRules.BREATH_MS_MIN, PranicWaveRules.BREATH_MS_MAX),
    rootHoldMs = rootHoldMs.coerceIn(PranicWaveRules.HOLD_MS_MIN, PranicWaveRules.HOLD_MS_MAX),
    lengtheningPctPerSixCycles = lengtheningPctPerSixCycles.coerceIn(PranicWaveRules.LENGTHENING_PCT_MIN, PranicWaveRules.LENGTHENING_PCT_MAX),
    maxScaleFactor = maxScaleFactor.coerceIn(PranicWaveRules.MAX_SCALE_MIN, PranicWaveRules.MAX_SCALE_MAX),
)

fun PranicWaveConfig.toTiming(): PranicWaveTiming = PranicWaveTiming(
    inhaleMs = inhaleMs,
    crownHoldMs = crownHoldMs,
    exhaleMs = exhaleMs,
    rootHoldMs = rootHoldMs,
    lengtheningPctPerSixCycles = lengtheningPctPerSixCycles,
    maxScaleFactor = maxScaleFactor,
)

fun PranicWaveConfig.toCue(): PranicWaveCue = PranicWaveCue(
    timing = toTiming(),
    tone = modality != WaveModality.HAPTIC,
    haptics = modality != WaveModality.HARMONIC_AUDIO,
)

/** The stage's breath rail, if any (Timed and Count stages only). */
val StageSpec.waveConfig: PranicWaveConfig?
    get() = when (this) {
        is StageSpec.Timed -> wave
        is StageSpec.Count -> wave
        is StageSpec.OpenHorizon -> null
        is StageSpec.Rounds -> null
    }

/** True when this Count stage advances one bead per completed wave cycle. */
val StageSpec.countsFromWave: Boolean get() = this is StageSpec.Count && wave != null && autoCountFromWave

/** Sets (or clears) the wave of a Timed/Count stage; OpenHorizon stages never carry one. Clearing it also turns off `autoCountFromWave`. */
fun StageSpec.withWave(wave: PranicWaveConfig?): StageSpec = when (this) {
    is StageSpec.Timed -> copy(wave = wave)
    is StageSpec.Count -> copy(wave = wave, autoCountFromWave = autoCountFromWave && wave != null)
    is StageSpec.OpenHorizon -> this
    is StageSpec.Rounds -> this
}

/** One-tap starting points for the Spec sheet; choosing one keeps the stage's modality. */
enum class WavePreset(
    val inhaleMs: Long,
    val crownHoldMs: Long,
    val exhaleMs: Long,
    val rootHoldMs: Long,
    val lengtheningPctPerSixCycles: Float,
) {
    GENTLE(6_000L, 1_000L, 6_000L, 1_000L, 1f),
    KRIYA(10_000L, 2_000L, 10_000L, 1_000L, 2f),
    DEEP(15_000L, 3_000L, 15_000L, 2_000L, 2f),
    ;

    fun applyTo(config: PranicWaveConfig): PranicWaveConfig = config.copy(
        inhaleMs = inhaleMs,
        crownHoldMs = crownHoldMs,
        exhaleMs = exhaleMs,
        rootHoldMs = rootHoldMs,
        lengtheningPctPerSixCycles = lengtheningPctPerSixCycles,
    )

    fun matches(config: PranicWaveConfig): Boolean = applyTo(config) == config

    companion object {
        fun of(config: PranicWaveConfig): WavePreset? = entries.firstOrNull { it.matches(config) }
    }
}
