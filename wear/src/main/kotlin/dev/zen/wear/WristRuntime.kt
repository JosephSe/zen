package dev.zen.wear

import android.content.Context
import android.media.AudioAttributes
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.glyphEffect
import dev.zen.core.wrist.GmsWristLink
import dev.zen.core.wrist.WristHandshakeAck
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristPracticeReceipt
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTapResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/** Process-wide watch state shared by the screen and the services. */
object WristRuntime {
    /** Fire-and-forget sends that outlive the caller (a listener callback, a click). */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** One status notice shown briefly on the watch face; carried here so recreation never re-flashes an old one. */
    sealed class WristNotice(
        val atElapsed: Long,
    ) {
        class Tap(
            val result: WristTapResult,
            atElapsed: Long,
        ) : WristNotice(atElapsed)

        class Unreachable(
            atElapsed: Long,
        ) : WristNotice(atElapsed)
    }

    private val _notice = MutableStateFlow<WristNotice?>(null)
    val notice: StateFlow<WristNotice?> = _notice.asStateFlow()

    private val _armed = MutableStateFlow(false)

    /** The night service runs, so the phone's sampling requests always find it. */
    val armed: StateFlow<Boolean> = _armed.asStateFlow()

    private val _pendingTap = MutableStateFlow(false)

    /** Bounded max-1 in-flight practice input waiting for a phone receipt. */
    val pendingTap: StateFlow<Boolean> = _pendingTap.asStateFlow()

    private val _handshake = MutableStateFlow<WristHandshakeAck?>(null)
    val handshake: StateFlow<WristHandshakeAck?> = _handshake.asStateFlow()

    @Volatile private var link: WristLink? = null

    fun link(context: Context): WristLink = link ?: synchronized(this) {
        link ?: GmsWristLink(context.applicationContext, WristProtocol.PHONE_CAPABILITY).also { link = it }
    }

    fun markTapPending(): Boolean {
        if (_pendingTap.value) return false
        _pendingTap.value = true
        return true
    }

    fun onHandshakeAck(ack: WristHandshakeAck) {
        _handshake.value = ack
    }

    fun mapReceiptToTapResult(receipt: WristPracticeReceipt): WristTapResult {
        WristTapResult.entries.firstOrNull { it.name == receipt.detail }?.let { return it }
        return when (receipt.detail) {
            "STAGE_ADVANCED", "StageComplete" -> WristTapResult.STAGE_COMPLETE
            "COUNTED", "Bead" -> WristTapResult.BEAD
            "Milestone" -> WristTapResult.MILESTONE
            else -> WristTapResult.IGNORED
        }
    }

    fun onPracticeReceipt(receipt: WristPracticeReceipt, atElapsed: Long = SystemClock.elapsedRealtime()) {
        _pendingTap.value = false
        _notice.value = WristNotice.Tap(mapReceiptToTapResult(receipt), atElapsed)
    }

    fun onTapResult(result: WristTapResult, atElapsed: Long = SystemClock.elapsedRealtime()) {
        _pendingTap.value = false
        _notice.value = WristNotice.Tap(result, atElapsed)
    }

    fun onPhoneUnreachable(atElapsed: Long = SystemClock.elapsedRealtime()) {
        _pendingTap.value = false
        _notice.value = WristNotice.Unreachable(atElapsed)
    }

    internal fun clearNotice() {
        _pendingTap.value = false
        _notice.value = null
    }

    fun setArmed(armed: Boolean) {
        _armed.value = armed
    }

    fun isCharging(context: Context): Boolean = context.getSystemService(BatteryManager::class.java)?.isCharging == true
}

/** Plays [WristFeedback] pulses: low-tick primitives where supported, short one-shots otherwise. */
class WristVibes(
    context: Context,
) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    /** True only when the motor supports subtle Ghost/feather cues (low-tick or amplitude control). */
    fun supportsFeatherCues(): Boolean {
        val motor = vibrator?.takeIf { it.hasVibrator() } ?: return false
        val supportsLowTick =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                motor.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
        return supportsLowTick || motor.hasAmplitudeControl()
    }

    fun supportsGlyphs() = vibrator?.hasAmplitudeControl() == true

    fun glyph(tag: PhenomenonTag) {
        val motor = vibrator?.takeIf { supportsGlyphs() } ?: return
        val effect = motor.glyphEffect(tag) ?: return
        if (Build.VERSION.SDK_INT >= 33) {
            motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            motor.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
        }
    }

    /**
     * Plays Ghost/feather cues only on capable hardware (plan 0004 §5, U3.3). Returns `false` without
     * vibrating if neither `PRIMITIVE_LOW_TICK` nor amplitude control is supported.
     */
    fun playFeather(pulses: List<WristPulse>): Boolean {
        if (pulses.isEmpty() || !supportsFeatherCues()) return false
        play(pulses)
        return true
    }

    fun play(pulses: List<WristPulse>) {
        val motor = vibrator?.takeIf { it.hasVibrator() } ?: return
        if (pulses.isEmpty()) return
        val effect =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && motor.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                VibrationEffect.startComposition().apply {
                    pulses.forEach { addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, it.scale, it.delayMs) }
                }.compose()
            } else {
                val timings = pulses.flatMap { listOf(it.delayMs.toLong(), it.fallbackMs) }.toLongArray()
                val amplitudes = pulses.flatMap { listOf(0, (it.scale * MAX_AMPLITUDE).toInt().coerceIn(1, MAX_AMPLITUDE)) }.toIntArray()
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            }
        motor.vibrateAsAlarm(effect)
    }

    /** Alarm usage, as on the phone: Bedtime mode and Do Not Disturb mute unlabelled vibrations. */
    private fun Vibrator.vibrateAsAlarm(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private companion object {
        const val MAX_AMPLITUDE = 255
    }
}
