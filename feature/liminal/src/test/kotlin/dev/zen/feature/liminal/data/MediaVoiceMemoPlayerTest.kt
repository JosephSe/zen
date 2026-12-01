package dev.zen.feature.liminal.data

import android.app.Application
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class MediaVoiceMemoPlayerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val audio = shadowOf(context.getSystemService(AudioManager::class.java))
    private val name = "night_1_2.m4a"
    private val store by lazy { VoiceMemoStore(tmp.newFolder(VoiceMemoStore.DIR)) }
    private var interruptions = 0

    private fun TestScope.player(): MediaVoiceMemoPlayer {
        val file = requireNotNull(store.fileFor(name))
        file.writeText("aac")
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(file.absolutePath), ShadowMediaPlayer.MediaInfo(42_000, 0))
        return MediaVoiceMemoPlayer(context, store, StandardTestDispatcher(testScheduler))
    }

    private fun TestScope.start(player: MediaVoiceMemoPlayer) = async(UnconfinedTestDispatcher(testScheduler)) {
        player.play(name, fromMs = 0L, onComplete = {}, onInterrupted = { interruptions++ })
    }

    private fun loseFocus(change: Int) {
        val request = requireNotNull(audio.lastAudioFocusRequest)
        request.listener.onAudioFocusChange(change)
    }

    @Test
    fun preparationHappensOnTheIoDispatcher() = runTest {
        val player = player()

        val playing = start(player)
        assertThat(playing.isCompleted).isFalse()
        runCurrent()

        assertThat(playing.await()).isTrue()
        player.release()
    }

    @Test
    fun releasingWhileItPrepares_startsNothing() = runTest {
        val player = player()
        val playing = start(player)

        player.release()
        runCurrent()

        assertThat(playing.await()).isFalse()
        assertThat(audio.lastAudioFocusRequest).isNull()
    }

    @Test
    fun playbackTakesAudioFocus_andPauseGivesItBack() = runTest {
        val player = player()
        start(player)
        runCurrent()
        val request = requireNotNull(audio.lastAudioFocusRequest)
        assertThat(request.durationHint).isEqualTo(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)

        player.pause()

        assertThat(audio.lastAbandonedAudioFocusRequest).isEqualTo(request.audioFocusRequest)
        player.release()
    }

    @Test
    fun losingAudioFocus_pausesAndSaysSo() = runTest {
        val player = player()
        start(player)
        runCurrent()

        loseFocus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)

        assertThat(interruptions).isEqualTo(1)
        assertThat(audio.lastAbandonedAudioFocusRequest).isNotNull()
        player.release()
    }

    @Test
    fun refusedAudioFocus_doesNotPlay() = runTest {
        val player = player()
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

        val playing = start(player)
        runCurrent()

        assertThat(playing.await()).isFalse()
        player.release()
    }
}
