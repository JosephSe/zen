package dev.zen.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiminalDaoMemoTest {
    private lateinit var db: ZenDatabase
    private lateinit var dao: LiminalDao

    @Before
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), ZenDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.liminalDao()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun night(startedAt: Long, vararg events: LiminalEventEntity): Long = dao.insertSessionWithEvents(
        LiminalSessionEntity(
            mode = "PASSIVE_TLR",
            placementMode = "MATTRESS_PILLOW",
            profileName = "p",
            totemSoundId = "totem_theta_shimmer",
            startedAt = startedAt,
            endedAt = startedAt + 10_000L,
            conditioningCompleted = true,
            cuesFired = 0,
            cuesDeferred = 0,
            bookmarksCount = events.size,
            outcome = "COMPLETED",
        ),
        events.toList(),
    )

    private fun bookmark(atWall: Long, memo: String? = null) = LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = atWall, audioMemoPath = memo)

    @Test
    fun memoPaths_areListedPerNightAndOverall() = runTest {
        val first = night(1_000L, bookmark(2_000L, "a.m4a"), bookmark(3_000L))
        night(20_000L, bookmark(21_000L, "b.m4a"))

        assertThat(dao.memoPathsFor(first)).containsExactly("a.m4a")
        assertThat(dao.allMemoPaths()).containsExactly("a.m4a", "b.m4a")
        assertThat(dao.eventsFor(first).first().audioMemoPath).isEqualTo("a.m4a")
    }

    @Test
    fun clearMemoPath_keepsTheBookmark_andReEmitsEvents() = runTest {
        val id = night(1_000L, bookmark(2_000L, "a.m4a"))

        dao.clearMemoPath(dao.eventsFor(id).single().id, "a.m4a")

        val events = dao.observeEventsFor(id).first()
        assertThat(events.map { it.kind }).containsExactly("USER_BOOKMARK")
        assertThat(events.single().audioMemoPath).isNull()
        assertThat(dao.allMemoPaths()).isEmpty()
    }

    @Test
    fun attachMemoPath_linksOnlyTheMatchingUuidAndNeverOverwrites() = runTest {
        val other = night(1_000L, bookmark(2_000L))
        val target = night(5_000L, bookmark(6_000L).copy(eventUuid = "other"), bookmark(6_000L).copy(eventUuid = "target"))

        assertThat(dao.attachMemoPath(eventUuid = "target", path = "late.m4a")).isEqualTo(1)
        assertThat(dao.attachMemoPath(eventUuid = "target", path = "nowhere.m4a")).isEqualTo(0)

        assertThat(dao.eventsFor(target).single { it.eventUuid == "other" }.audioMemoPath).isNull()
        assertThat(dao.memoPathsFor(target)).containsExactly("late.m4a")
        assertThat(dao.memoPathsFor(other)).isEmpty()
    }
}
