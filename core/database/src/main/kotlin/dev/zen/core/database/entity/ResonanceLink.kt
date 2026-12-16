package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "resonance_links",
    foreignKeys = [ForeignKey(entity = SessionLogEntity::class, parentColumns = ["id"], childColumns = ["source_session_id"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index(value = ["source_session_id"])],
)
data class ResonanceLink(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "source_session_id") val sourceSessionId: Long?,
    @ColumnInfo(name = "descriptor_json") val descriptorJson: String,
    @ColumnInfo(name = "created_wall") val createdWall: Long,
    @ColumnInfo(name = "expires_wall") val expiresWall: Long,
    val note: String? = null,
    val consumed: Boolean = false,
) {
    fun eligible(now: Long) = !consumed && sourceSessionId != null && now in createdWall until expiresWall
}

data class SitTone(
    @Embedded val link: ResonanceLink,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    val outcome: String,
)
