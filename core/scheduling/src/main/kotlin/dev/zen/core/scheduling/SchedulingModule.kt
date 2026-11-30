package dev.zen.core.scheduling

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class SchedulingModule {
    @Binds
    abstract fun bindAlarmScheduler(impl: AlarmClockSchedulerImpl): AlarmScheduler

    @Binds
    abstract fun bindBackgroundReliabilityChecker(impl: AndroidBackgroundReliabilityChecker): BackgroundReliabilityChecker
}
