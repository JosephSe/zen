package dev.zen.core.audio

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Eyes-closed tactile vocabulary. Every call is fire-and-forget and returns immediately. */
interface HapticCuePlayer {
    /** Subtle wooden mala-bead click per counted breath. */
    fun beadTick()

    /** Double tick on milestone counts (e.g. every 12th breath). */
    fun milestoneTick()

    /** Slow rise for `HoldToConfirmButton` progress. */
    fun holdRamp()

    /** Gentle 250 ms pulse with a bell strike. */
    fun bellPulse()

    /** 2 s Jyoti-safe swell for transitions felt with ears sealed. */
    fun jyotiSwell()

    /** Pranic Wave haptic sync: a gentle swell rising over an inhale ([rising]) or ebbing over an exhale. */
    fun breathWave(durationMs: Long, rising: Boolean)

    fun cancel()
}

@Singleton
class HapticCuePlayerImpl
@Inject
constructor(
    @ApplicationContext context: Context,
) : HapticCuePlayer {
    private val vibrator: Vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val attributes: VibrationAttributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)

    private val supportsLowTick = supports(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
    private val supportsSlowRise = supports(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE)

    override fun beadTick() = vibrate(
        if (supportsLowTick) {
            VibrationEffect
                .startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, HapticPatterns.BEAD_TICK_SCALE)
                .compose()
        } else {
            HapticPatterns.beadTickFallback.toEffect()
        },
    )

    override fun milestoneTick() = vibrate(
        if (supportsLowTick) {
            VibrationEffect
                .startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, HapticPatterns.MILESTONE_FIRST_SCALE)
                .addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    HapticPatterns.MILESTONE_SECOND_SCALE,
                    HapticPatterns.MILESTONE_GAP_MS,
                ).compose()
        } else {
            HapticPatterns.milestoneTickFallback.toEffect()
        },
    )

    override fun holdRamp() = vibrate(
        if (supportsSlowRise) {
            VibrationEffect
                .startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, HapticPatterns.HOLD_RAMP_SCALE)
                .compose()
        } else {
            HapticPatterns.holdRampFallback.toEffect()
        },
    )

    override fun bellPulse() = vibrate(HapticPatterns.bellPulse.toEffect())

    override fun jyotiSwell() = vibrate(HapticPatterns.jyotiSwell.toEffect())

    override fun breathWave(durationMs: Long, rising: Boolean) {
        if (durationMs > 0L) vibrate(HapticPatterns.breathWave(durationMs, rising).toEffect())
    }

    override fun cancel() = vibrator.cancel()

    private fun vibrate(effect: VibrationEffect) {
        if (vibrator.hasVibrator()) vibrator.vibrate(effect, attributes)
    }

    private fun supports(primitive: Int): Boolean = vibrator.hasVibrator() && vibrator.areAllPrimitivesSupported(primitive)

    private fun Waveform.toEffect(): VibrationEffect = VibrationEffect.createWaveform(timingsMs, amplitudes, -1)
}
