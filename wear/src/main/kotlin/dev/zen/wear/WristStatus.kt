package dev.zen.wear

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** How long a tap answer or an "unreachable" notice stays on the watch face. */
internal const val STATUS_VISIBLE_MS = 4_000L

/**
 * [text] for [visibleMs] after [key] last changed, then `null`: a stale "Bookmarked" at 4 AM reads
 * as the last thing that happened. A new [key] (even for the same text) shows it again.
 */
@Composable
internal fun rememberExpiringStatus(key: Any?, text: String?, visibleMs: Long = STATUS_VISIBLE_MS): String? {
    var expired by remember(key) { mutableStateOf(text == null || visibleMs <= 0L) }
    LaunchedEffect(key, text == null) {
        if (text == null || visibleMs <= 0L) {
            expired = true
            return@LaunchedEffect
        }
        delay(visibleMs)
        expired = true
    }
    return if (expired) null else text
}
