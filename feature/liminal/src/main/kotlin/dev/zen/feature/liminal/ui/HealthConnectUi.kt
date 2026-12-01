package dev.zen.feature.liminal.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.health.connect.HealthConnectManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import dev.zen.feature.liminal.data.SleepStageSource

/** Asks Health Connect for the sleep read; [onResult] gets whether it was allowed. */
@Composable
internal fun rememberHealthPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            onResult(result[SleepStageSource.PERMISSION] == true)
        }
    return { launcher.launch(arrayOf(SleepStageSource.PERMISSION)) }
}

/** Zen's page in Health Connect, for when the request was refused (Android stops asking after that). */
internal fun openHealthConnectSettings(context: Context) {
    val intent = Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS).putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Log.w("ZenHealthConnect", "Health Connect settings unavailable", e)
    }
}
