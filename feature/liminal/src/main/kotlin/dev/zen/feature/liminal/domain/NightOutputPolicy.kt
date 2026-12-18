package dev.zen.feature.liminal.domain

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

@Serializable
data class SilenceContract(
    val captureOnly: Boolean = false,
    val cutoffMinute: Int = 480,
    val zone: String = ZoneId.systemDefault().id,
    val version: Int = 1,
) {
    fun cutoff(wall: Long): Long {
        val local = Instant.ofEpochMilli(wall).atZone(ZoneId.of(zone))
        val target = local.toLocalDate().atStartOfDay().plusMinutes(cutoffMinute.coerceIn(0, 1439).toLong())
        val today = target.atZone(local.zone)
        return (if (today.isAfter(local)) today else target.plusDays(1).atZone(local.zone)).toInstant().toEpochMilli()
    }
}

enum class Suppression { ENDED, QUIET, SHELTER, RECORDING, CUTOFF, CALIBRATION, BUDGET, UNAVAILABLE, MUTED, DND, SENSOR, STALE }
enum class Delivery { CLAIMED, EMITTED, DELIVERY_UNCERTAIN, SKIPPED, LEGACY_ATTEMPT }

@Serializable
data class OutputReceipt(val id: String, val kind: String, val at: Long, val window: Int?, val pulse: Int?, val status: Delivery, val reason: Suppression? = null)

@Serializable
data class NightOutputs(
    val cutoffWall: Long = Long.MAX_VALUE,
    val cutoffElapsed: Long = Long.MAX_VALUE,
    val protectedUntil: Long = 0,
    val quiet: Boolean = false,
    val claimedPulses: Int = 0,
    val claimedAudioMs: Long = 0,
    val receipts: List<OutputReceipt> = emptyList(),
    val quietThrough: Long = -1,
    val recording: Boolean = false,
) {
    fun shelter(now: Long) = copy(protectedUntil = maxOf(protectedUntil, now + 720000L))
    fun resolve(id: String, status: Delivery) = copy(
        receipts = receipts.map {
            if (it.id == id && it.status == Delivery.CLAIMED) it.copy(status = status) else it
        },
    )
    fun recover() = copy(receipts = receipts.map { if (it.status == Delivery.CLAIMED) it.copy(status = Delivery.DELIVERY_UNCERTAIN) else it })
    fun record(cue: PlannedCue, reason: Suppression?, start: Long): NightOutputs {
        val id = UUID.nameUUIDFromBytes("$start:${cue.kind}:${cue.atElapsed}:${cue.windowIndex}:${cue.pulseIndex}".toByteArray()).toString()
        if (receipts.any { it.id == id }) return this
        val charge = reason == null && cue.kind == CueKind.GHOST
        val receipt = OutputReceipt(id, cue.kind.name, cue.atElapsed, cue.windowIndex, cue.pulseIndex, if (reason == null) Delivery.CLAIMED else Delivery.SKIPPED, reason)
        return copy(
            receipts = receipts + receipt,
            claimedPulses = claimedPulses + if (charge) 1 else 0,
            claimedAudioMs = claimedAudioMs + if (charge) NightOutputPolicy.GHOST_MS else 0L,
        )
    }
}

object NightOutputPolicy {
    const val GHOST_MS = 3000L
    fun reason(
        rt: NightRuntime,
        cue: PlannedCue,
        now: Long,
        wall: Long,
        matched: Boolean = true,
        unavailable: Suppression? = null,
        sensorReady: Boolean = true,
    ): Suppression? {
        val s = rt.outputs
        return when {
            rt.isFinished -> Suppression.ENDED
            rt.config.contract.captureOnly || s.quiet || cue.atElapsed <= s.quietThrough -> Suppression.QUIET
            s.recording -> Suppression.RECORDING
            minOf(now, cue.atElapsed) < s.protectedUntil -> Suppression.SHELTER
            now >= s.cutoffElapsed || wall >= s.cutoffWall || cue.atElapsed >= s.cutoffElapsed -> Suppression.CUTOFF
            !matched -> Suppression.CALIBRATION
            cue.kind == CueKind.GHOST && rt.config.singleChimeSlot != null && s.receipts.any { it.kind == "GHOST" } -> Suppression.BUDGET
            cue.kind == CueKind.GHOST && (s.claimedPulses >= 9 || s.claimedAudioMs + GHOST_MS > 30000L || (cue.windowIndex ?: 0) !in 0..2 || (cue.pulseIndex ?: 0) !in 0..2) -> Suppression.BUDGET
            rt.config.wristCue != WristCueMode.OFF || rt.config.contract.version != 1 -> Suppression.UNAVAILABLE
            unavailable != null -> unavailable
            !sensorReady -> Suppression.SENSOR
            now - cue.atElapsed !in 0..LiminalTimeline.LATE_TOLERANCE_MS -> Suppression.STALE
            else -> null
        }
    }
}

@Serializable
data class ContractRecord(val contract: SilenceContract, val cutoffWall: Long, val conditioning: Boolean, val wake: Boolean, val nod: Boolean, val planned: Int, val claimed: Int, val audioMs: Long, val quiet: Boolean)
