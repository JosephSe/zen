package dev.zen.feature.liminal.domain

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import dev.zen.core.common.BuildConfig as Trials

/**
 * The only night-plan constructor (plan 0006 §1). Sanctum and Night Setup both call [build]
 * so profile, protocol, placement, permissions, wrist policy, conditioning, budget and cutoff
 * cannot drift apart.
 */
object NightPlans {
    /** Apply trial policy only when creating a plan. Restored runtimes keep their saved slot. */
    fun slotForNewNight(slot: Int): Int = if (Trials.LATE_CHIME) slot.coerceIn(0, 2) else 0

    fun build(
        mode: LiminalMode,
        profile: AcousticProfile,
        placement: PlacementMode,
        silenceGate: Duration,
        voiceRecall: Boolean,
        micGranted: Boolean,
        glyphs: Boolean,
        wristGate: Boolean,
        wristAllowed: Boolean,
        wristCue: WristCueMode,
        pulses: Int,
        conditioning: Boolean,
        captureOnly: Boolean,
        cutoffMinute: Int,
        windows: Int,
        chimeSlot: Int?,
        returnPolicy: ReturnAnchorPolicy = ReturnAnchorPolicy(),
        bridge: NightBridgeSelection? = null,
        zone: String? = null,
    ): LiminalConfig {
        val silent = captureOnly || wristCue != WristCueMode.OFF
        val one = !silent && mode == LiminalMode.PASSIVE_TLR && chimeSlot != null && windows <= 1
        val contract = if (zone.isNullOrBlank()) {
            SilenceContract(silent, cutoffMinute)
        } else {
            SilenceContract(silent, cutoffMinute, zone)
        }
        return LiminalConfig(
            mode = mode,
            profile = profile,
            silenceGate = silenceGate,
            placementMode = placement,
            voiceRecall = voiceRecall && micGranted,
            glyphs = glyphs,
            wristGate = wristAllowed && wristGate,
            wristCue = wristCue,
            cueWindowCount = when {
                one -> 1
                else -> windows.coerceIn(1, 3)
            },
            ladderPulsesPerWindow = if (silent || one) 1 else pulses.coerceIn(1, 3),
            runBedtimeConditioning = !silent && !one && conditioning && mode == LiminalMode.PASSIVE_TLR,
            contract = contract,
            singleChimeSlot = if (one) slotForNewNight(chimeSlot) else null,
            returnPolicy = if (mode == LiminalMode.WBTB_CANWILD) returnPolicy else ReturnAnchorPolicy(),
            bridge = bridge,
        )
    }

    fun gate(minutes: Int): Duration = minutes.takeIf { it > 0 }?.minutes ?: LiminalConfig.DEFAULT_SILENCE_GATE
}
