package dev.zen.app

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PendingStartStateTest {
    // Rotating while the notification prompt was up dropped the sit the user had just asked for.
    @Test
    fun aStartWaitingOnTheNotificationPrompt_survivesTheActivityBeingRecreated() {
        val saved = Bundle()
        PendingStartState.save(saved, SequenceId(7L) to SadhanaDepth.DEEP)

        assertThat(PendingStartState.restore(saved)).isEqualTo(SequenceId(7L) to SadhanaDepth.DEEP)
    }

    @Test
    fun nothingWaiting_restoresNothing() {
        val saved = Bundle()
        PendingStartState.save(saved, null)

        assertThat(PendingStartState.restore(saved)).isNull()
        assertThat(PendingStartState.restore(null)).isNull()
    }
}
