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
        assertThat(DeliveryLedgerMapper.rows(shared)).hasSize(1)

        val legacy = listOf(
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 10),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 11),
            NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 11, eventUuid = "other"),
        )
        val rows = DeliveryLedgerMapper.rows(legacy)
        assertThat(rows).hasSize(3)
        assertThat(rows.all { it.status == LedgerStatus.UNCERTAIN }).isTrue()
    }

    private fun cue(status: String?, uuid: String) = NightLogEvent(
        NightEventKind.GHOST_CUE_FIRED,
        atWall = 1,
        deliveryStatus = status,
        cueUuid = uuid,
    )
}
