package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sequences")
data class SequenceEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "prep_seconds", defaultValue = "0")
    val prepSeconds: Int = 0,
    @Embedded(prefix = "start_bell_")
    val startBell: BellColumns? = null,
    @Embedded(prefix = "final_bell_")
    val finalBell: BellColumns = BellColumns(sound = "gong_temple", strikes = 3),
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    /** v4: stage openings step up the pitched bowl ladder (plan 0003 §2.2). */
    @ColumnInfo(name = "harmonic_progression", defaultValue = "0")
    val harmonicProgression: Boolean = false,
    @ColumnInfo(name = "bridge_choice") val bridgeChoice: String? = null,
)
