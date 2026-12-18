package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightLogEvent
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.RecallStatus

object NightFixtures {
    const val WALL0 = 1_700_000_000_000L
    const val MIN = 60_000L

    fun chime(atMin: Long, levelDb: Float = -34f, window: Int = 0, pulse: Int = 0) = NightLogEvent(NightEventKind.GHOST_CUE_FIRED, WALL0 + atMin * MIN, levelDb, window, pulse, deliveryStatus = "EMITTED")

    fun bookmark(atMin: Long) = NightLogEvent(NightEventKind.USER_BOOKMARK, WALL0 + atMin * MIN)

    fun record(
        id: Long = 1L,
        events: List<NightLogEvent> = emptyList(),
        profileName: String = "Next to Pillow (Quiet)",
        mode: LiminalMode = LiminalMode.PASSIVE_TLR,
        placement: PlacementMode = PlacementMode.MATTRESS_PILLOW,
        startedWall: Long = WALL0,
        outcome: NightOutcome = NightOutcome.COMPLETED,
        recallStatus: RecallStatus = RecallStatus.UNKNOWN,
    ) = NightRecord(
        id = id,
        mode = mode,
        placementMode = placement,
        profileName = profileName,
        totemSoundId = "totem_theta_shimmer",
        startedWall = startedWall,
        endedWall = startedWall + 420 * MIN,
        conditioningCompleted = true,
        cuesFired = events.count { it.kind == NightEventKind.GHOST_CUE_FIRED },
        cuesDeferred = 0,
        bookmarksCount = events.count { it.kind == NightEventKind.USER_BOOKMARK },
        outcome = outcome,
        events = events,
        recallStatus = recallStatus,
    )
}
