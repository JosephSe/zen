package dev.zen.feature.sequences.testing

import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.sanitized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [SequenceRepository] that assigns IDs like Room and records every [save]. */
class FakeSequenceRepository(
    initial: List<MeditationSequence> = emptyList(),
) : SequenceRepository {
    private val store = MutableStateFlow(initial.associateBy { it.id.value })
    private var nextSequenceId = (initial.maxOfOrNull { it.id.value } ?: 0L) + 1L
    private var nextStageId = (initial.flatMap { it.stages }.maxOfOrNull { it.id.value } ?: 0L) + 1L

    /** Every sequence passed to [save], in order. */
    val saved = mutableListOf<MeditationSequence>()

    /** When set, [save] suspends until it completes (simulates a slow write). */
    var saveGate: CompletableDeferred<Unit>? = null

    val sequences: List<MeditationSequence> get() = store.value.values.sortedBy { it.sortOrder }

    override fun observeSequences(): Flow<List<MeditationSequence>> = store.map { map -> map.values.sortedBy { it.sortOrder } }

    override suspend fun getSequence(id: SequenceId): MeditationSequence? = store.value[id.value]

    override suspend fun save(sequence: MeditationSequence): MeditationSequence {
        saved += sequence
        saveGate?.await()
        val sanitized = sequence.sanitized()
        val id = if (sanitized.id.isNew) SequenceId(nextSequenceId++) else sanitized.id
        val withIds =
            sanitized.copy(
                id = id,
                sortOrder = if (sanitized.id.isNew) store.value.size else sanitized.sortOrder,
                stages = sanitized.stages.map { if (it.id.isNew) it.copy(id = StageId(nextStageId++)) else it },
            )
        store.update { it + (id.value to withIds) }
        return withIds
    }

    override suspend fun saveAllNew(sequences: List<MeditationSequence>) {
        sequences.forEach { save(it) }
    }

    override suspend fun rename(id: SequenceId, name: String) {
        store.update { map -> map[id.value]?.let { map + (id.value to it.copy(name = name.trim())) } ?: map }
    }

    override suspend fun duplicate(id: SequenceId, copySuffix: String): SequenceId? {
        val original = store.value[id.value] ?: return null
        return save(
            original.copy(
                id = SequenceId.NEW,
                name = original.name + copySuffix,
                stages = original.stages.map { it.copy(id = StageId.NEW) },
            ),
        ).id
    }

    override suspend fun delete(id: SequenceId): MeditationSequence? {
        val snapshot = store.value[id.value] ?: return null
        store.update { it - id.value }
        return snapshot
    }

    override suspend fun restore(sequence: MeditationSequence) {
        store.update { it + (sequence.id.value to sequence) }
    }

    override suspend fun count(): Int = store.value.size
}
