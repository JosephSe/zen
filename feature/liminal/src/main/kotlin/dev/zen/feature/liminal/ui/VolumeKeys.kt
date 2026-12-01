package dev.zen.feature.liminal.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.zen.core.audio.streamType
import dev.zen.core.common.AudioOutput

/**
 * While shown, the hardware volume keys set [output]'s stream (an acoustic profile's) instead of the
 * ringer or media, so the step the floor is measured at is the one the keys move. `null` leaves them be.
 */
@Composable
internal fun VolumeKeysAdjust(output: AudioOutput?) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    DisposableEffect(activity, output) {
        if (output == null) return@DisposableEffect onDispose {}
        val previous = activity.volumeControlStream
        activity.volumeControlStream = output.streamType()
        onDispose { activity.volumeControlStream = previous }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
