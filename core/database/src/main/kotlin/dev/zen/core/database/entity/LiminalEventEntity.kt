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
    indices = [Index(value = ["session_id"]), Index(value = ["event_uuid"], unique = true), Index(value = ["cue_uuid"], unique = true)],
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
    @ColumnInfo(name = "event_detail")
    val eventDetail: String? = null,
    @ColumnInfo(name = "edited_at_wall")
    val editedAtWall: Long? = null,
    @ColumnInfo(name = "capture_uncertainty_ms")
    val captureUncertaintyMs: Long? = null,
    @ColumnInfo(name = "input_source", defaultValue = "'LEGACY'")
    val inputSource: String = "LEGACY",
    @ColumnInfo(name = "original_tag")
    val originalTag: String? = null,
    @ColumnInfo(name = "phenomenon_tag")
    val phenomenonTag: String? = null,
    @ColumnInfo(name = "event_uuid")
    val eventUuid: String? = null,
    @ColumnInfo(name = "delivery_status") val deliveryStatus: String? = null,
    @ColumnInfo(name = "suppression_reason") val suppressionReason: String? = null,
    @ColumnInfo(name = "cue_uuid") val cueUuid: String? = null,
)
