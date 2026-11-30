package dev.zen.feature.sequences.session

import android.view.KeyEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SessionKeyRouterTest {
    private val router = SessionKeyRouter()
    private var invocations = 0

    private fun target(consume: Boolean): () -> Boolean = {
        invocations++
        consume
    }

    private fun down(repeat: Int = 0) = router.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, repeat)

    private fun up() = router.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_UP, 0)

    @Test
    fun withoutTarget_volumeDownFallsThrough() {
        assertThat(down()).isFalse()
        assertThat(up()).isFalse()
    }

    @Test
    fun otherKeys_neverReachTarget() {
        router.attach(target(consume = true))
        assertThat(router.dispatch(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, 0)).isFalse()
        assertThat(invocations).isEqualTo(0)
    }

    @Test
    fun consumedPress_countsOnceAndSwallowsRepeatsAndRelease() {
        router.attach(target(consume = true))
        assertThat(down()).isTrue()
        assertThat(down(repeat = 1)).isTrue()
        assertThat(down(repeat = 2)).isTrue()
        assertThat(up()).isTrue()
        assertThat(invocations).isEqualTo(1)
    }

    @Test
    fun declinedPress_fallsThroughToSystemVolume() {
        router.attach(target(consume = false))
        assertThat(down()).isFalse()
        assertThat(down(repeat = 1)).isFalse()
        assertThat(up()).isFalse()
        assertThat(invocations).isEqualTo(1)
    }

    @Test
    fun detach_onlyRemovesTheSameTarget() {
        val attached = target(consume = true)
        router.attach(attached)
        router.detach(target(consume = true))
        assertThat(down()).isTrue()
        assertThat(up()).isTrue()

        router.detach(attached)
        assertThat(down()).isFalse()
    }
}
