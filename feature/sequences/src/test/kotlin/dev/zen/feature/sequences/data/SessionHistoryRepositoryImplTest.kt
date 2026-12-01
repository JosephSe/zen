package dev.zen.feature.sequences.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.ZenDatabase
import dev.zen.core.database.entity.SessionLogEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionHistoryRepositoryImplTest {
    private lateinit var db: ZenDatabase
    private lateinit var repository: SessionHistoryRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ZenDatabase::class.java).allowMainThreadQueries().build()
        repository = SessionHistoryRepositoryImpl(db.sessionLogDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun delete_removesOnlyThatSit_andTheHistoryReEmits() = runTest {
        val first = db.sessionLogDao().insert(sit("First", startedAt = 1_000L))
        val second = db.sessionLogDao().insert(sit("Second", startedAt = 2_000L))

        repository.delete(first)

        assertThat(repository.observeHistory().first().map { it.id }).containsExactly(second)
        assertThat(db.sessionLogDao().getById(first)).isNull()
    }

    private fun sit(name: String, startedAt: Long) = SessionLogEntity(
        sequenceId = null,
        sequenceName = name,
        startedAt = startedAt,
        endedAt = startedAt + 500L,
        plannedSeconds = 600,
        meditatedSeconds = 600,
        stagesPlanned = 1,
        stagesCompleted = 1,
        stagesSkipped = 0,
        totalBreathsCounted = 0,
        outcome = "COMPLETED",
        stagesJson = "{}",
    )
}
