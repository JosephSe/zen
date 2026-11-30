package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeNightHistoryRepository(
    initial: List<NightRecord> = emptyList(),
) : NightHistoryRepository {
    /** Newest first. */
    val nights = MutableStateFlow(initial)
    val journalSaves = mutableListOf<Triple<Long, String, Set<NightTag>>>()

    override fun observeNights(): Flow<List<NightRecord>> = nights

    override fun observeNight(id: Long): Flow<NightRecord?> = nights.map { list -> list.firstOrNull { it.id == id } }

    override fun observeNightStartedAt(startedWall: Long): Flow<NightRecord?> = nights.map { list -> list.firstOrNull { it.startedWall == startedWall } }

    override suspend fun latestId(): Long? = nights.value.firstOrNull()?.id

    override suspend fun saveJournal(id: Long, notes: String, tags: Set<NightTag>) {
        journalSaves += Triple(id, notes, tags)
        nights.value = nights.value.map { if (it.id == id) it.copy(notes = notes, tags = tags) else it }
    }

    fun add(record: NightRecord) {
        nights.value = listOf(record) + nights.value
    }
}
