package dev.zen.feature.sequences.data

import dev.zen.core.database.entity.BellColumns
import dev.zen.core.database.entity.PranicWaveColumns
import dev.zen.core.database.entity.SequenceEntity
import dev.zen.core.database.entity.SequenceWithStages
import dev.zen.core.database.entity.StageEntity
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.WaveModality
import dev.zen.feature.sequences.domain.sanitized
import dev.zen.feature.sequences.domain.waveConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

@Serializable
private data class RoundStepDto(
    val name: String = "",
    val seconds: Int = 0,
)

private val stepsJson = Json { ignoreUnknownKeys = true }

/** `round_steps` JSON → steps; unreadable JSON yields no steps (sanitizing restores one default step). */
internal fun decodeRoundSteps(json: String?): List<RoundStep> = json
    ?.let { runCatching { stepsJson.decodeFromString<List<RoundStepDto>>(it) }.getOrNull() }
    .orEmpty()
    .map { RoundStep(it.name, it.seconds.seconds) }

internal fun encodeRoundSteps(steps: List<RoundStep>): String = stepsJson.encodeToString(steps.map { RoundStepDto(it.name, it.duration.inWholeSeconds.toInt()) })

internal fun BellColumns.toDomain(): Bell = Bell(soundId = sound, strikes = strikes, vibrate = vibrate, earsSealed = earsSealed)

internal fun Bell.toColumns(): BellColumns = BellColumns(sound = soundId, strikes = strikes, vibrate = vibrate, earsSealed = earsSealed)

/** `null` when the wave is off; an unknown modality falls back to the default tone. */
internal fun PranicWaveColumns.toDomain(): PranicWaveConfig? = if (!enabled) {
    null
} else {
    PranicWaveConfig(
        inhaleMs = inhaleMs,
        crownHoldMs = crownHoldMs,
        exhaleMs = exhaleMs,
        rootHoldMs = rootHoldMs,
        lengtheningPctPerSixCycles = lengtheningPct,
        maxScaleFactor = maxScale,
        modality = runCatching { WaveModality.valueOf(modality) }.getOrDefault(WaveModality.HARMONIC_AUDIO),
        harmonicLock = harmonicLock,
    ).sanitized()
}

internal fun PranicWaveConfig?.toColumns(autoCountFromWave: Boolean): PranicWaveColumns = if (this == null) {
    PranicWaveColumns()
} else {
    PranicWaveColumns(
        enabled = true,
        inhaleMs = inhaleMs,
        crownHoldMs = crownHoldMs,
        exhaleMs = exhaleMs,
        rootHoldMs = rootHoldMs,
        lengtheningPct = lengtheningPctPerSixCycles,
        maxScale = maxScaleFactor,
        modality = modality.name,
        autoCountFromWave = autoCountFromWave,
        harmonicLock = harmonicLock,
    )
}

internal fun StageEntity.toDomain(): Stage {
    val spec =
        when (runCatching { StageKind.valueOf(specType) }.getOrNull()) {
            StageKind.TIMED -> StageSpec.Timed(durationSeconds.seconds, wave = wave.toDomain())

            StageKind.COUNT -> {
                val waveConfig = wave.toDomain()
                StageSpec.Count(
                    targetCount = targetCount,
                    milestoneEvery = milestoneEvery,
                    minIntervalMs = minIntervalMs,
                    wave = waveConfig,
                    autoCountFromWave = waveConfig != null && wave.autoCountFromWave,
                    shortCount = shortCount,
                    deepCount = deepCount,
                )
            }

            StageKind.OPEN_HORIZON ->
                StageSpec.OpenHorizon(
                    minimumDuration = durationSeconds.seconds,
                    horizonBell = horizonBell?.toDomain(),
                )

            StageKind.ROUNDS ->
                StageSpec.Rounds(
                    steps = decodeRoundSteps(roundSteps),
                    rounds = rounds,
                    restBetween = restSeconds.seconds,
                    stepBell = stepBell?.toDomain() ?: Bell(soundId = "bowl_soft"),
                )

            // Unknown future spec types degrade to a safe timed stage instead of crashing.
            null -> StageSpec.Timed(maxOf(durationSeconds.seconds, SequenceRules.TIMED_MIN))
        }
    // Every kind within the editor's bounds, as an edit would leave it: a legacy or hand-made row cannot reach a sit as stored.
    return Stage(id = StageId(id), name = name, spec = spec.sanitized(), endBell = bell.toDomain())
}

internal fun Stage.toEntity(sequenceId: Long, position: Int): StageEntity {
    val base =
        StageEntity(
            id = id.value,
            sequenceId = sequenceId,
            position = position,
            name = name,
            specType = spec.kind.name,
            bell = endBell.toColumns(),
            wave = spec.waveConfig.toColumns(autoCountFromWave = (spec as? StageSpec.Count)?.autoCountFromWave ?: false),
        )
    return when (val s = spec) {
        is StageSpec.Timed -> base.copy(durationSeconds = s.duration.inWholeSeconds.toInt())

        is StageSpec.Count ->
            base.copy(
                targetCount = s.targetCount,
                milestoneEvery = s.milestoneEvery,
                minIntervalMs = s.minIntervalMs,
                shortCount = s.shortCount,
                deepCount = s.deepCount,
            )

        is StageSpec.OpenHorizon ->
            base.copy(
                durationSeconds = s.minimumDuration.inWholeSeconds.toInt(),
                horizonBell = s.horizonBell?.toColumns(),
            )

        is StageSpec.Rounds ->
            base.copy(
                durationSeconds = s.totalDuration.inWholeSeconds.toInt(),
                rounds = s.rounds,
                restSeconds = s.restBetween.inWholeSeconds.toInt(),
                roundSteps = encodeRoundSteps(s.steps),
                stepBell = s.stepBell.toColumns(),
            )
    }
}

internal fun SequenceWithStages.toDomain(): MeditationSequence = MeditationSequence(
    id = SequenceId(sequence.id),
    name = sequence.name,
    stages = orderedStages().map { it.toDomain() },
    prepDuration = sequence.prepSeconds.seconds,
    startBell = sequence.startBell?.toDomain(),
    finalBell = sequence.finalBell.toDomain(),
    sortOrder = sequence.sortOrder,
    createdAt = Instant.ofEpochMilli(sequence.createdAt),
    updatedAt = Instant.ofEpochMilli(sequence.updatedAt),
    harmonicProgression = sequence.harmonicProgression,
    bridgeChoice = sequence.bridgeChoice,
)

internal fun MeditationSequence.toEntityWithStages(): SequenceWithStages = SequenceWithStages(
    sequence =
    SequenceEntity(
        id = id.value,
        name = name,
        prepSeconds = prepDuration.inWholeSeconds.toInt(),
        startBell = startBell?.toColumns(),
        finalBell = finalBell.toColumns(),
        sortOrder = sortOrder,
        createdAt = createdAt.toEpochMilli(),
        updatedAt = updatedAt.toEpochMilli(),
        harmonicProgression = harmonicProgression,
        bridgeChoice = bridgeChoice,
    ),
    stages = stages.mapIndexed { index, stage -> stage.toEntity(sequenceId = id.value, position = index) },
)
