package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "arrival_observations",
    foreignKeys = [ForeignKey(entity = SessionLogEntity::class, parentColumns = ["id"], childColumns = ["session_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["session_id"])],
)
data class ArrivalAggregate(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "session_id") val sessionId: Long?,
    val kind: String,
    @ColumnInfo(name = "cycle_ms") val cycleMs: Long?,
    val source: String,
    val quality: String,
    @ColumnInfo(name = "coverage_pct") val coveragePct: Int,
    @ColumnInfo(name = "hr_change_bpm") val hrChangeBpm: Double? = null,
    @ColumnInfo(name = "algorithm_version") val algorithmVersion: Int = 1,
    @ColumnInfo(name = "captured_wall") val capturedWall: Long,
)
