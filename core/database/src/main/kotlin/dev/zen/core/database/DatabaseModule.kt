package dev.zen.core.database

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.dao.SequenceDao
import dev.zen.core.database.dao.SessionLogDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideZenDatabase(
        @ApplicationContext context: Context,
    ): ZenDatabase {
        CapsuleRestoreJournal.rollbackIfNeeded(context)
        return Room.databaseBuilder(
            context,
            ZenDatabase::class.java,
            "zen.db",
        )
            .addMigrations(*ZenMigrations.ALL)
            .addCallback(ZenMigrations.SeedCallback)
            .build()
    }

    @Provides
    fun provideSequenceDao(database: ZenDatabase): SequenceDao = database.sequenceDao()

    @Provides
    fun provideSessionLogDao(database: ZenDatabase): SessionLogDao = database.sessionLogDao()

    @Provides
    fun provideLiminalDao(database: ZenDatabase): LiminalDao = database.liminalDao()
}
