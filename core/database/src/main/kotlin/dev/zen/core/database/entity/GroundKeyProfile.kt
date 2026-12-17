package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ground_key_profiles")
data class GroundKeyProfile(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "config_json") val configJson: String,
    @ColumnInfo(name = "algorithm_version") val algorithmVersion: Int,
    @ColumnInfo(name = "calibrated_wall") val calibratedWall: Long,
)
