package dev.zen.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DreamArrangementTest {
    private lateinit var db: ZenDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), ZenDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun saveKeepsOtherGroupsAndRollsBackABadMembership() = runTest {
        val dao = db.liminalDao()
        val night = dao.insertSessionWithEvents(session(1), listOf(bookmark(10), bookmark(11), bookmark(12)))
        val events = dao.eventsFor(night)
        val first = dao.saveFragmentGroup(night, null, "Door", listOf(events[0].id, events[1].id))
        val second = dao.saveFragmentGroup(night, null, "Road", listOf(events[2].id))
        assertThat(dao.fragmentGroups(night).map { it.title }).containsExactly("Door", "Road").inOrder()
        val failed = runCatching { dao.saveFragmentGroup(night, second, "Road", listOf(events[0].id)) }
        assertThat(failed.isFailure).isTrue()
        assertThat(dao.fragmentMembers(first).map { it.eventId }).containsExactly(events[0].id, events[1].id).inOrder()
        assertThat(dao.fragmentMembers(second).map { it.eventId }).containsExactly(events[2].id)
        val edited = dao.saveFragmentGroup(night, first, "Door again", listOf(events[1].id, events[0].id))
        assertThat(edited).isEqualTo(first)
        assertThat(dao.fragmentMembers(first).map { it.eventId }).containsExactly(events[1].id, events[0].id).inOrder()
        assertThat(dao.eventsFor(night).map { it.atWall }).containsExactly(10L, 11L, 12L).inOrder()
    }

    private fun session(started: Long) = LiminalSessionEntity(
        mode = "PASSIVE_TLR",
        placementMode = "MATTRESS_PILLOW",
        profileName = "p",
        totemSoundId = "totem",
        startedAt = started,
        endedAt = started + 5,
        conditioningCompleted = false,
        cuesFired = 0,
        cuesDeferred = 0,
        bookmarksCount = 3,
        outcome = "COMPLETED",
    )

    private fun bookmark(at: Long) = LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = at, eventDetail = "mark $at")
}
