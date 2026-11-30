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
import dev.zen.feature.sequences.data.TemplateSeeder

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
}
