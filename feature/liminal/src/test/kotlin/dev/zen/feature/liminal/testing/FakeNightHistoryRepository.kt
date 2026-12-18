package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.RecallStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeNightHistoryRepository(
    initial: List<NightRecord> = emptyList(),
) : NightHistoryRepository {
    /** Newest first. */
    val nights = MutableStateFlow(initial)
    val journalSaves = mutableListOf<Triple<Long, String, Set<NightTag>>>()
    val recallSaves = mutableListOf<Triple<Long, String, RecallStatus>>()

    /** How long a journal save takes to land and come back, like a Room write and its emission. */
    var saveLatencyMs = 0L

    override fun observeNights(): Flow<List<NightRecord>> = nights

    override fun observeNightsWithEvents(): Flow<List<NightRecord>> = nights

    override fun observeNight(id: Long): Flow<NightRecord?> = nights.map { list -> list.firstOrNull { it.id == id } }

    override fun observeNightStartedAt(startedWall: Long): Flow<NightRecord?> = nights.map { list -> list.firstOrNull { it.startedWall == startedWall } }

    override suspend fun latestId(): Long? = nights.value.firstOrNull()?.id

    override suspend fun saveJournal(id: Long, notes: String, tags: Set<NightTag>) {
        if (saveLatencyMs > 0) delay(saveLatencyMs)
        journalSaves += Triple(id, notes, tags)
        nights.value = nights.value.map { if (it.id == id) it.copy(notes = notes, tags = tags) else it }
    }

    override suspend fun saveRecall(id: Long, notes: String, status: RecallStatus) {
        recallSaves += Triple(id, notes, status)
        nights.value = nights.value.map { if (it.id == id) it.copy(notes = notes, recallStatus = status) else it }
    }

    val deletedMemos = mutableListOf<String>()
    val deletedNights = mutableListOf<Long>()

    override suspend fun deleteMemo(eventId: Long, name: String) {
        deletedMemos += name
        nights.value =
            nights.value.map { night ->
                night.copy(events = night.events.map { if (it.rowId == eventId && it.audioMemo == name) it.copy(audioMemo = null) else it })
            }
    }

    override suspend fun deleteNight(id: Long) {
        deletedNights += id
        nights.value = nights.value.filterNot { it.id == id }
    }

    fun add(record: NightRecord) {
        nights.value = listOf(record) + nights.value
    }
}
