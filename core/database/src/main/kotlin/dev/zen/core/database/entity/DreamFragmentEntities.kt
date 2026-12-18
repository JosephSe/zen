package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Remembered order of a night, independent of wall-clock chronology (plan 0006 F). */
@Entity(
    tableName = "dream_fragment_groups",
    foreignKeys = [
        ForeignKey(
            entity = LiminalSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["night_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("night_id")],
)
data class DreamFragmentGroupEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "night_id")
    val nightId: Long,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
)

@Entity(
    tableName = "dream_fragment_members",
    foreignKeys = [
        ForeignKey(
            entity = DreamFragmentGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["group_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = LiminalEventEntity::class,
            parentColumns = ["id"],
            childColumns = ["event_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("group_id"), Index(value = ["event_id"], unique = true)],
)
data class DreamFragmentMemberEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "group_id")
    val groupId: Long,
    @ColumnInfo(name = "event_id")
    val eventId: Long,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
)
