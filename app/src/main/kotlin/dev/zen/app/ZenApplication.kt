package dev.zen.app

import android.app.Application
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import dev.zen.core.common.AppInitializer
import dev.zen.core.common.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ZenApplication : Application() {
    @Inject
    lateinit var initializers: Set<@JvmSuppressWildcards AppInitializer>

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        initializers.forEach { initializer ->
            applicationScope.launch {
                runCatching { initializer.initialize() }
                    .onFailure { Log.e(TAG, "AppInitializer ${initializer::class.java.simpleName} failed", it) }
            }
        }
    }

    private companion object {
        const val TAG = "ZenApplication"
    }
}
