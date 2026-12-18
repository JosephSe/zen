package dev.zen.feature.liminal.data

import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.feature.liminal.domain.ContractRecord
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightLogEvent
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.RecallStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Read side of `liminal_sessions` (the controller writes nights) plus the morning journal. Newest first. */
interface NightHistoryRepository {
    suspend fun editBookmark(nightId: Long, uuid: String, tag: String?, detail: String?) = Unit

    /** Without events (the list does not need them). */
    fun observeNights(): Flow<List<NightRecord>>

    /** Every night with its events (Insights); newest first. */
    fun observeNightsWithEvents(): Flow<List<NightRecord>>

    /** With events. */
    fun observeNight(id: Long): Flow<NightRecord?>

    /** The night of a run that started at [startedWall]; emits once the controller has logged it. */
    fun observeNightStartedAt(startedWall: Long): Flow<NightRecord?>

    suspend fun latestId(): Long?

    suspend fun saveJournal(id: Long, notes: String, tags: Set<NightTag>)

    /** Commits recall. Later passes the notes already stored, not an unconfirmed draft. */
    suspend fun saveRecall(id: Long, notes: String, status: RecallStatus)

    /** Deletes a voice memo's file and unlinks it; its bookmark stays. */
    suspend fun deleteMemo(eventId: Long, name: String)

    /** Deletes a night, its events and its voice memo files. */
    suspend fun deleteNight(id: Long)

    suspend fun familiar(id: Long, answer: Boolean?) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NightHistoryRepositoryImpl
@Inject
constructor(
    private val dao: LiminalDao,
    private val memos: VoiceMemoStore,
    private val drafts: RecallDraftStore = RecallDraftStore.None,
) : NightHistoryRepository {
    override fun observeNights(): Flow<List<NightRecord>> = dao.observeSessions().map { rows -> rows.map { it.toRecord(emptyList()) } }

    override fun observeNightsWithEvents(): Flow<List<NightRecord>> = combine(dao.observeSessions(), dao.observeAllEvents()) { rows, events ->
        val bySession = events.groupBy { it.sessionId }
        rows.map { it.toRecord(bySession[it.id].orEmpty(), memos::exists) }
    }.flowOn(Dispatchers.IO)

    override fun observeNight(id: Long): Flow<NightRecord?> = dao.observeSession(id).withLiveEvents()

    override fun observeNightStartedAt(startedWall: Long): Flow<NightRecord?> = dao.observeSessionStartedAt(startedWall).withLiveEvents()

    override suspend fun latestId(): Long? = dao.observeSessions().first().firstOrNull()?.id

    override suspend fun familiar(id: Long, answer: Boolean?) = dao.familiar(id, answer)

    override suspend fun editBookmark(nightId: Long, uuid: String, tag: String?, detail: String?) = dao.editBookmark(nightId, uuid, tag, detail, System.currentTimeMillis())

    override suspend fun saveJournal(id: Long, notes: String, tags: Set<NightTag>) {
        dao.updateJournal(id, notes, NightTag.format(tags))
    }

    override suspend fun saveRecall(id: Long, notes: String, status: RecallStatus) {
        dao.updateRecall(id, notes, status.name)
    }

    override suspend fun deleteMemo(eventId: Long, name: String) = VoiceMemoStore.mutations.withLock {
        if (dao.clearMemoPath(eventId, name) == 1 && !dao.referencesMemo(name)) memos.delete(name)
        Unit
    }

    override suspend fun deleteNight(id: Long) = VoiceMemoStore.mutations.withLock {
        val names = dao.memoPathsFor(id)
        dao.deleteSession(id)
        names.forEach { if (!dao.referencesMemo(it)) memos.delete(it) }
        drafts.clearNight(id)
    }

    /** Events are observed too, so deleting a memo refreshes an open summary. Missing memo files read as none. */
    private fun Flow<LiminalSessionEntity?>.withLiveEvents(): Flow<NightRecord?> = flatMapLatest { session ->
        if (session == null) {
            flowOf(null)
        } else {
            dao.observeEventsFor(session.id).map { events ->
                session.toRecord(events, memos::exists).copy(observation = dao.observation(session.id), bridgeSitStart = session.bridgeSourceSessionId?.let { dao.sitStart(it) })
            }
        }
    }.flowOn(Dispatchers.IO)
}

internal fun LiminalSessionEntity.toRecord(
    events: List<LiminalEventEntity>,
    memoExists: (String) -> Boolean = { true },
): NightRecord = NightRecord(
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
    recallStatus = RecallStatus.parse(recallStatus),
    carried = bridgeDescriptorJson != null,
    familiar = bridgeFamiliar,
    contract = outputContractJson?.let { runCatching { Json.decodeFromString(ContractRecord.serializer(), it) }.getOrNull() },
    events =
    events.mapNotNull { event ->
        val kind = NightEventKind.entries.firstOrNull { it.name == event.kind } ?: return@mapNotNull null
        NightLogEvent(kind, event.atWall, event.levelDb, event.windowIndex, event.pulseIndex, event.audioMemoPath?.takeIf(memoExists), event.eventUuid, event.phenomenonTag, event.originalTag, event.inputSource, event.captureUncertaintyMs, event.editedAtWall, event.eventDetail, event.deliveryStatus, event.suppressionReason, event.cueUuid, event.id)
    },
)
