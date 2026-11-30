package dev.zen.app.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import dev.zen.core.designsystem.FeatureEntry

@Module
@InstallIn(SingletonComponent::class)
abstract class FeatureRegistryModule {
    @Multibinds
    abstract fun featureEntries(): Set<FeatureEntry>
}
