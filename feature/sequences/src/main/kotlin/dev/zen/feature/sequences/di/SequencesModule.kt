package dev.zen.feature.sequences.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dev.zen.core.common.AppInitializer
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.feature.sequences.SequencesFeatureEntry
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.data.SequenceRepositoryImpl
import dev.zen.feature.sequences.data.SessionHistoryRepository
import dev.zen.feature.sequences.data.SessionHistoryRepositoryImpl
import dev.zen.feature.sequences.data.TemplateSeeder
import dev.zen.feature.sequences.session.BootCountProvider
import dev.zen.feature.sequences.session.SessionAlarms
import dev.zen.feature.sequences.session.SessionAlarmsImpl
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.session.SessionControllerImpl
import dev.zen.feature.sequences.session.SessionRestoreInitializer
import dev.zen.feature.sequences.session.SessionServiceLauncher
import dev.zen.feature.sequences.session.SessionServiceLauncherImpl
import dev.zen.feature.sequences.session.SystemBootCountProvider

@Module
@InstallIn(SingletonComponent::class)
abstract class SequencesModule {
    @Binds
    abstract fun bindSequenceRepository(impl: SequenceRepositoryImpl): SequenceRepository

    @Binds
    @IntoSet
    abstract fun bindFeatureEntry(entry: SequencesFeatureEntry): FeatureEntry

    @Binds
    @IntoSet
    abstract fun bindTemplateSeeder(seeder: TemplateSeeder): AppInitializer

    @Binds
    @IntoSet
    abstract fun bindSessionRestoreInitializer(initializer: SessionRestoreInitializer): AppInitializer

    @Binds
    abstract fun bindSessionController(impl: SessionControllerImpl): SessionController

    @Binds
    abstract fun bindSessionAlarms(impl: SessionAlarmsImpl): SessionAlarms

    @Binds
    abstract fun bindSessionServiceLauncher(impl: SessionServiceLauncherImpl): SessionServiceLauncher

    @Binds
    abstract fun bindBootCountProvider(impl: SystemBootCountProvider): BootCountProvider

    @Binds
    abstract fun bindSessionHistoryRepository(impl: SessionHistoryRepositoryImpl): SessionHistoryRepository
}
