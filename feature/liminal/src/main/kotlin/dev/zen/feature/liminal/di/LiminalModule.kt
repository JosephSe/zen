package dev.zen.feature.liminal.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.feature.liminal.LiminalFeatureEntry
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.AcousticProfileRepositoryImpl

@Module
@InstallIn(SingletonComponent::class)
abstract class LiminalModule {
    @Binds
    @IntoSet
    abstract fun bindFeatureEntry(entry: LiminalFeatureEntry): FeatureEntry

    @Binds
    abstract fun bindAcousticProfileRepository(impl: AcousticProfileRepositoryImpl): AcousticProfileRepository
}
