package dev.zen.app.wrist

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import dev.zen.core.wrist.GmsWristLink
import dev.zen.core.wrist.WristCueDeclineHandler
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristVerdicts
import javax.inject.Singleton

/** The phone's end of the optional Pixel Watch link (plan 0003 K5). */
@Module
@InstallIn(SingletonComponent::class)
abstract class WristModule {
    /** Each practice answers wrist taps while it runs. */
    @Multibinds
    abstract fun wristTapHandlers(): Set<WristTapHandler>

    /** Each practice that sends Ghost Chimes to the watch hears when the watch cannot buzz. */
    @Multibinds
    abstract fun wristCueDeclineHandlers(): Set<WristCueDeclineHandler>

    companion object {
        @Provides
        @Singleton
        fun provideWristLink(
            @ApplicationContext context: Context,
        ): WristLink = GmsWristLink(context, WristProtocol.WATCH_CAPABILITY)

        @Provides
        @Singleton
        fun provideWristVerdicts(): WristVerdicts = WristVerdicts()
    }
}
