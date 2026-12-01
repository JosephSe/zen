package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.data.VoiceMemoPlayer
import kotlinx.coroutines.CompletableDeferred

/** A position the test moves by hand; [finish] simulates the memo playing to its end. */
class FakeVoiceMemoPlayer(
    private val durations: Map<String, Long> = emptyMap(),
) : VoiceMemoPlayer {
    var loaded: String? = null
    var playing = false
    var position = 0L
    var releases = 0
    private var onComplete: (() -> Unit)? = null
    private var onInterrupted: (() -> Unit)? = null

    /** While set, [play] stays in preparation until it completes. */
    var preparing: CompletableDeferred<Unit>? = null

    override fun durationOf(name: String): Long? = durations[name]

    override suspend fun play(name: String, fromMs: Long, onComplete: () -> Unit, onInterrupted: () -> Unit): Boolean {
        preparing?.await()
        if (name !in durations) return false
        loaded = name
        position = fromMs
        playing = true
        this.onComplete = onComplete
        this.onInterrupted = onInterrupted
        return true
    }

    override fun pause() {
        playing = false
    }

    override fun seekTo(ms: Long) {
        position = ms
    }

    override fun positionMs(): Long = position

    override fun release() {
        releases++
        loaded = null
        playing = false
        position = 0L
    }

    /** A call or another app takes audio focus: the player pauses itself and says so. */
    fun interrupt() {
        playing = false
        onInterrupted?.invoke()
    }

    fun finish() {
        playing = false
        position = 0L
        onComplete?.invoke()
    }
}
