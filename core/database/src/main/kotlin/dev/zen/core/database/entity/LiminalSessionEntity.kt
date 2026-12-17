package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One Liminal night (plan 0002 §4.2). Profile fields are denormalized snapshots. */
@Entity(
    tableName = "liminal_sessions",
    foreignKeys = [ForeignKey(entity = SessionLogEntity::class, parentColumns = ["id"], childColumns = ["bridge_source_session_id"], onDelete = ForeignKey.SET_NULL)],
    indices = [
        Index(value = ["bridge_source_session_id"]),
        Index(value = ["started_at"], orders = [Index.Order.DESC]),
        Index(value = ["practice_token"], unique = true),
    ],
)
data class LiminalSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /** `LiminalMode` name. */
    @ColumnInfo(name = "mode")
    val mode: String,
    /** `PlacementMode` name. */
    @ColumnInfo(name = "placement_mode")
    val placementMode: String,
    @ColumnInfo(name = "profile_name")
    val profileName: String,
    @ColumnInfo(name = "totem_sound_id")
    val totemSoundId: String,
    @ColumnInfo(name = "started_at")
    val startedAt: Long,
    @ColumnInfo(name = "ended_at")
    val endedAt: Long,
    @ColumnInfo(name = "conditioning_completed")
    val conditioningCompleted: Boolean,
    @ColumnInfo(name = "cues_fired")
    val cuesFired: Int,
    @ColumnInfo(name = "cues_deferred")
    val cuesDeferred: Int,
    @ColumnInfo(name = "bookmarks_count")
    val bookmarksCount: Int,
    /** `COMPLETED | CANCELLED | INTERRUPTED`. */
    @ColumnInfo(name = "outcome")
    val outcome: String,
    @ColumnInfo(name = "notes", defaultValue = "''")
    val notes: String = "",
    /** Comma-separated tags, e.g. `VIBRATIONS,OBE_EXIT,LUCID_DREAM,HEARD_AWAKE`. */
    @ColumnInfo(name = "tags_csv", defaultValue = "''")
    val tagsCsv: String = "",
    @ColumnInfo(name = "practice_token")
    val practiceToken: String? = null,
    /** `UNKNOWN | COMPLETE | LATER` ready for U4 recall-first capture. */
    @ColumnInfo(name = "recall_status", defaultValue = "'UNKNOWN'")
    val recallStatus: String = "UNKNOWN",
    @ColumnInfo(name = "bridge_descriptor_json") val bridgeDescriptorJson: String? = null,
    @ColumnInfo(name = "bridge_source_session_id") val bridgeSourceSessionId: Long? = null,
    @ColumnInfo(name = "bridge_familiar") val bridgeFamiliar: Boolean? = null,
    @ColumnInfo(name = "output_contract_json") val outputContractJson: String? = null,
)
