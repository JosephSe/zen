package dev.zen.core.audio

import android.content.Context
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.glyphEffect
import javax.inject.Inject
import javax.inject.Singleton

/** Runtime actuator capability snapshot (plan 0004 §3.8). */
data class HapticCapabilities(
    val hasVibrator: Boolean = true,
    val hasAmplitudeControl: Boolean = true,
    val supportsLowTick: Boolean = true,
    val supportsSlowRise: Boolean = true,
) {
    /** Feather/graduated cues require either primitive support or amplitude control. */
    val supportsFeatherCues: Boolean
        get() = hasVibrator && (supportsLowTick || hasAmplitudeControl)
}

/** Eyes-closed tactile vocabulary (plan 0004 §3.8). Every call is fire-and-forget and returns immediately. */
interface HapticCuePlayer {
    val capabilities: HapticCapabilities
        get() = HapticCapabilities()

    /** H1: Subtle wooden mala-bead click per counted breath / durable acceptance. */
    fun beadTick()

    fun glyph(tag: PhenomenonTag) = Unit

    /** H2: Double tick on milestone counts (e.g. every 12th breath). */
    fun milestoneTick()

    /** H3: Armed / ready swell. */
    fun armedReady() = Unit

    /** H4: Paused / shelter engaged double tick (180 ms gap). */
    fun pausedCue() = milestoneTick()

    /** H9: Slow rise for `HoldToConfirmButton` progress. */
    fun holdRamp()

    /** Zero-photon mala quarter: 160 ms lead, then [pulses] soft ticks. Does not count a bead. */
    fun whisper(pulses: Int) = Unit

    /** Stop or slot change. Silent when the caller decides a re-tap should not fire. */
    fun detent() = Unit

    /** After a durable write. Distinct from [beadTick]. */
    fun receipt() = beadTick()

    /** Memo open, then seal. */
    fun apertureOpen() = memoListening()

    fun apertureSeal() = memoRetained()

    /** 1.5 s hold: rise, commit click, or early release. */
    fun covenantRise() = holdRamp()

    fun covenantCommit() = Unit

    fun covenantRelease() = Unit

    /** Gentle 250 ms pulse with a bell strike. */
    fun bellPulse()

    /** H5: 2 s Jyoti-safe swell for transitions felt with ears sealed. */
    fun jyotiSwell()

    /** H6: Explicit action unavailable triple tick. */
    fun unavailableCue() = Unit

    /** H7: Memo listening double feather tick. */
    fun memoListening() = milestoneTick()

    /** H8: Memo retained single feather tick. */
    fun memoRetained() = beadTick()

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
    private val touchAttributes: VibrationAttributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
    private val alarmAttributes: VibrationAttributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)

    private val supportsLowTick = supports(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
    private val supportsSlowRise = supports(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE)

    override val capabilities: HapticCapabilities =
        HapticCapabilities(
            hasVibrator = vibrator.hasVibrator(),
            hasAmplitudeControl = vibrator.hasAmplitudeControl(),
            supportsLowTick = supportsLowTick,
            supportsSlowRise = supportsSlowRise,
        )

    override fun glyph(tag: PhenomenonTag) {
        vibrator.glyphEffect(tag)?.let(::vibrateTouch)
    }

    override fun beadTick() = vibrateTouch(
        if (supportsLowTick) {
            VibrationEffect
                .startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, HapticPatterns.BEAD_TICK_SCALE)
                .compose()
        } else {
            HapticPatterns.beadTickFallback.toEffect()
        },
    )

    override fun milestoneTick() = vibrateTouch(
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

    override fun armedReady() {
        if (!capabilities.supportsFeatherCues) return
        vibrateAlarm(HapticPatterns.armedSwell.toEffect())
    }

    override fun pausedCue() = vibrateTouch(
        if (supportsLowTick) {
            VibrationEffect
                .startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, HapticPatterns.PAUSED_SCALE)
                .addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    HapticPatterns.PAUSED_SCALE,
                    HapticPatterns.PAUSED_GAP_MS,
                ).compose()
        } else {
            HapticPatterns.pausedFallback.toEffect()
        },
    )

    override fun detent() = primitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.35f)

    override fun receipt() {
        if (supports(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
            primitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.58f)
        } else {
            beadTick()
        }
    }

    override fun apertureOpen() {
        if (!supports(VibrationEffect.Composition.PRIMITIVE_TICK)) return memoListening()
        vibrateTouch(
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.50f, 0)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.50f, 90)
                .compose(),
        )
    }

    override fun apertureSeal() = if (supportsLowTick) primitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.65f) else memoRetained()

    override fun covenantRise() = primitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.45f)

    override fun covenantCommit() = primitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.75f)

    override fun covenantRelease() = primitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.20f)

    private fun primitive(id: Int, scale: Float) {
        if (!supports(id)) return
        vibrateTouch(VibrationEffect.startComposition().addPrimitive(id, scale, 0).compose())
    }

    override fun whisper(pulses: Int) {
        if (pulses !in 1..4 || !supportsLowTick) return
        val composition = VibrationEffect.startComposition()
        repeat(pulses) { index ->
            composition.addPrimitive(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                0.26f,
                if (index == 0) 160 else 180,
            )
        }
        vibrateTouch(composition.compose())
    }

    override fun holdRamp() = vibrateTouch(
        if (supportsSlowRise) {
            VibrationEffect
                .startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, HapticPatterns.HOLD_RAMP_SCALE)
                .compose()
        } else {
            HapticPatterns.holdRampFallback.toEffect()
        },
    )

    override fun bellPulse() = vibrateAlarm(HapticPatterns.bellPulse.toEffect())

    override fun jyotiSwell() = vibrateAlarm(HapticPatterns.jyotiSwell.toEffect())

    override fun unavailableCue() = vibrateTouch(
        if (supportsLowTick) {
            VibrationEffect
                .startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, HapticPatterns.UNAVAILABLE_SCALE)
                .addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    HapticPatterns.UNAVAILABLE_SCALE,
                    HapticPatterns.UNAVAILABLE_GAP_MS,
                ).addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    HapticPatterns.UNAVAILABLE_SCALE,
                    HapticPatterns.UNAVAILABLE_GAP_MS,
                ).compose()
        } else {
            HapticPatterns.unavailableFallback.toEffect()
        },
    )

    override fun memoListening() {
        if (!capabilities.supportsFeatherCues) return
        vibrateTouch(
            if (supportsLowTick) {
                VibrationEffect
                    .startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, HapticPatterns.MEMO_LISTENING_SCALE)
                    .addPrimitive(
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                        HapticPatterns.MEMO_LISTENING_SCALE,
                        HapticPatterns.MEMO_LISTENING_GAP_MS,
                    ).compose()
            } else {
                HapticPatterns.memoListeningFallback.toEffect()
            },
        )
    }

    override fun memoRetained() {
        if (!capabilities.supportsFeatherCues) return
        vibrateTouch(
            if (supportsLowTick) {
                VibrationEffect
                    .startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, HapticPatterns.MEMO_RETAINED_SCALE)
                    .compose()
            } else {
                HapticPatterns.memoRetainedFallback.toEffect()
            },
        )
    }

    override fun breathWave(durationMs: Long, rising: Boolean) {
        if (durationMs > 0L) vibrateAlarm(HapticPatterns.breathWave(durationMs, rising).toEffect(), durationMs)
    }

    override fun cancel() {
        ZenVibration.mark(0)
        vibrator.cancel()
    }

    private fun vibrateTouch(effect: VibrationEffect) {
        if (vibrator.hasVibrator()) {
            ZenVibration.mark(1000)
            vibrator.vibrate(effect, touchAttributes)
        }
    }

    private fun vibrateAlarm(effect: VibrationEffect, durationMs: Long = 2000L) {
        if (vibrator.hasVibrator()) {
            ZenVibration.mark(durationMs)
            vibrator.vibrate(effect, alarmAttributes)
        }
    }

    private fun supports(primitive: Int): Boolean = vibrator.hasVibrator() && vibrator.areAllPrimitivesSupported(primitive)

    private fun Waveform.toEffect(): VibrationEffect = VibrationEffect.createWaveform(timingsMs, amplitudes, -1)
}

/** Excludes actuator motion from foreground observations without polling private device APIs. */
object ZenVibration {
    @Volatile private var until = 0L

    internal fun mark(duration: Long) {
        until = SystemClock.elapsedRealtime() + (if (duration < 0) 1000L else duration.coerceAtMost(60_000))
    }

    fun activeAt(elapsed: Long): Boolean = elapsed <= until
}
