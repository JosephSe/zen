package dev.zen.feature.sequences.session

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.feature.sequences.domain.SessionOutcome
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SessionCompletionNotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val notifications = SessionNotifications(app)

    @Before
    fun allowNotifications() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.ensureChannel()
    }

    private fun finished(name: String, outcome: SessionOutcome) = SessionNotificationModel(
        sequenceName = name,
        phase = SessionPhase.TIMED,
        stageIndex = 0,
        stageCount = 1,
        stageName = "",
        isPaused = false,
        chronometer = null,
        pausedRemainingMs = null,
        currentCount = 0,
        targetCount = 0,
        outcome = outcome,
        meditatedMs = 1_200_000L,
    )

    private fun posted(): List<Notification> = shadowOf(manager).allNotifications

    // A blank sequence name gave a summary that began with " · 20:00 meditated".
    @Test
    fun anUntitledSit_isNamedLikeTheSessionScreenNamesIt() {
        notifications.postCompletion(finished(name = "  ", outcome = SessionOutcome.COMPLETED))

        val text = posted().single().extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertThat(text).startsWith("Sadhana")
    }

    // Ending a sit yourself, at the screen, does not need a notification saying it ended.
    @Test
    fun aSitEndedByHand_postsNothing() {
        notifications.postCompletion(finished(name = "Dawn", outcome = SessionOutcome.ENDED_EARLY))

        assertThat(posted()).isEmpty()
    }
}
