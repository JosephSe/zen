package dev.zen.feature.sequences.data

import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Read side of `session_log` (the controller writes it), plus deleting a sit from History. Newest first. */
interface SessionHistoryRepository {
    fun observeHistory(): Flow<List<SessionRecord>>

    suspend fun latest(): SessionRecord?

    suspend fun delete(id: Long)
}

@Singleton
class SessionHistoryRepositoryImpl
@Inject
constructor(
    private val dao: SessionLogDao,
) : SessionHistoryRepository {
    override fun observeHistory(): Flow<List<SessionRecord>> = dao.observeAll().map { rows -> rows.map { it.toRecord() } }

    override suspend fun latest(): SessionRecord? = observeHistory().first().firstOrNull()

    override suspend fun delete(id: Long) = dao.deleteById(id)
}

internal fun SessionLogEntity.toRecord(): SessionRecord = SessionRecord(
    id = id,
    sequenceId = sequenceId?.let(::SequenceId),
    sequenceName = sequenceName,
    startedWall = startedAt,
    endedWall = endedAt,
    outcome = SessionOutcome.entries.firstOrNull { it.name == outcome } ?: SessionOutcome.INTERRUPTED,
    meditatedMs = meditatedSeconds * 1_000L,
    plannedMs = plannedSeconds * 1_000L,
    totalBreathsCounted = totalBreathsCounted,
    stagesPlanned = stagesPlanned,
    stagesCompleted = stagesCompleted,
    stagesSkipped = stagesSkipped,
    cadenceDeciseconds = cadenceDeciseconds,
)
