package dev.zen.core.database.entity

import androidx.room.ColumnInfo

data class BellColumns(
    @ColumnInfo(name = "sound")
    val sound: String,
    @ColumnInfo(name = "strikes")
    val strikes: Int = 1,
    @ColumnInfo(name = "vibrate", defaultValue = "0")
    val vibrate: Boolean = false,
    @ColumnInfo(name = "ears_sealed", defaultValue = "0")
    val earsSealed: Boolean = false,
)
