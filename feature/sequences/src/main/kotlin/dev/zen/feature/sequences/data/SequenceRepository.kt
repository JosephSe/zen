package dev.zen.feature.sequences.data

import dev.zen.core.common.Clock
import dev.zen.core.common.now
import dev.zen.core.database.dao.SequenceDao
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.sanitized
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

interface SequenceRepository {
    fun observeSequences(): Flow<List<MeditationSequence>>

    suspend fun getSequence(id: SequenceId): MeditationSequence?

    /**
     * Inserts ([SequenceId.NEW]) or updates [sequence]. Existing non-zero [StageId]s are kept
     * stable; stages missing from [sequence] are deleted.
     *
     * @return the persisted sequence with assigned IDs, stages in the same order as given.
     */
    suspend fun save(sequence: MeditationSequence): MeditationSequence

    /** Inserts several new sequences in one transaction. */
    suspend fun saveAllNew(sequences: List<MeditationSequence>)

    suspend fun rename(id: SequenceId, name: String)

    /** Copies [id] to the end of the list as "<name> (copy)". */
    suspend fun duplicate(id: SequenceId, copySuffix: String = " (copy)"): SequenceId?

    /** Deletes [id] and returns the deleted snapshot so it can be [restore]d (undo). */
    suspend fun delete(id: SequenceId): MeditationSequence?

    /** Re-inserts a [delete]d snapshot with its original sequence and stage IDs. */
    suspend fun restore(sequence: MeditationSequence)

    suspend fun count(): Int
}

@Singleton
class SequenceRepositoryImpl
@Inject
constructor(
    private val dao: SequenceDao,
    private val clock: Clock,
) : SequenceRepository {
    override fun observeSequences(): Flow<List<MeditationSequence>> = dao.observeSequencesWithStages()
        .map { rows -> rows.map { it.toDomain() } }
        .distinctUntilChanged()

    override suspend fun getSequence(id: SequenceId): MeditationSequence? = dao.getSequenceWithStages(id.value)?.toDomain()

    override suspend fun save(sequence: MeditationSequence): MeditationSequence {
        val prepared = prepareForSave(sequence)
        val row = prepared.toEntityWithStages()
        val savedId = dao.saveSequenceWithStages(row.sequence, row.stages)
        val stageIds = dao.getStagesForSequence(savedId).map { StageId(it.id) }
        check(stageIds.size == prepared.stages.size) {
            "Saved ${stageIds.size} stages but expected ${prepared.stages.size}"
        }
        return prepared.copy(
            id = SequenceId(savedId),
            stages = prepared.stages.zip(stageIds) { stage, stageId -> stage.copy(id = stageId) },
        )
    }

    override suspend fun saveAllNew(sequences: List<MeditationSequence>) {
        require(sequences.all { it.id.isNew }) { "saveAllNew only inserts new sequences" }
        var nextSortOrder = dao.nextSortOrder()
        val rows =
            sequences.map { sequence ->
                val now = clock.now()
                sequence
                    .sanitized()
                    .copy(sortOrder = nextSortOrder++, createdAt = now, updatedAt = now)
                    .toEntityWithStages()
            }
        dao.saveAllSequencesWithStages(rows)
    }

    override suspend fun rename(id: SequenceId, name: String) {
        dao.renameSequence(id = id.value, name = name.trim(), updatedAt = clock.currentTimeMillis())
    }

    override suspend fun duplicate(id: SequenceId, copySuffix: String): SequenceId? {
        val original = getSequence(id) ?: return null
        val copy =
            original.copy(
                id = SequenceId.NEW,
                name = original.name + copySuffix,
                stages = original.stages.map { it.copy(id = StageId.NEW) },
            )
        return save(copy).id
    }

    override suspend fun delete(id: SequenceId): MeditationSequence? {
        val snapshot = getSequence(id) ?: return null
        dao.deleteSequenceById(id.value)
        return snapshot
    }

    override suspend fun restore(sequence: MeditationSequence) {
        require(!sequence.id.isNew) { "Only previously saved sequences can be restored" }
        val row = sequence.toEntityWithStages()
        dao.saveSequenceWithStages(row.sequence, row.stages)
    }

    override suspend fun count(): Int = dao.countSequences()

    private suspend fun prepareForSave(sequence: MeditationSequence): MeditationSequence {
        val now = clock.now()
        val sanitized = sequence.sanitized()
        return if (sanitized.id.isNew) {
            sanitized.copy(sortOrder = dao.nextSortOrder(), createdAt = now, updatedAt = now)
        } else {
            sanitized.copy(updatedAt = now)
        }
    }
}
