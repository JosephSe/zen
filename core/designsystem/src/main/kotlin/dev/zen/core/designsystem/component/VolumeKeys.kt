package dev.zen.core.designsystem.component

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.streamType

/**
 * While shown, the hardware volume keys set [output]'s stream (the one bells or chimes play on)
 * instead of whatever Android would pick, so a warning about that stream can be fixed with them.
 * `null` leaves them be.
 */
@Composable
fun VolumeKeysAdjust(output: AudioOutput?) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    val token = remember { Any() }
    DisposableEffect(activity, output) {
        if (output == null) return@DisposableEffect onDispose {}
        val requests = WindowRequests.of(activity.window.decorView)
        activity.volumeControlStream = requests.requestVolumeStream(token, output.streamType(), activity.volumeControlStream)
        onDispose { activity.volumeControlStream = requests.releaseVolumeStream(token) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
