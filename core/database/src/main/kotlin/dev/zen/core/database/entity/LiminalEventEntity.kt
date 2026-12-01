package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A timeline event inside a Liminal night (plan 0002 §4.2). */
@Entity(
    tableName = "liminal_events",
    foreignKeys = [
        ForeignKey(
            entity = LiminalSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["session_id"])],
)
data class LiminalEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "session_id")
    val sessionId: Long,
    /** `CONDITIONING_PULSE | WBTB_WAKE | GHOST_CUE_FIRED | GHOST_CUE_DEFERRED | USER_BOOKMARK`. */
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "at_wall")
    val atWall: Long,
    @ColumnInfo(name = "level_db")
    val levelDb: Float? = null,
    @ColumnInfo(name = "window_index")
    val windowIndex: Int? = null,
    @ColumnInfo(name = "pulse_index")
    val pulseIndex: Int? = null,
    /** File name of a voice memo in `filesDir/liminal_memos` (plan 0003 §3); `USER_BOOKMARK` rows only. */
    @ColumnInfo(name = "audio_memo_path")
    val audioMemoPath: String? = null,
)
