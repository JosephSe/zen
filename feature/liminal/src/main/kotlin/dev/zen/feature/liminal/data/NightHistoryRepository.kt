package dev.zen.feature.liminal.data

import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightLogEvent
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.PlacementMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Read side of `liminal_sessions` (the controller writes nights) plus the morning journal. Newest first. */
interface NightHistoryRepository {
    /** Without events (the list does not need them). */
    fun observeNights(): Flow<List<NightRecord>>

    /** With events. */
    fun observeNight(id: Long): Flow<NightRecord?>

    /** The night of a run that started at [startedWall]; emits once the controller has logged it. */
    fun observeNightStartedAt(startedWall: Long): Flow<NightRecord?>

    suspend fun latestId(): Long?

    suspend fun saveJournal(id: Long, notes: String, tags: Set<NightTag>)
}

@Singleton
class NightHistoryRepositoryImpl
@Inject
constructor(
    private val dao: LiminalDao,
) : NightHistoryRepository {
    override fun observeNights(): Flow<List<NightRecord>> = dao.observeSessions().map { rows -> rows.map { it.toRecord(emptyList()) } }

    override fun observeNight(id: Long): Flow<NightRecord?> = dao.observeSession(id).map { it?.withEvents() }

    override fun observeNightStartedAt(startedWall: Long): Flow<NightRecord?> = dao.observeSessionStartedAt(startedWall).map { it?.withEvents() }

    override suspend fun latestId(): Long? = dao.observeSessions().first().firstOrNull()?.id

    override suspend fun saveJournal(id: Long, notes: String, tags: Set<NightTag>) {
        dao.updateJournal(id, notes, NightTag.format(tags))
    }

    private suspend fun LiminalSessionEntity.withEvents(): NightRecord = toRecord(dao.eventsFor(id))
}

internal fun LiminalSessionEntity.toRecord(events: List<LiminalEventEntity>): NightRecord = NightRecord(
    id = id,
    mode = LiminalMode.entries.firstOrNull { it.name == mode } ?: LiminalMode.PASSIVE_TLR,
    placementMode = PlacementMode.entries.firstOrNull { it.name == placementMode } ?: PlacementMode.MATTRESS_PILLOW,
    profileName = profileName,
    totemSoundId = totemSoundId,
    startedWall = startedAt,
    endedWall = endedAt,
    conditioningCompleted = conditioningCompleted,
    cuesFired = cuesFired,
    cuesDeferred = cuesDeferred,
    bookmarksCount = bookmarksCount,
    outcome = NightOutcome.entries.firstOrNull { it.name == outcome } ?: NightOutcome.INTERRUPTED,
    notes = notes,
    tags = NightTag.parse(tagsCsv),
    events =
    events.mapNotNull { event ->
        val kind = NightEventKind.entries.firstOrNull { it.name == event.kind } ?: return@mapNotNull null
        NightLogEvent(kind, event.atWall, event.levelDb, event.windowIndex, event.pulseIndex)
    },
)
