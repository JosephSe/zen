package dev.zen.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import dev.zen.core.database.entity.GroundKeyProfile
import dev.zen.core.database.entity.SequenceEntity
import dev.zen.core.database.entity.SequenceWithStages
import dev.zen.core.database.entity.StageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SequenceDao {
    @Upsert suspend fun saveGroundProfile(profile: GroundKeyProfile)

    @Query("SELECT * FROM ground_key_profiles WHERE id = :id")
    suspend fun groundProfile(id: String): GroundKeyProfile?

    @Query("UPDATE stages SET input_policy_json = :intent WHERE id = :stageId AND sequence_id = :sequenceId")
    suspend fun setInputIntent(sequenceId: Long, stageId: Long, intent: String?)

    /** Intent only, never an instruction to arm a future sit. */
    @Transaction
    suspend fun rememberGround(profile: GroundKeyProfile, sequenceId: Long, intents: Map<Long, String?>) {
        saveGroundProfile(profile)
        intents.forEach { (stage, intent) -> setInputIntent(sequenceId, stage, intent) }
    }

    @Transaction
    @Query("SELECT * FROM sequences ORDER BY sort_order ASC, id ASC")
    fun observeSequencesWithStages(): Flow<List<SequenceWithStages>>

    @Transaction
    @Query("SELECT * FROM sequences WHERE id = :id")
    fun observeSequenceWithStages(id: Long): Flow<SequenceWithStages?>

    @Transaction
    @Query("SELECT * FROM sequences WHERE id = :id")
    suspend fun getSequenceWithStages(id: Long): SequenceWithStages?

    @Query("SELECT * FROM stages WHERE sequence_id = :sequenceId ORDER BY position ASC")
    suspend fun getStagesForSequence(sequenceId: Long): List<StageEntity>

    @Query("SELECT COUNT(*) FROM sequences")
    suspend fun countSequences(): Int

    @Query("SELECT COALESCE(MAX(sort_order) + 1, 0) FROM sequences")
    suspend fun nextSortOrder(): Int

    @Upsert
    suspend fun upsertSequence(sequence: SequenceEntity): Long

    @Upsert
    suspend fun upsertStages(stages: List<StageEntity>): List<Long>

    @Query("DELETE FROM stages WHERE sequence_id = :sequenceId")
    suspend fun deleteAllStagesForSequence(sequenceId: Long)

    @Query("DELETE FROM stages WHERE sequence_id = :sequenceId AND id NOT IN (:retainedIds)")
    suspend fun deleteStagesNotIn(
        sequenceId: Long,
        retainedIds: List<Long>,
    )

    @Query("UPDATE stages SET position = -(id + 1) WHERE sequence_id = :sequenceId")
    suspend fun shiftStagePositionsToNegative(sequenceId: Long)

    @Transaction
    suspend fun saveSequenceWithStages(
        sequence: SequenceEntity,
        stages: List<StageEntity>,
    ): Long {
        val insertedId = upsertSequence(sequence)
        val seqId = if (sequence.id != 0L) sequence.id else insertedId

        require(stages.all { it.id == 0L || it.sequenceId == seqId }) {
            "All retained stages must belong to sequence $seqId"
        }
        val retainedIds = stages.mapNotNull { stage -> stage.id.takeIf { it > 0L } }
        require(retainedIds.size == retainedIds.distinct().size) {
            "Duplicate positive stage IDs are not allowed"
        }
        if (retainedIds.isEmpty()) {
            deleteAllStagesForSequence(seqId)
        } else {
            deleteStagesNotIn(seqId, retainedIds)
            shiftStagePositionsToNegative(seqId)
        }

        val normalizedStages =
            stages.mapIndexed { index, stage ->
                stage.copy(
                    sequenceId = seqId,
                    position = index,
                )
            }
        if (normalizedStages.isNotEmpty()) {
            upsertStages(normalizedStages)
        }
        return seqId
    }

    /** Saves several sequences atomically (used for first-launch template seeding). */
    @Transaction
    suspend fun saveAllSequencesWithStages(sequences: List<SequenceWithStages>): List<Long> = sequences.map { item -> saveSequenceWithStages(item.sequence, item.stages) }

    @Query("UPDATE sequences SET name = :name, updated_at = :updatedAt WHERE id = :id")
    suspend fun renameSequence(
        id: Long,
        name: String,
        updatedAt: Long,
    )

    @Query("DELETE FROM sequences WHERE id = :id")
    suspend fun deleteSequenceById(id: Long)

    @Query("UPDATE sequences SET sort_order = :sortOrder, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateSortOrder(
        id: Long,
        sortOrder: Int,
        updatedAt: Long,
    )
}
