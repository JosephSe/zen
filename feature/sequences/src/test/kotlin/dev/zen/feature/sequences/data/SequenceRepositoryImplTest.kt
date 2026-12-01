package dev.zen.feature.sequences.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.ZenDatabase
import dev.zen.core.testing.FakeClock
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.WaveModality
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class SequenceRepositoryImplTest {
    private lateinit var db: ZenDatabase
    private lateinit var clock: FakeClock
    private lateinit var repository: SequenceRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ZenDatabase::class.java).allowMainThreadQueries().build()
        clock = FakeClock()
        repository = SequenceRepositoryImpl(db.sequenceDao(), clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun save_roundTripsEveryStageKindAndBell() = runTest {
        val saved = repository.save(SequenceTemplates.kriyaSadhana())

        val loaded = repository.getSequence(saved.id)

        assertThat(loaded).isEqualTo(saved)
        assertThat(saved.stages.map { it.id.isNew }).doesNotContain(true)
        assertThat(saved.createdAt.toEpochMilli()).isEqualTo(clock.currentTimeMillis())
    }

    @Test
    fun save_roundTripsPranicWaveOnTimedAndCountStages() = runTest {
        val wave = PranicWaveConfig(inhaleMs = 7_500L, crownHoldMs = 0L, lengtheningPctPerSixCycles = 3.5f, maxScaleFactor = 1.2f, modality = WaveModality.BOTH)
        val template = SequenceTemplates.classicSit()
        val sequence =
            template.copy(
                stages =
                listOf(
                    Stage(StageId.NEW, "Pranayama", StageSpec.Timed(5.minutes, wave = wave), Bell("bowl_soft")),
                    Stage(StageId.NEW, "Kriya", StageSpec.Count(24, wave = wave.copy(modality = WaveModality.HAPTIC), autoCountFromWave = true), Bell("bowl_soft")),
                    Stage(StageId.NEW, "Plain", StageSpec.Count(12, autoCountFromWave = true), Bell("bowl_soft")),
                ),
            )

        val saved = repository.save(sequence)
        val loaded = repository.getSequence(saved.id)

        assertThat(loaded).isEqualTo(saved)
        assertThat((loaded?.stages?.get(0)?.spec as StageSpec.Timed).wave).isEqualTo(wave)
        val count = loaded.stages[1].spec as StageSpec.Count
        assertThat(count.wave?.modality).isEqualTo(WaveModality.HAPTIC)
        assertThat(count.autoCountFromWave).isTrue()
        // Without a wave, autoCountFromWave is meaningless and is not kept.
        assertThat((loaded.stages[2].spec as StageSpec.Count).autoCountFromWave).isFalse()
        assertThat((loaded.stages[2].spec as StageSpec.Count).wave).isNull()
    }

    @Test
    fun save_roundTripsRepeatBlocks_withNamesBreakAndStepBell() = runTest {
        val block =
            StageSpec.Rounds(
                steps = listOf(RoundStep("Vishuddhi", 10.seconds), RoundStep("Nabhi “navel”, 2", 30.seconds)),
                rounds = 3,
                restBetween = 5.seconds,
                stepBell = Bell("chime_wood", strikes = 2, vibrate = true, earsSealed = true),
            )
        val sequence =
            SequenceTemplates.classicSit().copy(
                stages =
                listOf(
                    Stage(StageId.NEW, "Talabya", StageSpec.Timed(2.minutes), Bell("bowl_soft")),
                    Stage(StageId.NEW, "Vishuddhi–Nabhi", block, Bell("bowl_bright")),
                    Stage(StageId.NEW, "Sit", StageSpec.Timed(5.minutes), Bell("bowl_soft")),
                ),
            )

        val saved = repository.save(sequence)
        val loaded = repository.getSequence(saved.id)

        assertThat(loaded).isEqualTo(saved)
        assertThat(loaded?.stages?.get(1)?.spec).isEqualTo(block)
        assertThat(db.sequenceDao().getStagesForSequence(saved.id.value)[1].durationSeconds).isEqualTo(130)
    }

    @Test
    fun save_roundTripsDepthCountsAndHarmonicProgression_clampingOverridesToTheirSide() = runTest {
        val sequence =
            SequenceTemplates.classicSit().copy(
                harmonicProgression = true,
                stages =
                listOf(
                    Stage(StageId.NEW, "Kriya", StageSpec.Count(24, shortCount = 14, deepCount = 72), Bell("bowl_soft")),
                    Stage(StageId.NEW, "Auto", StageSpec.Count(36), Bell("bowl_soft")),
                    Stage(StageId.NEW, "Odd", StageSpec.Count(24, shortCount = 30, deepCount = 10), Bell("bowl_soft")),
                ),
            )

        val saved = repository.save(sequence)
        val loaded = repository.getSequence(saved.id)

        assertThat(loaded).isEqualTo(saved)
        assertThat(loaded?.harmonicProgression).isTrue()
        val counts = loaded?.stages.orEmpty().map { it.spec as StageSpec.Count }
        assertThat(counts.map { it.shortCount to it.deepCount }).containsExactly(14 to 72, null to null, 24 to 24).inOrder()
    }

    @Test
    fun save_update_keepsStageIdsStableAcrossReorderAndEdits() = runTest {
        val first = repository.save(SequenceTemplates.classicSit())
        val originalIds = first.stages.map { it.id }

        clock.advanceByMillis(1_000)
        val reordered =
            first.copy(
                name = "Evening sit",
                stages = listOf(first.stages[2], first.stages[0].copy(spec = StageSpec.Timed(7.minutes)), first.stages[1]),
            )
        val second = repository.save(reordered)

        assertThat(second.id).isEqualTo(first.id)
        assertThat(second.stages.map { it.id }).containsExactly(originalIds[2], originalIds[0], originalIds[1]).inOrder()
        assertThat(repository.getSequence(first.id)?.stages?.map { it.id })
            .containsExactly(originalIds[2], originalIds[0], originalIds[1])
            .inOrder()
        assertThat(second.createdAt).isEqualTo(first.createdAt)
        assertThat(second.updatedAt).isGreaterThan(first.updatedAt)
        assertThat(repository.count()).isEqualTo(1)
    }

    @Test
    fun save_mixedNewAndExistingStages_deletesRemovedOnes() = runTest {
        val first = repository.save(SequenceTemplates.classicSit())
        val added = Stage(StageId.NEW, "New", StageSpec.Timed(1.minutes), Bell("bowl_soft"))

        val second = repository.save(first.copy(stages = listOf(first.stages[1], added)))

        assertThat(second.stages[0].id).isEqualTo(first.stages[1].id)
        assertThat(second.stages[1].id.isNew).isFalse()
        assertThat(repository.getSequence(first.id)?.stages).isEqualTo(second.stages)
    }

    @Test
    fun saveAllNew_insertsInOrderWithIncreasingSortOrder() = runTest {
        repository.saveAllNew(SequenceTemplates.all())

        val names = repository.observeSequences().first().map { it.name }
        assertThat(names).containsExactly("Kriya Sadhana", "Quick Calm", "Classic Sit", "Body Scan").inOrder()
    }

    @Test
    fun duplicate_appendsCopyWithFreshIds() = runTest {
        val original = repository.save(SequenceTemplates.quickCalm())
        repository.save(SequenceTemplates.bodyScan())

        val copyId = repository.duplicate(original.id, " (copy)")
        val copy = repository.getSequence(requireNotNull(copyId))

        assertThat(copy?.name).isEqualTo("Quick Calm (copy)")
        assertThat(copy?.stages?.map { it.spec }).isEqualTo(original.stages.map { it.spec })
        assertThat(copy?.stages?.map { it.id }).containsNoneIn(original.stages.map { it.id })
        assertThat(repository.observeSequences().first().last().id).isEqualTo(copyId)
    }

    @Test
    fun deleteThenRestore_bringsBackIdenticalSequence() = runTest {
        val saved = repository.save(SequenceTemplates.kriyaSadhana())

        val snapshot = repository.delete(saved.id)
        assertThat(repository.count()).isEqualTo(0)

        repository.restore(requireNotNull(snapshot))
        assertThat(repository.getSequence(saved.id)).isEqualTo(saved)
    }

    @Test
    fun rename_trimsName() = runTest {
        val saved = repository.save(SequenceTemplates.quickCalm())

        repository.rename(saved.id, "  Dawn  ")

        assertThat(repository.getSequence(saved.id)?.name).isEqualTo("Dawn")
    }

    @Test
    fun delete_unknownId_returnsNull() = runTest {
        assertThat(repository.delete(SequenceId(42))).isNull()
    }
}
