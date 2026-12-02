package dev.zen.core.designsystem.component

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.WeakHashMap

/**
 * Hides the system bars while on screen; a swipe reveals them transiently. They are hidden again on
 * every resume (coming back from another app or the lock screen shows them), and shown only once no
 * screen on this window asks for them to be hidden.
 */
@Composable
fun ImmersiveModeEffect() {
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val token = remember { Any() }
    DisposableEffect(view, lifecycleOwner) {
        val window = view.context.findHostActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val requests = WindowRequests.of(view)
        val apply = {
            if (requests.immersive) {
                controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller?.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        requests.setImmersive(token, true)
        apply()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) apply() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            requests.setImmersive(token, false)
            apply()
        }
    }
}

/**
 * Insets for screens under [ImmersiveModeEffect]: the camera cutout plus where the system bars rest.
 *
 * Hidden bars report zero insets, so `systemBarsPadding()` lets text slide under a punch-hole camera
 * in full screen. Using the bars' resting size also keeps the layout still when a swipe reveals them.
 */
@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.immersiveSafe: WindowInsets
    @Composable
    @NonRestartableComposable
    get() = systemBarsIgnoringVisibility.union(displayCutout)

/** Keeps the display awake while [keepScreenOn] is true and this composable is on screen. */
@Composable
fun KeepScreenOnEffect(keepScreenOn: Boolean) {
    val view = LocalView.current
    val token = remember { Any() }
    DisposableEffect(view, keepScreenOn) {
        val requests = WindowRequests.of(view)
        requests.setKeepScreenOn(token, keepScreenOn)
        view.keepScreenOn = requests.keepScreenOn
        onDispose {
            requests.setKeepScreenOn(token, false)
            view.keepScreenOn = requests.keepScreenOn
        }
    }
}

/**
 * Window settings several screens may hold at once: both sides of a navigation transition run their
 * effects together, and the outgoing screen's clean-up comes last. Each composable holds a request
 * under its own token; screen-on and immersive follow whether anyone still asks, brightness follows
 * the newest request, and the window's own brightness returns when the last one goes.
 */
internal class WindowRequests {
    private val keepOnTokens = mutableSetOf<Any>()
    private val immersiveTokens = mutableSetOf<Any>()
    private val brightnessByToken = LinkedHashMap<Any, Float>()
    private var ownBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private val volumeStreamByToken = LinkedHashMap<Any, Int>()
    private var ownVolumeStream = AudioManager.USE_DEFAULT_STREAM_TYPE

    val keepScreenOn: Boolean get() = keepOnTokens.isNotEmpty()
    val immersive: Boolean get() = immersiveTokens.isNotEmpty()

    fun setKeepScreenOn(token: Any, on: Boolean) {
        if (on) keepOnTokens += token else keepOnTokens -= token
    }

    fun setImmersive(token: Any, on: Boolean) {
        if (on) immersiveTokens += token else immersiveTokens -= token
    }

    /** Adds [token]'s [brightness] as the newest request; [current] is kept as the window's own on the first. */
    fun requestBrightness(token: Any, brightness: Float, current: Float): Float {
        if (brightnessByToken.isEmpty()) ownBrightness = current
        brightnessByToken.remove(token)
        brightnessByToken[token] = brightness
        return brightness
    }

    /** Drops [token]'s request and returns what the window should show now. */
    fun releaseBrightness(token: Any): Float {
        brightnessByToken.remove(token)
        return brightnessByToken.values.lastOrNull() ?: ownBrightness
    }

    /** Adds [token]'s [stream] as the newest request; [current] is kept as the activity's own on the first. */
    fun requestVolumeStream(token: Any, stream: Int, current: Int): Int {
        if (volumeStreamByToken.isEmpty()) ownVolumeStream = current
        volumeStreamByToken.remove(token)
        volumeStreamByToken[token] = stream
        return stream
    }

    /** Drops [token]'s request and returns what the activity should use now. */
    fun releaseVolumeStream(token: Any): Int {
        volumeStreamByToken.remove(token)
        return volumeStreamByToken.values.lastOrNull() ?: ownVolumeStream
    }

    companion object {
        private val byView = WeakHashMap<View, WindowRequests>()

        fun of(view: View): WindowRequests = synchronized(byView) { byView.getOrPut(view) { WindowRequests() } }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
