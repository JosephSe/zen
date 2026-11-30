package dev.zen.feature.sequences.session

import android.view.KeyEvent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Routes hardware Volume Down from `MainActivity.dispatchKeyEvent` to the visible session screen
 * (plan §4.5). The attached target answers whether a Count stage took the click; anything else
 * falls through so the volume keys keep working normally. Main thread only.
 */
@Singleton
class SessionKeyRouter
@Inject
constructor() {
    private var target: (() -> Boolean)? = null

    /** Whether the last Volume Down press was consumed, so its repeats and release are too. */
    private var consumingPress = false

    fun attach(target: () -> Boolean) {
        this.target = target
    }

    fun detach(target: () -> Boolean) {
        if (this.target === target) {
            this.target = null
            consumingPress = false
        }
    }

    /** @return `true` when the event was consumed. */
    fun dispatch(keyCode: Int, action: Int, repeatCount: Int): Boolean {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        return when (action) {
            KeyEvent.ACTION_DOWN -> {
                // Only the first ACTION_DOWN counts; a held key's auto-repeats are swallowed, not counted.
                if (repeatCount == 0) consumingPress = target?.invoke() == true
                consumingPress
            }

            KeyEvent.ACTION_UP -> consumingPress.also { consumingPress = false }

            else -> false
        }
    }
}
