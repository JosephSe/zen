package dev.zen.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.zen.core.database.entity.DreamFragmentGroupEntity
import dev.zen.core.database.entity.DreamFragmentMemberEntity
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalProfileEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.core.database.entity.NightAnchorObservation
import dev.zen.core.database.entity.ResonanceLink
import dev.zen.core.database.entity.SitTone
import kotlinx.coroutines.flow.Flow

@Dao
interface LiminalDao {
    @Query("UPDATE liminal_events SET phenomenon_tag = :tag, edited_at_wall = :edited, event_detail = :detail WHERE event_uuid = :uuid AND session_id = :nightId AND kind = 'USER_BOOKMARK'")
    suspend fun editBookmark(nightId: Long, uuid: String, tag: String?, detail: String?, edited: Long)

    @Insert
    suspend fun insertObservation(observation: NightAnchorObservation)

    @Query("SELECT * FROM night_anchor_observations WHERE night_id = :id")
    suspend fun observation(id: Long): NightAnchorObservation?

    @Query(
        """SELECT r.*, s.started_at, s.outcome FROM resonance_links r JOIN session_log s ON s.id = r.source_session_id
        WHERE r.consumed = 0 AND r.expires_wall > :now ORDER BY r.created_wall DESC""",
    )
    fun observeTones(now: Long): Flow<List<SitTone>>

    @Query("SELECT * FROM resonance_links WHERE id = :id")
    suspend fun link(id: String): ResonanceLink?

    @Query("UPDATE resonance_links SET note = :note WHERE id = :id AND source_session_id IS NOT NULL AND consumed = 0")
    suspend fun noteTone(id: String, note: String?): Int

    @Query("UPDATE resonance_links SET consumed = 1 WHERE id = :id")
    suspend fun consume(id: String)

    @Query("UPDATE liminal_sessions SET bridge_familiar = :answer WHERE id = :id")
    suspend fun familiar(id: Long, answer: Boolean?)

    @Query("SELECT started_at FROM session_log WHERE id = :id")
    suspend fun sitStart(id: Long): Long?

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

    @Query("UPDATE liminal_profiles SET calibrated_band_rms = :rms WHERE id = :id")
    suspend fun updateBandRms(id: Long, rms: Float)

    @Insert
    suspend fun insertSession(session: LiminalSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSessionOrIgnore(session: LiminalSessionEntity): Long

    @Query("SELECT id FROM liminal_sessions WHERE practice_token = :token LIMIT 1")
    suspend fun idByPracticeToken(token: String): Long?

    @Insert
    suspend fun insertEvents(events: List<LiminalEventEntity>)

    @Insert
    suspend fun insertFragmentGroup(group: DreamFragmentGroupEntity): Long

    @Insert
    suspend fun insertFragmentMembers(members: List<DreamFragmentMemberEntity>)

    @Query("SELECT * FROM dream_fragment_groups WHERE night_id = :nightId ORDER BY sort_order ASC")
    suspend fun fragmentGroups(nightId: Long): List<DreamFragmentGroupEntity>

    @Query("SELECT * FROM dream_fragment_members WHERE group_id = :groupId ORDER BY sort_order ASC")
    suspend fun fragmentMembers(groupId: Long): List<DreamFragmentMemberEntity>

    @Query("DELETE FROM dream_fragment_groups WHERE id = :id")
    suspend fun deleteFragmentGroup(id: Long)

    @Query("UPDATE dream_fragment_groups SET title = :title, sort_order = :sortOrder WHERE id = :id")
    suspend fun updateFragmentGroup(id: Long, title: String, sortOrder: Int)

    @Query("DELETE FROM dream_fragment_members WHERE group_id = :groupId")
    suspend fun clearFragmentMembers(groupId: Long)

    /**
     * Replaces one group's membership. Other groups on the night stay.
     * A failed check throws and the transaction keeps the previous arrangement.
     * Events and recordings are not rewritten.
     */
    @Transaction
    suspend fun saveFragmentGroup(nightId: Long, groupId: Long?, title: String, eventIds: List<Long>): Long {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "title" }
        require(eventIds.isNotEmpty()) { "empty" }
        require(eventIds.distinct().size == eventIds.size) { "duplicate" }
        val owned = eventsFor(nightId).map { it.id }.toSet()
        require(eventIds.all { it in owned }) { "other night" }
        val groups = fragmentGroups(nightId)
        val existing = groupId?.let { id -> groups.firstOrNull { it.id == id } }
        require(groupId == null || existing != null) { "missing group" }
        for (other in groups) {
            if (other.id == existing?.id) continue
            val taken = fragmentMembers(other.id).map { it.eventId }.toSet()
            require(eventIds.none { it in taken }) { "already arranged" }
        }
        val id = if (existing == null) {
            insertFragmentGroup(
                DreamFragmentGroupEntity(nightId = nightId, title = trimmed, sortOrder = groups.size),
            )
        } else {
            updateFragmentGroup(existing.id, trimmed, existing.sortOrder)
            clearFragmentMembers(existing.id)
            existing.id
        }
        insertFragmentMembers(
            eventIds.mapIndexed { index, eventId ->
                DreamFragmentMemberEntity(groupId = id, eventId = eventId, sortOrder = index)
            },
        )
        return id
    }

    /** Writes a finished night and its events idempotently by `practice_token`; returns the session ID. */
    @Transaction
    suspend fun insertSessionWithEvents(session: LiminalSessionEntity, events: List<LiminalEventEntity>, observation: NightAnchorObservation? = null): Long {
        val token = session.practiceToken
        if (token != null) {
            idByPracticeToken(token)?.let { return it }
        }
        val source = session.bridgeSourceSessionId?.takeIf { sitStart(it) != null }
        val id = insertSessionOrIgnore(session.copy(bridgeSourceSessionId = source))
        if (id > 0L) {
            insertEvents(events.map { it.copy(sessionId = id) })
            observation?.let { insertObservation(it.copy(nightId = id)) }
            return id
        }
        return if (token != null) idByPracticeToken(token) ?: id else id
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

    /** Writes committed recall. Status becomes COMPLETE or LATER only from an explicit action. */
    @Query("UPDATE liminal_sessions SET notes = :notes, recall_status = :recallStatus WHERE id = :id")
    suspend fun updateRecall(id: Long, notes: String, recallStatus: String)

    @Query("SELECT recall_status FROM liminal_sessions WHERE id = :id")
    suspend fun recallStatusOf(id: Long): String?

    @Query("SELECT * FROM liminal_events WHERE session_id = :sessionId ORDER BY at_wall ASC, id ASC")
    suspend fun eventsFor(sessionId: Long): List<LiminalEventEntity>

    /** Re-emits when the night's events change (e.g. a voice memo is deleted). */
    @Query("SELECT * FROM liminal_events WHERE session_id = :sessionId ORDER BY at_wall ASC, id ASC")
    fun observeEventsFor(sessionId: Long): Flow<List<LiminalEventEntity>>

    /** Every night's events, for the Insights tab. */
    @Query("SELECT * FROM liminal_events ORDER BY at_wall ASC, id ASC")
    fun observeAllEvents(): Flow<List<LiminalEventEntity>>

    @Query("DELETE FROM liminal_sessions WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Query("SELECT audio_memo_path FROM liminal_events WHERE session_id = :sessionId AND audio_memo_path IS NOT NULL")
    suspend fun memoPathsFor(sessionId: Long): List<String>

    @Query("SELECT audio_memo_path FROM liminal_events WHERE audio_memo_path IS NOT NULL")
    suspend fun allMemoPaths(): List<String>

    /** Unlinks a deleted voice memo; the bookmark itself stays. */
    @Query("UPDATE liminal_events SET audio_memo_path = NULL WHERE audio_memo_path = :path")
    suspend fun clearMemoPath(path: String)

    /**
     * Links [path] to the bookmark at [atWall] of the night that started at [startedAt]; for a memo
     * that finished after its night was already logged. Returns the rows changed.
     */
    @Query(
        "UPDATE liminal_events SET audio_memo_path = :path WHERE kind = 'USER_BOOKMARK' AND at_wall = :atWall " +
            "AND session_id = (SELECT id FROM liminal_sessions WHERE started_at = :startedAt ORDER BY id DESC LIMIT 1)",
    )
    suspend fun attachMemoPath(startedAt: Long, atWall: Long, path: String): Int
}
