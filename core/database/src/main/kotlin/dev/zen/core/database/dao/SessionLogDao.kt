package dev.zen.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.zen.core.database.entity.SessionLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionLogDao {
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
    suspend fun deleteById(id: Long)
}
