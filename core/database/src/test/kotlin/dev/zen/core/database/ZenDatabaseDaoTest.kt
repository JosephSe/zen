package dev.zen.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.dao.SequenceDao
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.BellColumns
import dev.zen.core.database.entity.SequenceEntity
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.database.entity.StageEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZenDatabaseDaoTest {
    private lateinit var db: ZenDatabase
    private lateinit var sequenceDao: SequenceDao
    private lateinit var sessionLogDao: SessionLogDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room.inMemoryDatabaseBuilder(context, ZenDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        sequenceDao = db.sequenceDao()
        sessionLogDao = db.sessionLogDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun startBellVibrateAndEarsSealed_roundTripBothNonNullAndNull() = runTest {
        val withStartBellId =
            sequenceDao.saveSequenceWithStages(
                sequence =
                SequenceEntity(
                    name = "Kriya Sadhana",
                    prepSeconds = 10,
                    startBell =
                    BellColumns(
                        sound = "bowl_bright",
                        strikes = 1,
                        vibrate = true,
                        earsSealed = true,
                    ),
                    finalBell =
                    BellColumns(
                        sound = "gong_temple",
                        strikes = 3,
                        vibrate = true,
                        earsSealed = false,
                    ),
                    sortOrder = 0,
                    createdAt = 1_000L,
                    updatedAt = 1_000L,
                ),
                stages =
                listOf(
                    StageEntity(
                        sequenceId = 0L,
                        position = 0,
                        name = "Jyoti Mudra",
                        specType = "TIMED",
                        durationSeconds = 300,
                        bell =
                        BellColumns(
                            sound = "bowl_soft",
                            strikes = 1,
                            vibrate = true,
                            earsSealed = true,
                        ),
                    ),
                ),
            )

        val withoutStartBellId =
            sequenceDao.saveSequenceWithStages(
                sequence =
                SequenceEntity(
                    name = "Silent Sit",
                    prepSeconds = 0,
                    startBell = null,
                    finalBell =
                    BellColumns(
                        sound = "gong_temple",
                        strikes = 1,
                        vibrate = false,
                        earsSealed = false,
                    ),
                    sortOrder = 1,
                    createdAt = 2_000L,
                    updatedAt = 2_000L,
                ),
                stages = emptyList(),
            )

        val loadedWithStart = requireNotNull(sequenceDao.getSequenceWithStages(withStartBellId))
        assertThat(loadedWithStart.sequence.startBell).isEqualTo(
            BellColumns(
                sound = "bowl_bright",
                strikes = 1,
                vibrate = true,
                earsSealed = true,
            ),
        )
        assertThat(loadedWithStart.sequence.finalBell.vibrate).isTrue()
        assertThat(loadedWithStart.orderedStages()).hasSize(1)
        assertThat(loadedWithStart.orderedStages().first().bell.earsSealed).isTrue()

        val loadedWithoutStart = requireNotNull(sequenceDao.getSequenceWithStages(withoutStartBellId))
        assertThat(loadedWithoutStart.sequence.startBell).isNull()
        assertThat(loadedWithoutStart.orderedStages()).isEmpty()
    }

    @Test
    fun saveSequenceWithStages_preservesIdsDeletesRemovedAddsNewAndSwapsPositionsWithoutConstraintFailure() = runTest {
        val seqId =
            sequenceDao.saveSequenceWithStages(
                sequence =
                SequenceEntity(
                    name = "Morning Flow",
                    prepSeconds = 5,
                    startBell = null,
                    finalBell = BellColumns(sound = "gong_temple", strikes = 3),
                    sortOrder = 0,
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
                stages =
                listOf(
                    StageEntity(
                        sequenceId = 0L,
                        position = 0,
                        name = "Stage A",
                        specType = "TIMED",
                        durationSeconds = 120,
                        bell = BellColumns(sound = "bowl_soft"),
                    ),
                    StageEntity(
                        sequenceId = 0L,
                        position = 1,
                        name = "Stage B",
                        specType = "COUNT",
                        targetCount = 24,
                        milestoneEvery = 12,
                        minIntervalMs = 3_000L,
                        bell = BellColumns(sound = "chime_wood"),
                    ),
                    StageEntity(
                        sequenceId = 0L,
                        position = 2,
                        name = "Stage C",
                        specType = "OPEN_HORIZON",
                        durationSeconds = 600,
                        horizonBell = BellColumns(sound = "bowl_soft", strikes = 1),
                        bell = BellColumns(sound = "bowl_soft"),
                    ),
                ),
            )

        val initial = requireNotNull(sequenceDao.getSequenceWithStages(seqId)).orderedStages()
        assertThat(initial).hasSize(3)
        val idA = initial[0].id
        val idB = initial[1].id
        val idC = initial[2].id
        assertThat(idA).isGreaterThan(0L)
        assertThat(idB).isGreaterThan(0L)
        assertThat(idC).isGreaterThan(0L)

        // Swap A and B, drop C, and append a brand-new Stage D (id = 0)
        val stageA = initial[0]
        val stageB = initial[1]
        val stageD =
            StageEntity(
                sequenceId = seqId,
                position = 2,
                name = "Stage D",
                specType = "TIMED",
                durationSeconds = 180,
                bell = BellColumns(sound = "bell_tingsha"),
            )

        sequenceDao.saveSequenceWithStages(
            sequence =
            requireNotNull(sequenceDao.getSequenceWithStages(seqId)).sequence.copy(
                updatedAt = 200L,
            ),
            stages = listOf(stageB, stageA, stageD),
        )

        val updated = requireNotNull(sequenceDao.getSequenceWithStages(seqId)).orderedStages()
        assertThat(updated).hasSize(3)
        assertThat(updated[0].id).isEqualTo(idB)
        assertThat(updated[0].position).isEqualTo(0)
        assertThat(updated[0].name).isEqualTo("Stage B")

        assertThat(updated[1].id).isEqualTo(idA)
        assertThat(updated[1].position).isEqualTo(1)
        assertThat(updated[1].name).isEqualTo("Stage A")

        assertThat(updated[2].id).isNotEqualTo(idC)
        assertThat(updated[2].id).isGreaterThan(0L)
        assertThat(updated[2].position).isEqualTo(2)
        assertThat(updated[2].name).isEqualTo("Stage D")
    }

    @Test
    fun deleteSequence_cascadesStages_andSetsNullOnSessionLog_orderedByStartedAtDesc() = runTest {
        val seqId =
            sequenceDao.saveSequenceWithStages(
                sequence =
                SequenceEntity(
                    name = "Quick Calm",
                    finalBell = BellColumns(sound = "gong_temple", strikes = 3),
                    sortOrder = 0,
                    createdAt = 1_000L,
                    updatedAt = 1_000L,
                ),
                stages =
                listOf(
                    StageEntity(
                        sequenceId = 0L,
                        position = 0,
                        name = "Arrive",
                        specType = "TIMED",
                        durationSeconds = 120,
                        bell = BellColumns(sound = "bowl_soft"),
                    ),
                ),
            )

        val olderLogId =
            sessionLogDao.insert(
                SessionLogEntity(
                    sequenceId = seqId,
                    sequenceName = "Quick Calm",
                    startedAt = 10_000L,
                    endedAt = 10_600L,
                    plannedSeconds = 600,
                    meditatedSeconds = 600,
                    stagesPlanned = 1,
                    stagesCompleted = 1,
                    outcome = "COMPLETED",
                    stagesJson = "[]",
                ),
            )
        val newerLogId =
            sessionLogDao.insert(
                SessionLogEntity(
                    sequenceId = seqId,
                    sequenceName = "Quick Calm",
                    startedAt = 20_000L,
                    endedAt = 20_300L,
                    plannedSeconds = 600,
                    meditatedSeconds = 300,
                    stagesPlanned = 1,
                    stagesCompleted = 0,
                    stagesSkipped = 1,
                    totalBreathsCounted = 12,
                    outcome = "ENDED_EARLY",
                    stagesJson = "[]",
                ),
            )

        assertThat(sequenceDao.getStagesForSequence(seqId)).hasSize(1)

        sequenceDao.deleteSequenceById(seqId)

        assertThat(sequenceDao.getSequenceWithStages(seqId)).isNull()
        assertThat(sequenceDao.getStagesForSequence(seqId)).isEmpty()

        val logs = sessionLogDao.observeAll().first()
        assertThat(logs).hasSize(2)
        assertThat(logs[0].id).isEqualTo(newerLogId)
        assertThat(logs[1].id).isEqualTo(olderLogId)
        assertThat(logs[0].sequenceId).isNull()
        assertThat(logs[1].sequenceId).isNull()
        assertThat(logs[0].sequenceName).isEqualTo("Quick Calm")
    }

    @Test
    fun saveSequenceWithStages_rejectsForeignOrDuplicateStageIds_leavingOtherSequenceUntouched() = runTest {
        val seq1Id =
            sequenceDao.saveSequenceWithStages(
                sequence =
                SequenceEntity(
                    name = "Sequence One",
                    sortOrder = 0,
                    createdAt = 1_000L,
                    updatedAt = 1_000L,
                ),
                stages =
                listOf(
                    StageEntity(
                        sequenceId = 0L,
                        position = 0,
                        name = "Seq1 Stage",
                        specType = "TIMED",
                        durationSeconds = 120,
                        bell = BellColumns(sound = "bowl_soft"),
                    ),
                ),
            )
        val seq2Id =
            sequenceDao.saveSequenceWithStages(
                sequence =
                SequenceEntity(
                    name = "Sequence Two",
                    sortOrder = 1,
                    createdAt = 2_000L,
                    updatedAt = 2_000L,
                ),
                stages =
                listOf(
                    StageEntity(
                        sequenceId = 0L,
                        position = 0,
                        name = "Seq2 Stage",
                        specType = "TIMED",
                        durationSeconds = 180,
                        bell = BellColumns(sound = "chime_wood"),
                    ),
                ),
            )

        val seq1Loaded = requireNotNull(sequenceDao.getSequenceWithStages(seq1Id))
        val seq2Loaded = requireNotNull(sequenceDao.getSequenceWithStages(seq2Id))
        val seq1Stage = seq1Loaded.orderedStages().single()
        val seq2Stage = seq2Loaded.orderedStages().single()

        val foreignStageError =
            runCatching {
                sequenceDao.saveSequenceWithStages(
                    sequence = seq2Loaded.sequence.copy(updatedAt = 3_000L),
                    stages = listOf(seq1Stage),
                )
            }.exceptionOrNull()
        assertThat(foreignStageError).isInstanceOf(IllegalArgumentException::class.java)

        val duplicateStageError =
            runCatching {
                sequenceDao.saveSequenceWithStages(
                    sequence = seq2Loaded.sequence.copy(updatedAt = 3_000L),
                    stages = listOf(seq2Stage, seq2Stage.copy(position = 1)),
                )
            }.exceptionOrNull()
        assertThat(duplicateStageError).isInstanceOf(IllegalArgumentException::class.java)

        val seq1After = requireNotNull(sequenceDao.getSequenceWithStages(seq1Id))
        val seq2After = requireNotNull(sequenceDao.getSequenceWithStages(seq2Id))
        assertThat(seq1After.orderedStages()).containsExactly(seq1Stage)
        assertThat(seq2After.orderedStages()).containsExactly(seq2Stage)
        assertThat(seq2After.sequence.updatedAt).isEqualTo(2_000L)
    }
}
