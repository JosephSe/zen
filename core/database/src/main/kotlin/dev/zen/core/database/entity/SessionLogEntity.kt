package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "session_log",
    foreignKeys = [
        ForeignKey(
            entity = SequenceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sequence_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["sequence_id"]),
        Index(value = ["started_at"], orders = [Index.Order.DESC]),
        Index(value = ["practice_token"], unique = true),
    ],
)
data class SessionLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "sequence_id")
    val sequenceId: Long?,
    @ColumnInfo(name = "sequence_name")
    val sequenceName: String,
    @ColumnInfo(name = "started_at")
    val startedAt: Long,
    @ColumnInfo(name = "ended_at")
    val endedAt: Long,
    @ColumnInfo(name = "planned_seconds")
    val plannedSeconds: Int,
    @ColumnInfo(name = "meditated_seconds")
    val meditatedSeconds: Int,
    @ColumnInfo(name = "stages_planned")
    val stagesPlanned: Int,
    @ColumnInfo(name = "stages_completed")
    val stagesCompleted: Int,
    @ColumnInfo(name = "stages_skipped", defaultValue = "0")
    val stagesSkipped: Int = 0,
    @ColumnInfo(name = "total_breaths_counted", defaultValue = "0")
    val totalBreathsCounted: Int = 0,
    @ColumnInfo(name = "outcome")
    val outcome: String,
    @ColumnInfo(name = "stages_json")
    val stagesJson: String,
    @ColumnInfo(name = "practice_token")
    val practiceToken: String? = null,
    /** Packed decisecond inter-bead gaps for an unguided mala. Null when not recorded. */
    @ColumnInfo(name = "cadence_deciseconds")
    val cadenceDeciseconds: ByteArray? = null,
)
