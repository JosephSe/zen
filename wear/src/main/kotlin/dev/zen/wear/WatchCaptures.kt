package dev.zen.wear

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.wrist.WristHandshake
import dev.zen.core.wrist.WristHandshakeAck
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristPracticeInput
import dev.zen.core.wrist.WristPracticeReceipt
import dev.zen.core.wrist.WristProtocol
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** Local recall survives process death. Never replay a stale capture at a later practice. */
internal object WatchCaptures {
    private val queueState = MutableStateFlow<List<WristPracticeInput>>(emptyList())
    val pending = queueState.asStateFlow()
    private fun prefs(context: Context) = context.getSharedPreferences("watch-captures", Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        queueState.value = prefs(context).getStringSet("queue", emptySet()).orEmpty().mapNotNull {
            runCatching { WristProtocol.decodePracticeInput(Base64.decode(it, Base64.NO_WRAP)) }.getOrNull()
        }.sortedBy { it.sourceSequence }
    }

    private fun persist(context: Context, items: List<WristPracticeInput>, seq: Long? = null): Boolean {
        val queue = items.takeLast(32)
        val encoded = queue.map { Base64.encodeToString(WristProtocol.encodePracticeInput(it), Base64.NO_WRAP) }.toSet()
        val editor = prefs(context).edit().putStringSet("queue", encoded)
        if (seq != null) editor.putLong("sequence", seq)
        if (!editor.commit()) return false
        queueState.value = queue
        return true
    }

    @Synchronized
    internal fun enqueue(context: Context, ack: WristHandshakeAck, tag: PhenomenonTag?): WristPracticeInput? {
        val token = ack.practiceToken ?: return null
        if (!ack.accepted || ack.protocolVersion != WristProtocol.PROTOCOL_VERSION || (tag != null && ack.reason != "SILENT_GLYPHS")) return null
        load(context)
        val seq = prefs(context).getLong("sequence", 0) + 1
        val kind = when (ack.reason) {
            "COUNT_SIT" -> "COUNT_TAP"
            "WBTB_WAKE" -> "NIGHT_WAKE_ACK"
            else -> "NIGHT_BOOKMARK"
        }
        val input = WristPracticeInput(
            practiceToken = token,
            stageInstanceId = ack.stageInstanceId,
            eventId = UUID.randomUUID().toString(),
            sourceSequence = seq,
            kind = kind,
            sourceBootId = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
            tag = tag?.name,
        )
        return input.takeIf { persist(context, pending.value + input, seq) }
    }

    fun send(context: Context, link: WristLink, ack: WristHandshakeAck, tag: PhenomenonTag?) {
        val start = SystemClock.elapsedRealtime()
        WristRuntime.scope.launch {
            val input = enqueue(context, ack, tag)
            if (input == null) {
                WristRuntime.onPhoneUnreachable()
                return@launch
            }
            retry(input, { SystemClock.elapsedRealtime() - start }, { link.transportAvailable && input in pending.value }) { aged ->
                launch { link.send(WristProtocol.PRACTICE_INPUT, WristProtocol.encodePracticeInput(aged)) }
            }
            if (link.transportAvailable) link.send(WristProtocol.HANDSHAKE, WristProtocol.encodeHandshake(WristHandshake()))
        }
    }

    internal suspend fun retry(input: WristPracticeInput, age: () -> Long, waiting: () -> Boolean, send: (WristPracticeInput) -> Unit) {
        for (offset in listOf(0L, 250L, 750L)) {
            delay((offset - age()).coerceAtLeast(0))
            if (!waiting()) return
            send(input.copy(ageMs = age()))
        }
    }

    @Synchronized
    fun receive(context: Context, receipt: WristPracticeReceipt) {
        load(context)
        val item = pending.value.firstOrNull { matches(it, receipt) } ?: return
        if (!persist(context, pending.value - item)) return
        WristRuntime.onPracticeReceipt(receipt)
        val vibes = WristVibes(context)
        val tag = PhenomenonTag.entries.find { it.name == item.tag }
        if (tag != null && receipt.detail == "BOOKMARKED") {
            vibes.glyph(tag)
        } else {
            vibes.playFeather(WristFeedback.tapAnswer(WristRuntime.mapReceiptToTapResult(receipt)))
        }
    }

    fun matches(input: WristPracticeInput, receipt: WristPracticeReceipt) = receipt.protocolVersion == WristProtocol.PROTOCOL_VERSION && receipt.practiceToken == input.practiceToken &&
        receipt.eventId == input.eventId && receipt.sourceSequence == input.sourceSequence &&
        receipt.status in setOf("ACCEPTED", "DUPLICATE") &&
        when (input.kind) {
            "COUNT_TAP" -> receipt.detail in setOf("COUNTED", "STAGE_ADVANCED", "BEAD", "STAGE_COMPLETE", "Bead", "Milestone", "StageComplete", "MILESTONE")
            "NIGHT_WAKE_ACK" -> receipt.detail == "WAKE_ACKNOWLEDGED"
            "NIGHT_BOOKMARK" -> receipt.detail == "BOOKMARKED" || receipt.detail == "WAKE_ACKNOWLEDGED"
            else -> false
        }
}
