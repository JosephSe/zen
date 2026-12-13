package dev.zen.core.audio

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AudioModule {
    @Binds
    abstract fun bindAudioBackend(impl: AndroidAudioBackend): AudioBackend

    @Binds
    abstract fun bindBellPlayer(impl: BellPlayerImpl): BellPlayer

    @Binds
    abstract fun bindHapticCuePlayer(impl: HapticCuePlayerImpl): HapticCuePlayer

    @Binds
    abstract fun bindSensoryArbiter(impl: SensoryArbiterImpl): SensoryArbiter

    @Binds
    abstract fun bindPranicWavePlayer(impl: PranicWavePlayerImpl): PranicWavePlayer

    @Binds
    abstract fun bindWaveSinkFactory(impl: AudioTrackWaveSinkFactory): WaveSinkFactory

    @Binds
    abstract fun bindStreamVolumes(impl: AndroidStreamVolumes): StreamVolumes

    @Binds
    abstract fun bindAudioRouteMonitor(impl: AndroidAudioRouteMonitor): AudioRouteMonitor
}
