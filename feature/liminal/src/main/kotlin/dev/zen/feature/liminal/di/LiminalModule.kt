package dev.zen.feature.liminal.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dev.zen.core.common.AppInitializer
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.wrist.WristCueDeclineHandler
import dev.zen.core.wrist.WristTapHandler
import dev.zen.feature.liminal.LiminalFeatureEntry
import dev.zen.feature.liminal.LiminalInsightsFeatureEntry
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.AcousticProfileRepositoryImpl
import dev.zen.feature.liminal.data.AndroidMicPermission
import dev.zen.feature.liminal.data.AndroidPowerStatus
import dev.zen.feature.liminal.data.HealthConnectSleepSource
import dev.zen.feature.liminal.data.MediaVoiceMemoPlayer
import dev.zen.feature.liminal.data.MediaVoiceMemoRecorder
import dev.zen.feature.liminal.data.MicPermission
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.NightHistoryRepositoryImpl
import dev.zen.feature.liminal.data.PowerStatus
import dev.zen.feature.liminal.data.PracticeLogRepository
import dev.zen.feature.liminal.data.PracticeLogRepositoryImpl
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.data.VoiceMemoPlayer
import dev.zen.feature.liminal.data.VoiceMemoRecorder
import dev.zen.feature.liminal.data.VoiceMemoStore
import dev.zen.feature.liminal.session.AccelerometerSource
import dev.zen.feature.liminal.session.AndroidAccelerometerSource
import dev.zen.feature.liminal.session.LiminalAlarms
import dev.zen.feature.liminal.session.LiminalAlarmsImpl
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.liminal.session.LiminalControllerImpl
import dev.zen.feature.liminal.session.LiminalRestoreInitializer
import dev.zen.feature.liminal.session.LiminalServiceLauncher
import dev.zen.feature.liminal.session.LiminalServiceLauncherImpl
import dev.zen.feature.liminal.session.LiminalWristTapHandler
import dev.zen.feature.liminal.session.RemGates
import dev.zen.feature.liminal.session.RemGatesImpl
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LiminalModule {
    @Binds
    @IntoSet
    abstract fun bindFeatureEntry(entry: LiminalFeatureEntry): FeatureEntry

    @Binds
    @IntoSet
    abstract fun bindInsightsFeatureEntry(entry: LiminalInsightsFeatureEntry): FeatureEntry

    @Binds
    abstract fun bindAcousticProfileRepository(impl: AcousticProfileRepositoryImpl): AcousticProfileRepository

    @Binds
    abstract fun bindNightHistoryRepository(impl: NightHistoryRepositoryImpl): NightHistoryRepository

    @Binds
    abstract fun bindPowerStatus(impl: AndroidPowerStatus): PowerStatus

    @Binds
    abstract fun bindLiminalController(impl: LiminalControllerImpl): LiminalController

    @Binds
    abstract fun bindLiminalAlarms(impl: LiminalAlarmsImpl): LiminalAlarms

    @Binds
    abstract fun bindLiminalServiceLauncher(impl: LiminalServiceLauncherImpl): LiminalServiceLauncher

    @Binds
    abstract fun bindRemGates(impl: RemGatesImpl): RemGates

    @Binds
    abstract fun bindAccelerometerSource(impl: AndroidAccelerometerSource): AccelerometerSource

    @Binds
    @IntoSet
    abstract fun bindLiminalRestoreInitializer(initializer: LiminalRestoreInitializer): AppInitializer

    @Binds
    abstract fun bindMicPermission(impl: AndroidMicPermission): MicPermission

    @Binds
    abstract fun bindVoiceMemoRecorder(impl: MediaVoiceMemoRecorder): VoiceMemoRecorder

    @Binds
    abstract fun bindVoiceMemoPlayer(impl: MediaVoiceMemoPlayer): VoiceMemoPlayer

    @Binds
    abstract fun bindPracticeLogRepository(impl: PracticeLogRepositoryImpl): PracticeLogRepository

    @Binds
    abstract fun bindSleepStageSource(impl: HealthConnectSleepSource): SleepStageSource

    @Binds
    @IntoSet
    abstract fun bindWristTapHandler(handler: LiminalWristTapHandler): WristTapHandler

    @Binds
    @IntoSet
    abstract fun bindWristCueDeclineHandler(impl: LiminalControllerImpl): WristCueDeclineHandler

    companion object {
        @Provides
        @Singleton
        fun provideVoiceMemoStore(
            @ApplicationContext context: Context,
        ): VoiceMemoStore = VoiceMemoStore(File(context.filesDir, VoiceMemoStore.DIR))
    }
}
