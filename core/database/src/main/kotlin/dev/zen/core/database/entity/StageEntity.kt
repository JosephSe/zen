package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "stages",
    foreignKeys = [
        ForeignKey(
            entity = SequenceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sequence_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sequence_id", "position"], unique = true),
    ],
)
data class StageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "sequence_id")
    val sequenceId: Long,
    @ColumnInfo(name = "position")
    val position: Int,
    @ColumnInfo(name = "name", defaultValue = "")
    val name: String = "",
    @ColumnInfo(name = "spec_type")
    val specType: String,
    @ColumnInfo(name = "duration_seconds", defaultValue = "0")
    val durationSeconds: Int = 0,
    @ColumnInfo(name = "target_count", defaultValue = "0")
    val targetCount: Int = 0,
    @ColumnInfo(name = "milestone_every", defaultValue = "12")
    val milestoneEvery: Int = 12,
    @ColumnInfo(name = "min_interval_ms", defaultValue = "3000")
    val minIntervalMs: Long = 3_000L,
    @Embedded(prefix = "horizon_bell_")
    val horizonBell: BellColumns? = null,
    @Embedded(prefix = "bell_")
    val bell: BellColumns,
    /** v3: Organic Pranic Wave pacer (plan 0003 §1.2). */
    @Embedded(prefix = "wave_")
    val wave: PranicWaveColumns = PranicWaveColumns(),
    /** v4: Sadhana Depth `SHORT` bead target for Count stages; `NULL` = default (plan 0003 §2.1). */
    @ColumnInfo(name = "short_count")
    val shortCount: Int? = null,
    /** v4: Sadhana Depth `DEEP` bead target for Count stages; `NULL` = default. */
    @ColumnInfo(name = "deep_count")
    val deepCount: Int? = null,
    /** v6: Repeat blocks (`spec_type = ROUNDS`): how many rounds; `0` for other kinds. */
    @ColumnInfo(name = "rounds", defaultValue = "0")
    val rounds: Int = 0,
    /** v6: the break between rounds, in seconds. */
    @ColumnInfo(name = "rest_seconds", defaultValue = "0")
    val restSeconds: Int = 0,
    /** v6: the block's steps as a JSON array of `{name, seconds}`; `NULL` for other kinds. */
    @ColumnInfo(name = "round_steps")
    val roundSteps: String? = null,
    /** v6: the bell that marks each change inside a Repeat block. */
    @Embedded(prefix = "step_bell_")
    val stepBell: BellColumns? = null,
    @ColumnInfo(name = "input_policy_json") val inputPolicyJson: String? = null,
)
