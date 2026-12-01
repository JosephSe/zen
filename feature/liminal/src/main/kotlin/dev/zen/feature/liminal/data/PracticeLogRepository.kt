package dev.zen.feature.liminal.data

import dev.zen.core.database.dao.SessionLogDao
import dev.zen.feature.liminal.domain.PracticeSit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Read-only view of the Sequences sit log (`session_log`) for the Liminal Insights tab. */
fun interface PracticeLogRepository {
    fun observeSits(): Flow<List<PracticeSit>>
}

@Singleton
class PracticeLogRepositoryImpl
@Inject
constructor(
    private val dao: SessionLogDao,
) : PracticeLogRepository {
    override fun observeSits(): Flow<List<PracticeSit>> = dao
        .observeAll()
        .map { rows -> rows.map { PracticeSit(it.startedAt, it.endedAt, it.meditatedSeconds, it.totalBreathsCounted) } }
        .flowOn(Dispatchers.IO)
}
