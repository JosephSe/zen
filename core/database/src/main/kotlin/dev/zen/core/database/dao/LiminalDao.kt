package dev.zen.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalProfileEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LiminalDao {
    @Query("SELECT * FROM liminal_profiles ORDER BY id ASC")
    fun observeProfiles(): Flow<List<LiminalProfileEntity>>

    @Query("SELECT * FROM liminal_profiles WHERE id = :id")
    fun observeProfile(id: Long): Flow<LiminalProfileEntity?>

    @Query("SELECT * FROM liminal_profiles WHERE id = :id")
    suspend fun getProfile(id: Long): LiminalProfileEntity?

    @Query("SELECT COUNT(*) FROM liminal_profiles")
    suspend fun profileCount(): Int

    @Insert
    suspend fun insertProfile(profile: LiminalProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: LiminalProfileEntity)

    @Query("DELETE FROM liminal_profiles WHERE id = :id")
    suspend fun deleteProfile(id: Long)

    @Insert
    suspend fun insertSession(session: LiminalSessionEntity): Long

    @Insert
    suspend fun insertEvents(events: List<LiminalEventEntity>)

    /** Writes a finished night and its events in one transaction; returns the new session ID. */
    @Transaction
    suspend fun insertSessionWithEvents(session: LiminalSessionEntity, events: List<LiminalEventEntity>): Long {
        val id = insertSession(session)
        insertEvents(events.map { it.copy(sessionId = id) })
        return id
    }

    @Query("SELECT * FROM liminal_sessions ORDER BY started_at DESC, id DESC")
    fun observeSessions(): Flow<List<LiminalSessionEntity>>

    @Query("SELECT * FROM liminal_sessions WHERE id = :id")
    fun observeSession(id: Long): Flow<LiminalSessionEntity?>

    /** The night logged for a run that started at [startedAt] (newest if several). */
    @Query("SELECT * FROM liminal_sessions WHERE started_at = :startedAt ORDER BY id DESC LIMIT 1")
    fun observeSessionStartedAt(startedAt: Long): Flow<LiminalSessionEntity?>

    @Query("UPDATE liminal_sessions SET notes = :notes, tags_csv = :tagsCsv WHERE id = :id")
    suspend fun updateJournal(id: Long, notes: String, tagsCsv: String)

    @Query("SELECT * FROM liminal_events WHERE session_id = :sessionId ORDER BY at_wall ASC, id ASC")
    suspend fun eventsFor(sessionId: Long): List<LiminalEventEntity>

    @Query("DELETE FROM liminal_sessions WHERE id = :id")
    suspend fun deleteSession(id: Long)
}
