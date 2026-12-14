package dev.zen.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class ZenSettingsDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class ActiveSessionPrefs

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class ActiveLiminalPrefs

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class RecallDraftPrefs

@Module
@InstallIn(SingletonComponent::class)
abstract class DataStoreModule {
    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindActiveSessionDataStore(impl: ActiveSessionDataStoreImpl): ActiveSessionDataStore

    @Binds
    @Singleton
    abstract fun bindActiveLiminalDataStore(impl: ActiveLiminalDataStoreImpl): ActiveLiminalDataStore

    @Binds
    @Singleton
    abstract fun bindActivePracticeCoordinator(impl: ActivePracticeCoordinatorImpl): ActivePracticeCoordinator

    @Binds
    @Singleton
    abstract fun bindRecallDraftStore(impl: RecallDraftStoreImpl): RecallDraftStore

    companion object {
        @Provides
        @Singleton
        @ZenSettingsDataStore
        fun provideZenSettingsDataStore(
            @ApplicationContext context: Context,
            @IoDispatcher ioDispatcher: CoroutineDispatcher,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(SupervisorJob() + ioDispatcher),
            produceFile = { context.preferencesDataStoreFile("zen_settings") },
        )

        @Provides
        @Singleton
        @ActiveSessionPrefs
        fun provideActiveSessionDataStore(
            @ApplicationContext context: Context,
            @IoDispatcher ioDispatcher: CoroutineDispatcher,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(SupervisorJob() + ioDispatcher),
            produceFile = { context.preferencesDataStoreFile("active_session") },
        )

        /** `active_liminal.preferences_pb`: excluded from backup and device transfer. */
        @Provides
        @Singleton
        @ActiveLiminalPrefs
        fun provideActiveLiminalDataStore(
            @ApplicationContext context: Context,
            @IoDispatcher ioDispatcher: CoroutineDispatcher,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(SupervisorJob() + ioDispatcher),
            produceFile = { context.preferencesDataStoreFile("active_liminal") },
        )

        /** `recall_drafts.preferences_pb`: excluded from backup and device transfer with every sharedpref domain. */
        @Provides
        @Singleton
        @RecallDraftPrefs
        fun provideRecallDraftDataStore(
            @ApplicationContext context: Context,
            @IoDispatcher ioDispatcher: CoroutineDispatcher,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(SupervisorJob() + ioDispatcher),
            produceFile = { context.preferencesDataStoreFile("recall_drafts") },
        )
    }
}
