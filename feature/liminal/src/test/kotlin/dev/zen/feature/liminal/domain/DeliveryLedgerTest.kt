package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DeliveryLedgerTest {
    @Test
    fun onlyPlayerConfirmedPlaybackIsEmitted() {
        val events = listOf(
            cue("EMITTED", "cue-a"),
            cue(null, "cue-b"),
            cue("LEGACY_ATTEMPT", "cue-c"),
            cue("DELIVERY_UNCERTAIN", "cue-d"),
            cue("SKIPPED", "cue-e"),
            NightLogEvent(NightEventKind.GHOST_CUE_DEFERRED, 50, cueUuid = "cue-f"),
        )
        val rows = DeliveryLedgerMapper.rows(events)
        assertThat(rows.map { it.status }).containsExactly(
            LedgerStatus.EMITTED,
            LedgerStatus.UNCERTAIN,
            LedgerStatus.UNCERTAIN,
            LedgerStatus.UNCERTAIN,
            LedgerStatus.SKIPPED,
            LedgerStatus.DEFERRED,
        ).inOrder()
        assertThat(rows.count { it.status == LedgerStatus.EMITTED }).isEqualTo(1)
    }

    @Test
    fun cueUuidCollapsesDeferralRewritesButLegacyRowsStayDistinct() {
        val shared = listOf(
            cue("CLAIMED", "same"),
            cue("EMITTED", "same").copy(atWall = 2),
        )
        val collapsed = DeliveryLedgerMapper.rows(shared)
        assertThat(collapsed).hasSize(1)
        assertThat(collapsed.single().status).isEqualTo(LedgerStatus.EMITTED)

        val reversed = DeliveryLedgerMapper.rows(shared.reversed())
        assertThat(reversed.single().status).isEqualTo(LedgerStatus.EMITTED)

        val deferredThenPlayed = listOf(
            NightLogEvent(NightEventKind.GHOST_CUE_DEFERRED, 1, cueUuid = "same", eventUuid = "d1"),
            cue("EMITTED", "same"),
        )
        val both = DeliveryLedgerMapper.rows(deferredThenPlayed)
        assertThat(both.map { it.status }).containsExactly(LedgerStatus.DEFERRED, LedgerStatus.EMITTED).inOrder()

        val legacy = listOf(
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 10),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 11),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 11, eventUuid = "other"),
        )
        val rows = DeliveryLedgerMapper.rows(legacy)
        assertThat(rows).hasSize(3)
        assertThat(rows.all { it.status == LedgerStatus.UNCERTAIN }).isTrue()

        val twins = listOf(
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 40, eventUuid = "a"),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 40, eventUuid = "b"),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 40, levelDb = -40f),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 40, levelDb = -12f),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 40, levelDb = -12f),
        )
        assertThat(DeliveryLedgerMapper.rows(twins)).hasSize(4)
    }

    private fun cue(status: String?, uuid: String) = NightLogEvent(
        NightEventKind.GHOST_CUE_FIRED,
        atWall = 1,
        deliveryStatus = status,
        cueUuid = uuid,
    )
}
