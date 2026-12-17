package dev.zen.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.zen.core.database.entity.ArrivalAggregate
import dev.zen.core.database.entity.ResonanceLink
import dev.zen.core.database.entity.SessionLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionLogDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun keepArrival(row: ArrivalAggregate)

    @Query("SELECT * FROM arrival_observations WHERE session_id = :id ORDER BY captured_wall")
    suspend fun arrivals(id: Long): List<ArrivalAggregate>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLink(link: ResonanceLink)

    @Transaction
    suspend fun finish(log: SessionLogEntity, descriptorJson: String?, arrival: ArrivalAggregate? = null) {
        val id = insertIdempotent(log)
        if (arrival != null && id > 0) keepArrival(arrival.copy(sessionId = id))
        if (descriptorJson != null && id > 0) {
            insertLink(ResonanceLink(requireNotNull(log.practiceToken), id, descriptorJson, log.endedAt, log.endedAt + 8 * 3_600_000L))
        }
    }

    @Insert
    suspend fun insert(log: SessionLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrIgnore(log: SessionLogEntity): Long

    @Query("SELECT id FROM session_log WHERE practice_token = :token LIMIT 1")
    suspend fun idByPracticeToken(token: String): Long?

    /** Inserts [log] idempotently by `practice_token`; returns the existing row ID on retry. */
    @Transaction
    suspend fun insertIdempotent(log: SessionLogEntity): Long {
        val token = log.practiceToken
        if (token != null) {
            idByPracticeToken(token)?.let { return it }
        }
        val inserted = insertOrIgnore(log)
        if (inserted > 0L) return inserted
        return if (token != null) idByPracticeToken(token) ?: inserted else inserted
    }

    @Query("SELECT * FROM session_log ORDER BY started_at DESC, id DESC")
    fun observeAll(): Flow<List<SessionLogEntity>>

    @Query("SELECT * FROM session_log WHERE id = :id")
    suspend fun getById(id: Long): SessionLogEntity?

    @Query("DELETE FROM session_log WHERE id = :id")
    suspend fun deleteSit(id: Long)

    @Query("DELETE FROM resonance_links WHERE source_session_id = :id")
    suspend fun deleteLinks(id: Long)

    @Transaction
    suspend fun deleteById(id: Long) {
        // Remove the optional personal note and timestamps too. Night snapshots retain only the sound.
        deleteLinks(id)
        deleteSit(id)
    }
}
