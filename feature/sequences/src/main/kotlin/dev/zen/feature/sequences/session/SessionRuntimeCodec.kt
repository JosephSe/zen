package dev.zen.feature.sequences.session

import dev.zen.core.audio.ResonanceDescriptor
import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputSource
import dev.zen.core.common.PracticeReceipt
import dev.zen.core.common.ReceiptLedger
import dev.zen.core.common.ReceiptStatus
import dev.zen.core.common.SourceReceiptState
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.GroundSession
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionPlan
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.WaveModality
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.milliseconds

/**
 * Versioned JSON for `active_session.preferences_pb` (`ActiveSessionSnapshot.payloadJson`). The
 * plan is embedded so a restore after process death never depends on Room or later edits.
 * Fields added later (the K1 Pranic Wave) have defaults, so older snapshots still decode.
 */
object SessionRuntimeCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encode(runtime: SessionRuntime): String = json.encodeToString(RuntimeDto.serializer(), runtime.toDto())

    /** `null` for a payload this build cannot read (corrupt or from an incompatible version). */
    fun decode(payload: String): SessionRuntime? = runCatching { json.decodeFromString(RuntimeDto.serializer(), payload) }
        .mapCatching { dto -> dto.toDomain() }
        .getOrNull()

    /** Per-stage outcomes for `session_log.stages_json`. */
    fun encodeStageOutcomes(runtime: SessionRuntime): String = json.encodeToString(
        StageOutcomesDto.serializer(),
        StageOutcomesDto(
            runtime.plan.stages.mapIndexed { index, stage ->
                StageOutcomeDto(
                    index = index,
                    name = stage.name,
                    kind = stage.spec.kind.name,
                    outcome =
                    when (index) {
                        in runtime.completedStages -> "COMPLETED"
                        in runtime.skippedStages -> "SKIPPED"
                        else -> "NOT_REACHED"
                    },
                )
            },
        ),
    )

    private const val VERSION = 1

    @Serializable
    private data class BellDto(
        val sound: String,
        val strikes: Int,
        val vibrate: Boolean,
        val earsSealed: Boolean,
    )

    @Serializable
    private data class WaveDto(
        val inhaleMs: Long,
        val crownHoldMs: Long,
        val exhaleMs: Long,
        val rootHoldMs: Long,
        val lengtheningPct: Float,
        val maxScale: Float,
        val modality: String,
        val harmonicLock: Boolean = false,
    )

    @Serializable
    private data class StageDto(
        val id: Long,
        val name: String,
        val kind: String,
        val durationMs: Long = 0L,
        val targetCount: Int = 0,
        val milestoneEvery: Int = 0,
        val minIntervalMs: Long = 0L,
        val horizonBell: BellDto? = null,
        val endBell: BellDto,
        val wave: WaveDto? = null,
        val autoCountFromWave: Boolean = false,
        val shortCount: Int? = null,
        val deepCount: Int? = null,
    )

    @Serializable
    private data class PlanDto(
        val sequenceId: Long,
        val sequenceName: String,
        val stages: List<StageDto>,
        val prepMs: Long,
        val startBell: BellDto?,
        val finalBell: BellDto,
        val depth: String = DEPTH_DAILY,
        val bridgeChoice: String? = null,
        val tailResonance: Boolean = false,
    )

    @Serializable
    private data class ReceiptDto(
        val protocolVersion: Int = PracticeInput.CURRENT_PROTOCOL_VERSION,
        val practiceToken: String,
        val eventId: String,
        val source: String,
        val sourceSequence: Long,
        val status: String,
        val detail: String? = null,
        val timingUncertain: Boolean = false,
    )

    @Serializable
    private data class SourceReceiptDto(
        val source: String,
        val highWaterSeq: Long,
        val lastEventId: String,
        val lastReceipt: ReceiptDto,
    )

    @Serializable
    private data class RuntimeDto(
        val version: Int = VERSION,
        val plan: PlanDto,
        val cursor: String,
        val index: Int = 0,
        val currentCount: Int = 0,
        val lastCountTapElapsed: Long? = null,
        val lastManualTapActiveMs: Long? = null,
        val horizonReached: Boolean = false,
        val waveCyclesCounted: Int = 0,
        val startedWall: Long,
        val cursorStartedElapsed: Long,
        val pausedAtElapsed: Long? = null,
        val cursorPausedMs: Long = 0L,
        val accumulatedMeditatedMs: Long = 0L,
        val completedStages: List<Int> = emptyList(),
        val skippedStages: List<Int> = emptyList(),
        val totalBreathsCounted: Int = 0,
        val transitionSeq: Int = 0,
        val outcome: String? = null,
        val receiptStates: List<SourceReceiptDto> = emptyList(),
        val claimedOutputSeq: Int? = null,
        val resonance: ResonanceDescriptor? = null,
        val arrival: ArrivalPreludePlan? = null,
        val arrivalConsumed: Boolean = false,
        val ground: GroundSession? = null,
        val beadGapsDs: List<Int> = emptyList(),
        val tailUntilElapsed: Long? = null,
    )

    @Serializable
    private data class StageOutcomesDto(
        val stages: List<StageOutcomeDto>,
    )

    @Serializable
    private data class StageOutcomeDto(
        val index: Int,
        val name: String,
        val kind: String,
        val outcome: String,
    )

    private fun Bell.toDto() = BellDto(soundId, strikes, vibrate, earsSealed)

    private fun BellDto.toDomain() = Bell(sound, strikes, vibrate, earsSealed)

    private fun PranicWaveConfig.toDto() = WaveDto(inhaleMs, crownHoldMs, exhaleMs, rootHoldMs, lengtheningPctPerSixCycles, maxScaleFactor, modality.name, harmonicLock)

    private fun WaveDto.toDomain() = PranicWaveConfig(
        inhaleMs = inhaleMs,
        crownHoldMs = crownHoldMs,
        exhaleMs = exhaleMs,
        rootHoldMs = rootHoldMs,
        lengtheningPctPerSixCycles = lengtheningPct,
        maxScaleFactor = maxScale,
        modality = runCatching { WaveModality.valueOf(modality) }.getOrDefault(WaveModality.HARMONIC_AUDIO),
        harmonicLock = harmonicLock,
    )

    private fun Stage.toDto(): StageDto = when (val spec = spec) {
        is StageSpec.Timed ->
            StageDto(
                id.value,
                name,
                KIND_TIMED,
                durationMs = spec.duration.inWholeMilliseconds,
                endBell = endBell.toDto(),
                wave = spec.wave?.toDto(),
            )

        is StageSpec.Count ->
            StageDto(
                id.value,
                name,
                KIND_COUNT,
                targetCount = spec.targetCount,
                milestoneEvery = spec.milestoneEvery,
                minIntervalMs = spec.minIntervalMs,
                endBell = endBell.toDto(),
                wave = spec.wave?.toDto(),
                autoCountFromWave = spec.autoCountFromWave,
                shortCount = spec.shortCount,
                deepCount = spec.deepCount,
            )

        // Plans unroll Repeat blocks before they are snapshotted; a stray one is kept as one timed stage.
        is StageSpec.Rounds ->
            StageDto(
                id.value,
                name,
                KIND_TIMED,
                durationMs = spec.totalDuration.inWholeMilliseconds,
                endBell = endBell.toDto(),
            )

        is StageSpec.OpenHorizon ->
            StageDto(
                id.value,
                name,
                KIND_OPEN,
                durationMs = spec.minimumDuration.inWholeMilliseconds,
                horizonBell = spec.horizonBell?.toDto(),
                endBell = endBell.toDto(),
            )
    }

    private fun StageDto.toDomain(): Stage {
        val spec =
            when (kind) {
                KIND_TIMED -> StageSpec.Timed(durationMs.milliseconds, wave?.toDomain())
                KIND_COUNT -> StageSpec.Count(targetCount, milestoneEvery, minIntervalMs, wave?.toDomain(), autoCountFromWave, shortCount, deepCount)
                KIND_OPEN -> StageSpec.OpenHorizon(durationMs.milliseconds, horizonBell?.toDomain())
                else -> error("Unknown stage kind $kind")
            }
        return Stage(StageId(id), name, spec, endBell.toDomain())
    }

    private fun SessionRuntime.toDto(): RuntimeDto {
        val inStage = cursor as? RuntimeCursor.InStage
        return RuntimeDto(
            plan =
            PlanDto(
                sequenceId = plan.sequenceId.value,
                sequenceName = plan.sequenceName,
                stages = plan.stages.map { it.toDto() },
                prepMs = plan.prepMs,
                startBell = plan.startBell?.toDto(),
                finalBell = plan.finalBell.toDto(),
                depth = plan.depth.name,
                bridgeChoice = plan.bridgeChoice,
                tailResonance = plan.tailResonance,
            ),
            cursor =
            when (cursor) {
                RuntimeCursor.Preparing -> CURSOR_PREPARING
                is RuntimeCursor.InStage -> CURSOR_IN_STAGE
                RuntimeCursor.Finished -> CURSOR_FINISHED
                is RuntimeCursor.Tail -> CURSOR_TAIL
            },
            index = inStage?.index ?: 0,
            currentCount = inStage?.currentCount ?: 0,
            lastCountTapElapsed = inStage?.lastCountTapElapsed,
            lastManualTapActiveMs = inStage?.lastManualTapActiveMs,
            horizonReached = inStage?.horizonReached ?: false,
            waveCyclesCounted = inStage?.waveCyclesCounted ?: 0,
            startedWall = startedWall,
            cursorStartedElapsed = cursorStartedElapsed,
            pausedAtElapsed = pausedAtElapsed,
            cursorPausedMs = cursorPausedMs,
            accumulatedMeditatedMs = accumulatedMeditatedMs,
            completedStages = completedStages.sorted(),
            skippedStages = skippedStages.sorted(),
            totalBreathsCounted = totalBreathsCounted,
            transitionSeq = transitionSeq,
            outcome = outcome?.name,
            receiptStates = receiptLedger.toDtoList(),
            claimedOutputSeq = claimedOutputSeq,
            resonance = resonance,
            arrival = arrival,
            arrivalConsumed = arrivalConsumed,
            ground = ground,
            beadGapsDs = beadGapsDs,
            tailUntilElapsed = (cursor as? RuntimeCursor.Tail)?.untilElapsed,
        )
    }

    private fun ReceiptLedger.toDtoList(): List<SourceReceiptDto> = bySource.entries.map { (source, state) ->
        SourceReceiptDto(
            source = source.name,
            highWaterSeq = state.highWaterSeq,
            lastEventId = state.lastEventId,
            lastReceipt =
            with(state.lastReceipt) {
                ReceiptDto(
                    protocolVersion = protocolVersion,
                    practiceToken = practiceToken,
                    eventId = eventId,
                    source = this.source.name,
                    sourceSequence = sourceSequence,
                    status = status.name,
                    detail = detail,
                    timingUncertain = timingUncertain,
                )
            },
        )
    }

    private fun List<SourceReceiptDto>.toReceiptLedger(): ReceiptLedger {
        if (isEmpty()) return ReceiptLedger()
        val mapped =
            mapNotNull { dto ->
                val src = runCatching { PracticeInputSource.valueOf(dto.source) }.getOrNull() ?: return@mapNotNull null
                val receiptSrc = runCatching { PracticeInputSource.valueOf(dto.lastReceipt.source) }.getOrNull() ?: src
                val status = runCatching { ReceiptStatus.valueOf(dto.lastReceipt.status) }.getOrDefault(ReceiptStatus.IGNORED)
                src to
                    SourceReceiptState(
                        highWaterSeq = dto.highWaterSeq,
                        lastEventId = dto.lastEventId,
                        lastReceipt =
                        PracticeReceipt(
                            protocolVersion = dto.lastReceipt.protocolVersion,
                            practiceToken = dto.lastReceipt.practiceToken,
                            eventId = dto.lastReceipt.eventId,
                            source = receiptSrc,
                            sourceSequence = dto.lastReceipt.sourceSequence,
                            status = status,
                            detail = dto.lastReceipt.detail,
                            timingUncertain = dto.lastReceipt.timingUncertain,
                        ),
                    )
            }.toMap()
        return ReceiptLedger(mapped)
    }

    private fun RuntimeDto.toDomain(): SessionRuntime {
        require(version == VERSION) { "Unsupported snapshot version $version" }
        val sessionPlan =
            SessionPlan(
                sequenceId = SequenceId(plan.sequenceId),
                sequenceName = plan.sequenceName,
                stages = plan.stages.map { it.toDomain() },
                prepDuration = plan.prepMs.milliseconds,
                startBell = plan.startBell?.toDomain(),
                finalBell = plan.finalBell.toDomain(),
                depth = runCatching { SadhanaDepth.valueOf(plan.depth) }.getOrDefault(SadhanaDepth.DAILY),
                bridgeChoice = plan.bridgeChoice,
                tailResonance = plan.tailResonance,
            )
        val runtimeCursor =
            when (cursor) {
                CURSOR_PREPARING -> RuntimeCursor.Preparing

                CURSOR_FINISHED -> RuntimeCursor.Finished

                CURSOR_TAIL -> RuntimeCursor.Tail(tailUntilElapsed ?: cursorStartedElapsed)

                CURSOR_IN_STAGE -> {
                    require(index in sessionPlan.stages.indices) { "Stage index out of range" }
                    RuntimeCursor.InStage(
                        index = index,
                        currentCount = currentCount,
                        lastCountTapElapsed = lastCountTapElapsed,
                        lastManualTapActiveMs = lastManualTapActiveMs,
                        horizonReached = horizonReached,
                        waveCyclesCounted = waveCyclesCounted,
                    )
                }

                else -> error("Unknown cursor $cursor")
            }
        return SessionRuntime(
            plan = sessionPlan,
            cursor = runtimeCursor,
            startedWall = startedWall,
            cursorStartedElapsed = cursorStartedElapsed,
            pausedAtElapsed = pausedAtElapsed,
            cursorPausedMs = cursorPausedMs,
            accumulatedMeditatedMs = accumulatedMeditatedMs,
            completedStages = completedStages.toSet(),
            skippedStages = skippedStages.toSet(),
            totalBreathsCounted = totalBreathsCounted,
            transitionSeq = transitionSeq,
            outcome = outcome?.let { SessionOutcome.valueOf(it) },
            receiptLedger = receiptStates.toReceiptLedger(),
            claimedOutputSeq = claimedOutputSeq,
            resonance = resonance,
            arrival = arrival,
            arrivalConsumed = arrivalConsumed,
            ground = ground,
            beadGapsDs = beadGapsDs,
        )
    }

    private const val KIND_TIMED = "TIMED"
    private const val KIND_COUNT = "COUNT"
    private const val KIND_OPEN = "OPEN_HORIZON"
    private const val DEPTH_DAILY = "DAILY"
    private const val CURSOR_PREPARING = "PREPARING"
    private const val CURSOR_IN_STAGE = "IN_STAGE"
    private const val CURSOR_FINISHED = "FINISHED"
    private const val CURSOR_TAIL = "TAIL"
}
