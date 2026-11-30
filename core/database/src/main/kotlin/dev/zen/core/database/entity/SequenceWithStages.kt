package dev.zen.core.database.entity

import androidx.room.Embedded
import androidx.room.Relation

data class SequenceWithStages(
    @Embedded
    val sequence: SequenceEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "sequence_id",
    )
    val stages: List<StageEntity>,
) {
    fun orderedStages(): List<StageEntity> = stages.sortedBy { it.position }
}
