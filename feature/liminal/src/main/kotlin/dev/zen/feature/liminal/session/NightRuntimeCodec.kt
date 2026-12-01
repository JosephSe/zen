package dev.zen.feature.liminal.session

import dev.zen.core.common.AudioOutput
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightBoundary
import dev.zen.feature.liminal.domain.NightBoundaryKind
import dev.zen.feature.liminal.domain.NightEvent
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightRuntime
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.PlannedCue
import dev.zen.feature.liminal.domain.WristCueMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.milliseconds

/**
 * Versioned JSON for `active_liminal.preferences_pb`. The whole config (profile levels included)
 * is embedded, so a restored night never depends on Room or on later profile edits.
 */
object NightRuntimeCodec {
    private const val VERSION = 1

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encode(runtime: NightRuntime): String = json.encodeToString(RuntimeDto.serializer(), runtime.toDto())

    /** `null` for a payload this build cannot read. */
    fun decode(payload: String): NightRuntime? = runCatching { json.decodeFromString(RuntimeDto.serializer(), payload) }
        .mapCatching { dto ->
            require(dto.version == VERSION) { "Unsupported night payload v${dto.version}" }
            dto.toDomain()
        }.getOrNull()

    @Serializable
    private data class ProfileDto(
        val id: Long,
        val name: String,
        val totemSoundId: String,
        val whisperFloorDb: Float,
        val cueBoostDb: Float,
        val calibratedStreamStep: Int,
        val audioOutput: String,
    )

    @Serializable
    private data class ConfigDto(
        val mode: String,
        val profile: ProfileDto,
        val runBedtimeConditioning: Boolean,
        val silenceGateMs: Long,
        val remWindowSpanMs: Long,
        val cueWindowCount: Int,
        val ladderPulsesPerWindow: Int,
        val wbtbWakeAtMs: Long,
        val wbtbBridgeMs: Long,
        val wbtbReboundOffsetsMs: List<Long>,
        val placementMode: String,
        val voiceRecall: Boolean = false,
        val wristGate: Boolean = false,
        val wristCue: String = "OFF",
    )

    @Serializable
    private data class CueDto(
        val kind: String,
        val atElapsed: Long,
        val levelDb: Float,
        val windowIndex: Int? = null,
        val pulseIndex: Int? = null,
    )

    @Serializable
    private data class BoundaryDto(
        val kind: String,
        val atElapsed: Long,
    )

    @Serializable
    private data class EventDto(
        val kind: String,
        val atElapsed: Long,
        val levelDb: Float? = null,
        val windowIndex: Int? = null,
        val pulseIndex: Int? = null,
        val audioMemo: String? = null,
    )

    @Serializable
    private data class RuntimeDto(
        val version: Int = VERSION,
        val config: ConfigDto,
        val startedElapsed: Long,
        val startedWall: Long,
        val sleepStartElapsed: Long,
        val phase: String,
        val pendingCues: List<CueDto>,
        val boundaries: List<BoundaryDto>,
        val events: List<EventDto>,
        val conditioningCompleted: Boolean,
        val wakeAcknowledgedElapsed: Long? = null,
        val endsAtElapsed: Long? = null,
        val cuesMissed: Int = 0,
        val pulsesCancelled: Int = 0,
        val stillnessSampling: Boolean = false,
        val transitionSeq: Int,
        val endedElapsed: Long? = null,
        val outcome: String? = null,
    )

    private fun NightRuntime.toDto() = RuntimeDto(
        config =
        with(config) {
            ConfigDto(
                mode = mode.name,
                profile =
                with(profile) {
                    ProfileDto(id, name, totemSoundId, whisperFloorDb, cueBoostDb, calibratedStreamStep, audioOutput.name)
                },
                runBedtimeConditioning = runBedtimeConditioning,
                silenceGateMs = silenceGate.inWholeMilliseconds,
                remWindowSpanMs = remWindowSpan.inWholeMilliseconds,
                cueWindowCount = cueWindowCount,
                ladderPulsesPerWindow = ladderPulsesPerWindow,
                wbtbWakeAtMs = wbtbWakeAt.inWholeMilliseconds,
                wbtbBridgeMs = wbtbBridgeDuration.inWholeMilliseconds,
                wbtbReboundOffsetsMs = wbtbReboundOffsets.map { it.inWholeMilliseconds },
                placementMode = placementMode.name,
                voiceRecall = voiceRecall,
                wristGate = wristGate,
                wristCue = wristCue.name,
            )
        },
        startedElapsed = startedElapsed,
        startedWall = startedWall,
        sleepStartElapsed = sleepStartElapsed,
        phase = phase.name,
        pendingCues = pendingCues.map { CueDto(it.kind.name, it.atElapsed, it.levelDb, it.windowIndex, it.pulseIndex) },
        boundaries = boundaries.map { BoundaryDto(it.kind.name, it.atElapsed) },
        events = events.map { EventDto(it.kind.name, it.atElapsed, it.levelDb, it.windowIndex, it.pulseIndex, it.audioMemo) },
        conditioningCompleted = conditioningCompleted,
        wakeAcknowledgedElapsed = wakeAcknowledgedElapsed,
        endsAtElapsed = endsAtElapsed,
        cuesMissed = cuesMissed,
        pulsesCancelled = pulsesCancelled,
        stillnessSampling = stillnessSampling,
        transitionSeq = transitionSeq,
        endedElapsed = endedElapsed,
        outcome = outcome?.name,
    )

    private fun RuntimeDto.toDomain() = NightRuntime(
        config =
        with(config) {
            LiminalConfig(
                mode = LiminalMode.valueOf(mode),
                profile =
                with(profile) {
                    AcousticProfile(id, name, totemSoundId, whisperFloorDb, cueBoostDb, calibratedStreamStep, AudioOutput.valueOf(audioOutput))
                },
                runBedtimeConditioning = runBedtimeConditioning,
                silenceGate = silenceGateMs.milliseconds,
                remWindowSpan = remWindowSpanMs.milliseconds,
                cueWindowCount = cueWindowCount,
                ladderPulsesPerWindow = ladderPulsesPerWindow,
                wbtbWakeAt = wbtbWakeAtMs.milliseconds,
                wbtbBridgeDuration = wbtbBridgeMs.milliseconds,
                wbtbReboundOffsets = wbtbReboundOffsetsMs.map { it.milliseconds },
                placementMode = PlacementMode.valueOf(placementMode),
                voiceRecall = voiceRecall,
                wristGate = wristGate,
                wristCue = WristCueMode.entries.firstOrNull { it.name == wristCue } ?: WristCueMode.OFF,
            )
        },
        startedElapsed = startedElapsed,
        startedWall = startedWall,
        sleepStartElapsed = sleepStartElapsed,
        phase = NightPhase.valueOf(phase),
        pendingCues = pendingCues.map { PlannedCue(CueKind.valueOf(it.kind), it.atElapsed, it.levelDb, it.windowIndex, it.pulseIndex) },
        boundaries = boundaries.map { NightBoundary(NightBoundaryKind.valueOf(it.kind), it.atElapsed) },
        events = events.map { NightEvent(NightEventKind.valueOf(it.kind), it.atElapsed, it.levelDb, it.windowIndex, it.pulseIndex, it.audioMemo) },
        conditioningCompleted = conditioningCompleted,
        wakeAcknowledgedElapsed = wakeAcknowledgedElapsed,
        endsAtElapsed = endsAtElapsed,
        cuesMissed = cuesMissed,
        pulsesCancelled = pulsesCancelled,
        stillnessSampling = stillnessSampling,
        transitionSeq = transitionSeq,
        endedElapsed = endedElapsed,
        outcome = outcome?.let(NightOutcome::valueOf),
    )
}
