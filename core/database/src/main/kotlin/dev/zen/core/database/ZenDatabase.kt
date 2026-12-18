package dev.zen.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.dao.SequenceDao
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.ArrivalAggregate
import dev.zen.core.database.entity.DreamFragmentGroupEntity
import dev.zen.core.database.entity.DreamFragmentMemberEntity
import dev.zen.core.database.entity.GroundKeyProfile
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalProfileEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.core.database.entity.NightAnchorObservation
import dev.zen.core.database.entity.ResonanceLink
import dev.zen.core.database.entity.SequenceEntity
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.database.entity.StageEntity

@Database(
    entities = [
        GroundKeyProfile::class,
        ArrivalAggregate::class,
        NightAnchorObservation::class,
        ResonanceLink::class,
        SequenceEntity::class,
        StageEntity::class,
        SessionLogEntity::class,
        LiminalProfileEntity::class,
        LiminalSessionEntity::class,
        LiminalEventEntity::class,
        DreamFragmentGroupEntity::class,
        DreamFragmentMemberEntity::class,
    ],
    version = 14,
    exportSchema = true,
)
abstract class ZenDatabase : RoomDatabase() {
    abstract fun sequenceDao(): SequenceDao

    abstract fun sessionLogDao(): SessionLogDao

    abstract fun liminalDao(): LiminalDao
}
