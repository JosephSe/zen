package dev.zen.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.zen.core.database.entity.SessionLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionLogDao {
    @Insert
    suspend fun insert(log: SessionLogEntity): Long

    @Query("SELECT * FROM session_log ORDER BY started_at DESC, id DESC")
    fun observeAll(): Flow<List<SessionLogEntity>>

    @Query("SELECT * FROM session_log WHERE id = :id")
    suspend fun getById(id: Long): SessionLogEntity?

    @Query("DELETE FROM session_log WHERE id = :id")
    suspend fun deleteById(id: Long)
}
