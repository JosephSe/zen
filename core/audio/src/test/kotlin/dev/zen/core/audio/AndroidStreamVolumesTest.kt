package dev.zen.core.audio

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidStreamVolumesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audio = context.getSystemService(AudioManager::class.java)

    @Test
    fun observe_reportsTheStepNow_andAfterAVolumeKeyPress_once() = runTest {
        val volumes = AndroidStreamVolumes(context, StandardTestDispatcher(testScheduler))
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val seen = mutableListOf<StreamStep>()
        backgroundScope.launch { volumes.observe(AudioOutput.ALARM).collect { seen += it } }
        runCurrent()
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        assertThat(seen).containsExactly(StreamStep(2, max))

        advanceTimeBy(3_500L)
        assertThat(seen).hasSize(1) // unchanged steps are not repeated

        audio.setStreamVolume(AudioManager.STREAM_ALARM, 4, 0)
        advanceTimeBy(1_000L)
        assertThat(seen).containsExactly(StreamStep(2, max), StreamStep(4, max)).inOrder()
    }
}
