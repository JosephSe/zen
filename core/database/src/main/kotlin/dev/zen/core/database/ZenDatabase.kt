package dev.zen.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import dev.zen.core.database.dao.SequenceDao
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.SequenceEntity
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.database.entity.StageEntity

@Database(
    entities = [
        SequenceEntity::class,
        StageEntity::class,
        SessionLogEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class ZenDatabase : RoomDatabase() {
    abstract fun sequenceDao(): SequenceDao

    abstract fun sessionLogDao(): SessionLogDao
}
