package dev.zen.feature.sequences.data

import dev.zen.core.audio.BellCatalog
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** First-launch templates from plan 0001 §8.2. Names are seeded once and then owned by the user. */
object SequenceTemplates {
    private val softBowl = Bell(soundId = BellCatalog.BOWL_SOFT, strikes = 1)
    private val templeGong = Bell(soundId = BellCatalog.GONG_TEMPLE, strikes = 3)

    fun all(): List<MeditationSequence> = listOf(kriyaSadhana(), quickCalm(), classicSit(), bodyScan())

    fun kriyaSadhana(): MeditationSequence = template(
        name = "Kriya Sadhana",
        stages =
        listOf(
            timed("Invocation", 2.minutes),
            stage("Maha Mudra", StageSpec.Count(targetCount = 3, milestoneEvery = 0)),
            timed("Concentration · Hong-Sau", 10.minutes),
            stage(
                "Kriya Pranayama",
                StageSpec.Count(targetCount = 24, milestoneEvery = 12, minIntervalMs = 4_000L),
            ),
            stage(
                "Jyoti Mudra",
                StageSpec.Timed(5.minutes),
                endBell = softBowl.copy(earsSealed = true),
            ),
            stage(
                "Paravastha",
                StageSpec.OpenHorizon(minimumDuration = 15.minutes, horizonBell = softBowl),
            ),
        ),
    )

    fun quickCalm(): MeditationSequence = template(
        name = "Quick Calm",
        stages = listOf(timed("Arrive", 2.minutes), timed("Breath", 6.minutes), timed("Return", 2.minutes)),
    )

    fun classicSit(): MeditationSequence = template(
        name = "Classic Sit",
        stages = listOf(timed("Settle", 5.minutes), timed("Focus", 10.minutes), timed("Open Awareness", 5.minutes)),
    )

    fun bodyScan(): MeditationSequence = template(
        name = "Body Scan",
        stages =
        listOf("Feet & Legs", "Hips & Belly", "Chest & Back", "Arms & Hands", "Neck & Head")
            .map { timed(it, 5.minutes) },
    )

    private fun timed(name: String, duration: Duration) = stage(name, StageSpec.Timed(duration))

    private fun stage(name: String, spec: StageSpec, endBell: Bell = softBowl) = Stage(id = StageId.NEW, name = name, spec = spec, endBell = endBell)

    private fun template(name: String, stages: List<Stage>) = MeditationSequence(
        id = SequenceId.NEW,
        name = name,
        stages = stages,
        prepDuration = 10.seconds,
        startBell = softBowl,
        finalBell = templeGong,
        sortOrder = 0,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )
}
