package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "night_anchor_observations",
    foreignKeys = [ForeignKey(entity = LiminalSessionEntity::class, parentColumns = ["id"], childColumns = ["night_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["night_id"], unique = true)],
)
data class NightAnchorObservation(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "night_id") val nightId: Long,
    @ColumnInfo(name = "last_input_wall") val lastInputWall: Long?,
    @ColumnInfo(name = "evidence_start_wall") val evidenceStartWall: Long?,
    @ColumnInfo(name = "evidence_end_wall") val evidenceEndWall: Long?,
    @ColumnInfo(name = "chosen_anchor_wall") val chosenAnchorWall: Long?,
    val quality: String,
    val fallback: String,
    val source: String,
    @ColumnInfo(name = "algorithm_version") val algorithmVersion: Int,
    @ColumnInfo(name = "automatic_start") val automaticStart: Boolean = false,
)
