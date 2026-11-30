package dev.zen.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZenMigrationsTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ZenDatabase::class.java)

    @Test
    fun migrate1To2_keepsV1DataAddsLiminalTablesAndSeedsDefaultProfile() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL(
                "INSERT INTO sequences (id, name, prep_seconds, start_bell_sound, start_bell_strikes, " +
                    "start_bell_vibrate, start_bell_ears_sealed, final_bell_sound, final_bell_strikes, " +
                    "final_bell_vibrate, final_bell_ears_sealed, sort_order, created_at, updated_at) " +
                    "VALUES (7, 'Kriya', 10, 'bowl_soft', 1, 0, 0, 'gong_temple', 3, 0, 0, 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO session_log (id, sequence_id, sequence_name, started_at, ended_at, planned_seconds, " +
                    "meditated_seconds, stages_planned, stages_completed, outcome, stages_json) " +
                    "VALUES (3, 7, 'Kriya', 100, 200, 60, 60, 1, 1, 'COMPLETED', '[]')",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 2, true, ZenMigrations.MIGRATION_1_2).use { db ->
            db.query("SELECT name FROM sequences WHERE id = 7").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("Kriya")
            }
            db.query("SELECT COUNT(*) FROM session_log").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(1)
            }
            db.query(
                "SELECT name, totem_sound_id, whisper_floor_db, cue_boost_db, calibrated_stream_step, audio_output " +
                    "FROM liminal_profiles",
            ).use { c ->
                assertThat(c.count).isEqualTo(1)
                c.moveToFirst()
                assertThat(c.getString(0)).isEqualTo("Next to Pillow (Quiet)")
                assertThat(c.getString(1)).isEqualTo("totem_theta_shimmer")
                assertThat(c.getFloat(2)).isEqualTo(-36f)
                assertThat(c.getFloat(3)).isEqualTo(2f)
                assertThat(c.getInt(4)).isEqualTo(1)
                assertThat(c.getString(5)).isEqualTo("ALARM")
            }
            // Defaults declared in the schema apply to rows inserted without notes/tags.
            db.execSQL(
                "INSERT INTO liminal_sessions (mode, placement_mode, profile_name, totem_sound_id, started_at, ended_at, " +
                    "conditioning_completed, cues_fired, cues_deferred, bookmarks_count, outcome) " +
                    "VALUES ('PASSIVE_TLR', 'MATTRESS_PILLOW', 'p', 'totem_theta_shimmer', 1, 2, 1, 3, 0, 1, 'COMPLETED')",
            )
            db.query("SELECT notes, tags_csv FROM liminal_sessions").use { c ->
                c.moveToFirst()
                assertThat(c.getString(0)).isEmpty()
                assertThat(c.getString(1)).isEmpty()
            }
        }
    }

    @Test
    fun migratedDatabase_opensWithRoomAndCascadesEvents() = runTest {
        helper.createDatabase(DB_NAME, 1).close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db =
            Room.databaseBuilder(context, ZenDatabase::class.java, DB_NAME)
                .addMigrations(*ZenMigrations.ALL)
                .addCallback(ZenMigrations.SeedCallback)
                .allowMainThreadQueries()
                .build()
        helper.closeWhenFinished(db)
        val dao = db.liminalDao()

        assertThat(dao.observeProfiles().first().map { it.name }).containsExactly("Next to Pillow (Quiet)")

        val sessionId =
            dao.insertSessionWithEvents(
                LiminalSessionEntity(
                    mode = "PASSIVE_TLR",
                    placementMode = "NIGHTSTAND",
                    profileName = "Next to Pillow (Quiet)",
                    totemSoundId = "totem_theta_shimmer",
                    startedAt = 1_000L,
                    endedAt = 9_000L,
                    conditioningCompleted = true,
                    cuesFired = 1,
                    cuesDeferred = 0,
                    bookmarksCount = 1,
                    outcome = "COMPLETED",
                ),
                listOf(
                    LiminalEventEntity(sessionId = 0L, kind = "GHOST_CUE_FIRED", atWall = 5_000L, levelDb = -34f, windowIndex = 0, pulseIndex = 0),
                    LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = 6_000L),
                ),
            )
        val events = dao.eventsFor(sessionId)
        assertThat(events.map { it.kind }).containsExactly("GHOST_CUE_FIRED", "USER_BOOKMARK").inOrder()
        assertThat(events.first().levelDb).isEqualTo(-34f)
        assertThat(events.last().levelDb).isNull()

        dao.deleteSession(sessionId)
        assertThat(dao.eventsFor(sessionId)).isEmpty()
    }

    @Test
    fun freshInstall_seedsDefaultProfileViaCallback() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db =
            Room.inMemoryDatabaseBuilder(context, ZenDatabase::class.java)
                .addCallback(ZenMigrations.SeedCallback)
                .allowMainThreadQueries()
                .build()
        try {
            val profiles = db.liminalDao().observeProfiles().first()
            assertThat(profiles).hasSize(1)
            assertThat(profiles.single().whisperFloorDb).isEqualTo(-36f)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
