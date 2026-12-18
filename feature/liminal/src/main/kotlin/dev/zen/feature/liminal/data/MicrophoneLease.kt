package dev.zen.feature.liminal.data

import java.util.concurrent.atomic.AtomicBoolean

/** One microphone user at a time. Voice memos and Acoustic Horizon share this. */
object MicrophoneLease {
    private val held = AtomicBoolean(false)

    fun tryAcquire(): Boolean = held.compareAndSet(false, true)

    fun release() {
        held.set(false)
    }
}
