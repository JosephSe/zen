package dev.zen.wear

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.wrist.WristHandshakeAck
import dev.zen.core.wrist.WristPracticeInput
import dev.zen.core.wrist.WristPracticeReceipt
import dev.zen.core.wrist.WristProtocol
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WatchCapturesTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun retryPreservesIdentityAndStopsAtFirstReceipt() = runTest {
        val input = WristPracticeInput(practiceToken = "n", eventId = "uuid", sourceSequence = 5, sourceBootId = 1, kind = "NIGHT_BOOKMARK", tag = "OBE_EXIT")
        val sent = mutableListOf<WristPracticeInput>()
        WatchCaptures.retry(input, { testScheduler.currentTime }, { true }) { sent += it }
        assertThat(sent).containsExactly(input, input.copy(ageMs = 250), input.copy(ageMs = 750)).inOrder()
        sent.clear()
        val start = testScheduler.currentTime
        WatchCaptures.retry(input, { testScheduler.currentTime - start }, { sent.isEmpty() }) { sent += it }
        assertThat(sent).containsExactly(input)
    }

    @Test
    fun localQueueSurvivesReloadAndDelayedReceiptRemovesOnlyItsOwnEvent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ack = WristHandshakeAck(accepted = true, practiceToken = "night", reason = "SILENT_GLYPHS")
        val items = List(33) { requireNotNull(WatchCaptures.enqueue(context, ack, PhenomenonTag.LUCID_DREAM)) }
        WatchCaptures.load(context)
        assertThat(WatchCaptures.pending.value).containsExactlyElementsIn(items.drop(1)).inOrder()
        val second = items[1]
        val receipt = WristPracticeReceipt(practiceToken = "night", eventId = second.eventId, sourceSequence = second.sourceSequence, status = "ACCEPTED", detail = "BOOKMARKED")
        WatchCaptures.receive(context, receipt)
        WatchCaptures.receive(context, receipt)
        WatchCaptures.load(context)
        assertThat(WatchCaptures.pending.value).containsExactlyElementsIn(items.drop(2)).inOrder()
    }

    @Test
    fun onlyMatchingDurableReceiptsConfirmTaggedCapture() {
        val input = WristPracticeInput(practiceToken = "night", eventId = "id", kind = "NIGHT_BOOKMARK", sourceSequence = 4, sourceBootId = 1, ageMs = 750, tag = "LUCID_DREAM")
        assertThat(WristProtocol.decodePracticeInput(WristProtocol.encodePracticeInput(input))).isEqualTo(input)
        val ack = WristPracticeReceipt(practiceToken = "night", eventId = "id", sourceSequence = 4, status = "ACCEPTED", detail = "BOOKMARKED")
        assertThat(WatchCaptures.matches(input, ack)).isTrue()
        assertThat(WatchCaptures.matches(input, ack.copy(status = "DUPLICATE"))).isTrue()
        for (bad in listOf(ack.copy(eventId = "old"), ack.copy(sourceSequence = 5), ack.copy(practiceToken = "other"), ack.copy(status = "SAVE_FAILED"), ack.copy(status = "DUPLICATE", detail = "IGNORED"))) {
            assertThat(WatchCaptures.matches(input, bad)).isFalse()
        }
    }
}
