package dev.zen.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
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
    @Test fun populatedThirteenToFourteenKeepsRowsAndOpensTheArchivedFile() = runTest {
        val created = helper.createDatabase(DB_NAME, 13)
        created.use { db ->
            db.execSQL(
                "INSERT INTO sequences (id, name, prep_seconds, sort_order, created_at, updated_at, harmonic_progression, final_bell_sound, final_bell_strikes) " +
                    "VALUES (7, 'Kriya', 10, 0, 1, 1, 0, 'gong_temple', 3)",
            )
            db.execSQL(
                "INSERT INTO stages (id, sequence_id, position, name, spec_type, target_count, bell_sound, bell_strikes) " +
                    "VALUES (11, 7, 0, 'Mala', 'COUNT', 24, 'bowl_soft', 1)",
            )
            db.execSQL(
                "INSERT INTO session_log (id, sequence_id, sequence_name, started_at, ended_at, planned_seconds, meditated_seconds, stages_planned, stages_completed, outcome, stages_json) " +
                    "VALUES (3, 7, 'Kriya', 100, 200, 60, 60, 1, 1, 'COMPLETED', '[]')",
            )
            db.execSQL(
                "INSERT INTO liminal_profiles (id, name, totem_sound_id, whisper_floor_db, cue_boost_db, calibrated_stream_step, audio_output, updated_at) " +
                    "VALUES (4, 'Bed', 'totem_distant_bowl', -42, 2, 1, 'ALARM', 50)",
            )
            db.execSQL(
                "INSERT INTO liminal_sessions (id, mode, placement_mode, profile_name, totem_sound_id, started_at, ended_at, conditioning_completed, cues_fired, cues_deferred, bookmarks_count, outcome, notes) " +
                    "VALUES (5, 'PASSIVE_TLR', 'MATTRESS_PILLOW', 'Bed', 'totem_distant_bowl', 1000, 9000, 1, 1, 1, 2, 'COMPLETED', 'water')",
            )
            db.execSQL(
                "INSERT INTO liminal_events (id, session_id, kind, at_wall, delivery_status, cue_uuid, audio_memo_path) " +
                    "VALUES (21, 5, 'GHOST_CUE_FIRED', 5000, 'EMITTED', 'cue-1', NULL)",
            )
            db.execSQL(
                "INSERT INTO liminal_events (id, session_id, kind, at_wall, delivery_status) " +
                    "VALUES (22, 5, 'GHOST_CUE_FIRED', 5000, 'LEGACY_ATTEMPT')",
            )
            db.execSQL(
                "INSERT INTO liminal_events (id, session_id, kind, at_wall, audio_memo_path, event_detail) " +
                    "VALUES (23, 5, 'USER_BOOKMARK', 6000, 'night_5.m4a', 'stairs')",
            )
            db.execSQL(
                "INSERT INTO liminal_events (id, session_id, kind, at_wall, audio_memo_path) " +
                    "VALUES (24, 5, 'USER_BOOKMARK', 6000, NULL)",
            )
        }
        val archived = ApplicationProvider.getApplicationContext<Context>().getDatabasePath(DB_NAME).readBytes()
        val sealed = dev.zen.core.common.ZenCapsule.seal("phrase".toCharArray(), mapOf("zen.db" to archived, "manifest.json" to """{"schema":13}""".toByteArray()))
        val opened = dev.zen.core.common.ZenCapsule.open("phrase".toCharArray(), sealed)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val restored = context.getDatabasePath("zen-v13-archive.db")
        restored.parentFile?.mkdirs()
        restored.writeBytes(opened.getValue("zen.db"))
        val room = Room.databaseBuilder(context, ZenDatabase::class.java, restored.name)
            .addMigrations(*ZenMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        helper.closeWhenFinished(room)
        val night = room.liminalDao().observeSession(5).first()
        assertThat(night?.notes).isEqualTo("water")
        val events = room.liminalDao().eventsFor(5)
        assertThat(events.map { it.id }).containsExactly(21L, 22L, 23L, 24L).inOrder()
        assertThat(events[0].deliveryStatus).isEqualTo("EMITTED")
        assertThat(events[1].deliveryStatus).isEqualTo("LEGACY_ATTEMPT")
        assertThat(events[1].atWall).isEqualTo(events[0].atWall)
        assertThat(events[2].audioMemoPath).isEqualTo("night_5.m4a")
        assertThat(events[3].audioMemoPath).isNull()
        val profile = room.liminalDao().getProfile(4)
        assertThat(profile?.whisperFloorDb).isEqualTo(-42f)
        assertThat(profile?.calibratedBandRms).isNull()
        room.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { assertThat(it.moveToFirst()).isFalse() }
        room.openHelper.writableDatabase.query("SELECT wave_harmonic_lock FROM stages WHERE id = 11").use {
            assertThat(it.moveToFirst()).isTrue()
            assertThat(it.getInt(0)).isEqualTo(0)
        }
        room.openHelper.writableDatabase.query("SELECT cadence_deciseconds FROM session_log WHERE id = 3").use {
            assertThat(it.moveToFirst()).isTrue()
            assertThat(it.isNull(0)).isTrue()
        }
        val group = room.liminalDao().saveFragmentGroup(5, null, "Water", listOf(23, 24))
        assertThat(room.liminalDao().fragmentMembers(group).map { it.eventId }).containsExactly(23L, 24L).inOrder()
        restored.delete()
    }

    @Test fun thirteenToFourteenAddsCadenceFragmentsAndHarmonicLock() {
        helper.createDatabase(DB_NAME, 13).close()
        helper.runMigrationsAndValidate(DB_NAME, 14, true, ZenMigrations.MIGRATION_13_14).use { db ->
            db.query("SELECT cadence_deciseconds FROM session_log").close()
            db.query("SELECT calibrated_band_rms FROM liminal_profiles").close()
            db.query("SELECT wave_harmonic_lock FROM stages").close()
            db.query("SELECT * FROM dream_fragment_groups").use { assertThat(it.count).isEqualTo(0) }
            db.query("SELECT * FROM dream_fragment_members").use { assertThat(it.count).isEqualTo(0) }
        }
    }

    @Test fun twelveToThirteenNeverInfersLegacyDelivery() {
        helper.createDatabase(DB_NAME, 12).use { db ->
            insertNightWithBookmark(db)
            db.execSQL("UPDATE liminal_events SET kind='GHOST_CUE_FIRED'")
        }
        helper.runMigrationsAndValidate(DB_NAME, 13, true, ZenMigrations.MIGRATION_12_13).use { db ->
            db.query("SELECT delivery_status,cue_uuid FROM liminal_events").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.getString(0)).isEqualTo("LEGACY_ATTEMPT")
                assertThat(it.isNull(1)).isTrue()
            }
        }
    }

    @Test fun elevenToTwelveGroundIsOptIn() {
        helper.createDatabase(DB_NAME, 11).close()
        helper.runMigrationsAndValidate(DB_NAME, 12, true, ZenMigrations.MIGRATION_11_12).use { db ->
            db.query("SELECT input_policy_json FROM stages WHERE input_policy_json IS NOT NULL").use { assertThat(it.count).isEqualTo(0) }
            db.query("SELECT * FROM ground_key_profiles").use { assertThat(it.count).isEqualTo(0) }
        }
    }

    @Test
    fun tenToEleven_doesNotInferConsentAndCascadesRetainedArrival() {
        helper.createDatabase(DB_NAME, 10).use { db ->
            db.execSQL("INSERT INTO session_log (id, sequence_name, started_at, ended_at, planned_seconds, meditated_seconds, stages_planned, stages_completed, outcome, stages_json) VALUES (3,'Sit',100,200,60,60,1,1,'COMPLETED','[]')")
        }
        helper.runMigrationsAndValidate(DB_NAME, 11, true, ZenMigrations.MIGRATION_10_11).use { db ->
            db.execSQL("PRAGMA foreign_keys=ON")
            db.query("SELECT * FROM arrival_observations").use { assertThat(it.moveToFirst()).isFalse() }
            db.execSQL("INSERT INTO arrival_observations VALUES('m',3,'BEFORE',9000,'MARKED','USER_ENTERED',100,NULL,1,80)")
            db.execSQL("DELETE FROM session_log WHERE id=3")
            db.query("SELECT * FROM arrival_observations").use { assertThat(it.moveToFirst()).isFalse() }
        }
    }

    @Test
    fun nineToTen_preservesUnclassifiedBookmarks() {
        helper.createDatabase(DB_NAME, 9).use { insertNightWithBookmark(it) }
        helper.runMigrationsAndValidate(DB_NAME, 10, true, ZenMigrations.MIGRATION_9_10).use { db ->
            db.query("SELECT id, event_uuid, input_source, original_tag, phenomenon_tag FROM liminal_events WHERE session_id=5").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(java.util.UUID.fromString(it.getString(1)).leastSignificantBits and 0xffffffffffffL).isEqualTo(it.getLong(0))
                assertThat(it.getString(2)).isEqualTo("LEGACY")
                assertThat(it.isNull(3) && it.isNull(4)).isTrue()
            }
        }
    }

    @Test
    fun eightToNine_keepsLegacyNightAndCascadesOnlyItsAggregate() {
        helper.createDatabase(DB_NAME, 8).use { insertNightWithBookmark(it) }
        helper.runMigrationsAndValidate(DB_NAME, 9, true, ZenMigrations.MIGRATION_8_9).use { db ->
            db.execSQL("PRAGMA foreign_keys=ON")
            db.query("SELECT id FROM liminal_sessions WHERE id=5").use { assertThat(it.moveToFirst()).isTrue() }
            db.execSQL("INSERT INTO night_anchor_observations(id,night_id,quality,fallback,source,algorithm_version,automatic_start) VALUES('a',5,'UNKNOWN','NO_REBOUND','NONE',1,1)")
            db.execSQL("DELETE FROM liminal_sessions WHERE id=5")
            db.query("SELECT id FROM night_anchor_observations").use { assertThat(it.moveToFirst()).isFalse() }
        }
    }

    @Test
    fun migrate7To8_keepsLegacyNightUnlinked() {
        helper.createDatabase(DB_NAME, 7).use { db -> insertNightWithBookmark(db) }
        helper.runMigrationsAndValidate(DB_NAME, 8, true, ZenMigrations.MIGRATION_7_8).use { db ->
            db.query("SELECT bridge_descriptor_json, bridge_source_session_id FROM liminal_sessions WHERE id = 5").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.isNull(0)).isTrue()
                assertThat(c.isNull(1)).isTrue()
            }
        }
    }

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
    fun migrate2To3_addsPranicWaveColumnsWithDefaults_keepingStages() {
        helper.createDatabase(DB_NAME, 2).use { db ->
            insertSequenceWithCountStage(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 3, true, ZenMigrations.MIGRATION_2_3).use { db ->
            assertWaveDefaults(db)
            db.execSQL(
                "UPDATE stages SET wave_enabled = 1, wave_inhale_ms = 6000, wave_lengthening_pct = 3.5, " +
                    "wave_modality = 'BOTH', wave_auto_count = 1 WHERE id = 11",
            )
            db.query("SELECT wave_enabled, wave_inhale_ms, wave_lengthening_pct, wave_modality, wave_auto_count FROM stages WHERE id = 11").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(1)
                assertThat(c.getLong(1)).isEqualTo(6_000L)
                assertThat(c.getFloat(2)).isEqualTo(3.5f)
                assertThat(c.getString(3)).isEqualTo("BOTH")
                assertThat(c.getInt(4)).isEqualTo(1)
            }
        }
    }

    @Test
    fun migrate1To3_chainsBothMigrations() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertSequenceWithCountStage(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 3, true, ZenMigrations.MIGRATION_1_2, ZenMigrations.MIGRATION_2_3).use { db ->
            assertWaveDefaults(db)
            db.query("SELECT name FROM liminal_profiles").use { c ->
                assertThat(c.count).isEqualTo(1)
            }
        }
    }

    @Test
    fun migrate3To4_addsDepthOverridesAndHarmonicSwitch_keepingStagesAndWaves() {
        helper.createDatabase(DB_NAME, 3).use { db ->
            insertSequenceWithCountStage(db)
            db.execSQL("UPDATE stages SET wave_enabled = 1, wave_inhale_ms = 6000 WHERE id = 11")
        }

        helper.runMigrationsAndValidate(DB_NAME, 4, true, ZenMigrations.MIGRATION_3_4).use { db ->
            assertDepthDefaults(db)
            db.query("SELECT wave_enabled, wave_inhale_ms FROM stages WHERE id = 11").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(1)
                assertThat(c.getLong(1)).isEqualTo(6_000L)
            }
            db.execSQL("UPDATE stages SET short_count = 14, deep_count = 72 WHERE id = 11")
            db.execSQL("UPDATE sequences SET harmonic_progression = 1 WHERE id = 7")
            db.query("SELECT s.short_count, s.deep_count, q.harmonic_progression FROM stages s JOIN sequences q ON q.id = s.sequence_id WHERE s.id = 11").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(14)
                assertThat(c.getInt(1)).isEqualTo(72)
                assertThat(c.getInt(2)).isEqualTo(1)
            }
        }
    }

    @Test
    fun migrate1To4_chainsAllMigrations() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertSequenceWithCountStage(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 4, true, *ZenMigrations.ALL).use { db ->
            assertWaveDefaults(db)
            assertDepthDefaults(db)
            db.query("SELECT name FROM liminal_profiles").use { c ->
                assertThat(c.count).isEqualTo(1)
            }
        }
    }

    @Test
    fun migrate4To5_addsNullableMemoPath_keepingEvents() {
        helper.createDatabase(DB_NAME, 4).use { db ->
            insertNightWithBookmark(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 5, true, ZenMigrations.MIGRATION_4_5).use { db ->
            db.query("SELECT kind, at_wall, audio_memo_path FROM liminal_events WHERE id = 21").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("USER_BOOKMARK")
                assertThat(c.getLong(1)).isEqualTo(6_000L)
                assertThat(c.isNull(2)).isTrue()
            }
            db.execSQL("UPDATE liminal_events SET audio_memo_path = 'night_1000_6000.m4a' WHERE id = 21")
            db.query("SELECT audio_memo_path FROM liminal_events WHERE id = 21").use { c ->
                c.moveToFirst()
                assertThat(c.getString(0)).isEqualTo("night_1000_6000.m4a")
            }
        }
    }

    @Test
    fun migrate1To5_chainsAllMigrations() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertSequenceWithCountStage(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 5, true, *ZenMigrations.ALL).use { db ->
            assertWaveDefaults(db)
            assertDepthDefaults(db)
            insertNightWithBookmark(db)
            db.query("SELECT audio_memo_path FROM liminal_events WHERE id = 21").use { c ->
                c.moveToFirst()
                assertThat(c.isNull(0)).isTrue()
            }
        }
    }

    @Test
    fun migrate5To6_addsRepeatColumns_keepingStagesAsTheyWere() {
        helper.createDatabase(DB_NAME, 5).use { db ->
            insertSequenceWithCountStage(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 6, true, ZenMigrations.MIGRATION_5_6).use { db ->
            db.query("SELECT spec_type, target_count, rounds, rest_seconds, round_steps, step_bell_sound FROM stages WHERE id = 11").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.getString(0)).isEqualTo("COUNT")
                assertThat(c.getInt(1)).isEqualTo(24)
                assertThat(c.getInt(2)).isEqualTo(0)
                assertThat(c.getInt(3)).isEqualTo(0)
                assertThat(c.isNull(4)).isTrue()
                assertThat(c.isNull(5)).isTrue()
            }
            db.execSQL(
                "INSERT INTO stages (id, sequence_id, position, name, spec_type, duration_seconds, rounds, rest_seconds, round_steps, " +
                    "step_bell_sound, step_bell_strikes, bell_sound, bell_strikes) " +
                    "VALUES (12, 7, 1, 'VN', 'ROUNDS', 130, 3, 5, '[{\"name\":\"Vishuddhi\",\"seconds\":10}]', 'chime_wood', 1, 'bowl_soft', 1)",
            )
            db.query("SELECT rounds, rest_seconds, round_steps FROM stages WHERE id = 12").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(3)
                assertThat(c.getInt(1)).isEqualTo(5)
                assertThat(c.getString(2)).contains("Vishuddhi")
            }
        }
    }

    /** Regression: existing stages must read back with no step bell, not a half-filled one (crash on Sequences). */
    @Test
    fun migrate5To6_existingStagesLoadThroughRoomWithoutAStepBell() = runTest {
        helper.createDatabase(DB_NAME, 5).use { db ->
            insertSequenceWithCountStage(db)
        }
        helper.runMigrationsAndValidate(DB_NAME, 6, true, ZenMigrations.MIGRATION_5_6).use { db ->
            db.query("SELECT step_bell_vibrate, step_bell_ears_sealed FROM stages WHERE id = 11").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.isNull(0)).isTrue()
                assertThat(c.isNull(1)).isTrue()
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val room =
            Room.databaseBuilder(context, ZenDatabase::class.java, DB_NAME)
                .addMigrations(*ZenMigrations.ALL)
                .allowMainThreadQueries()
                .build()
        helper.closeWhenFinished(room)

        val stages = room.sequenceDao().observeSequencesWithStages().first().single().stages
        assertThat(stages.single().name).isEqualTo("Kriya Pranayama")
        assertThat(stages.single().stepBell).isNull()
    }

    @Test
    fun migrate1To6_chainsAllMigrations() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertSequenceWithCountStage(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 6, true, *ZenMigrations.ALL).use { db ->
            assertWaveDefaults(db)
            assertDepthDefaults(db)
        }
    }

    @Test
    fun migrate6To7_addsPracticeTokensAndRecallStatus_preservingLegacyRowsAndIdempotency() = runTest {
        helper.createDatabase(DB_NAME, 6).use { db ->
            insertSequenceWithCountStage(db)
            insertNightWithBookmark(db)
            db.execSQL(
                "INSERT INTO session_log (id, sequence_id, sequence_name, started_at, ended_at, planned_seconds, " +
                    "meditated_seconds, stages_planned, stages_completed, outcome, stages_json) " +
                    "VALUES (3, 7, 'Kriya', 100, 200, 60, 60, 1, 1, 'COMPLETED', '[]')",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 7, true, ZenMigrations.MIGRATION_6_7).use { db ->
            db.query("SELECT practice_token FROM session_log WHERE id = 3").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.isNull(0)).isTrue()
            }
            db.query("SELECT practice_token, recall_status FROM liminal_sessions WHERE id = 5").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat(c.isNull(0)).isTrue()
                assertThat(c.getString(1)).isEqualTo("UNKNOWN")
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val room =
            Room.databaseBuilder(context, ZenDatabase::class.java, DB_NAME)
                .addMigrations(*ZenMigrations.ALL)
                .allowMainThreadQueries()
                .build()
        helper.closeWhenFinished(room)

        val logDao = room.sessionLogDao()
        val firstLogId =
            logDao.insertIdempotent(
                dev.zen.core.database.entity.SessionLogEntity(
                    sequenceId = 7L,
                    sequenceName = "Kriya",
                    startedAt = 300L,
                    endedAt = 400L,
                    plannedSeconds = 60,
                    meditatedSeconds = 60,
                    stagesPlanned = 1,
                    stagesCompleted = 1,
                    outcome = "COMPLETED",
                    stagesJson = "[]",
                    practiceToken = "tok-sit-1",
                ),
            )
        val retryLogId =
            logDao.insertIdempotent(
                dev.zen.core.database.entity.SessionLogEntity(
                    sequenceId = 7L,
                    sequenceName = "Kriya",
                    startedAt = 300L,
                    endedAt = 400L,
                    plannedSeconds = 60,
                    meditatedSeconds = 60,
                    stagesPlanned = 1,
                    stagesCompleted = 1,
                    outcome = "COMPLETED",
                    stagesJson = "[]",
                    practiceToken = "tok-sit-1",
                ),
            )
        assertThat(retryLogId).isEqualTo(firstLogId)
        assertThat(logDao.observeAll().first()).hasSize(2)

        val liminalDao = room.liminalDao()
        val firstNightId =
            liminalDao.insertSessionWithEvents(
                LiminalSessionEntity(
                    mode = "PASSIVE_TLR",
                    placementMode = "NIGHTSTAND",
                    profileName = "p",
                    totemSoundId = "totem_theta_shimmer",
                    startedAt = 2_000L,
                    endedAt = 3_000L,
                    conditioningCompleted = false,
                    cuesFired = 0,
                    cuesDeferred = 0,
                    bookmarksCount = 1,
                    outcome = "COMPLETED",
                    practiceToken = "tok-night-1",
                ),
                listOf(LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = 2_500L)),
            )
        val retryNightId =
            liminalDao.insertSessionWithEvents(
                LiminalSessionEntity(
                    mode = "PASSIVE_TLR",
                    placementMode = "NIGHTSTAND",
                    profileName = "p",
                    totemSoundId = "totem_theta_shimmer",
                    startedAt = 2_000L,
                    endedAt = 3_000L,
                    conditioningCompleted = false,
                    cuesFired = 0,
                    cuesDeferred = 0,
                    bookmarksCount = 1,
                    outcome = "COMPLETED",
                    practiceToken = "tok-night-1",
                ),
                listOf(LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = 2_500L)),
            )
        assertThat(retryNightId).isEqualTo(firstNightId)
        assertThat(liminalDao.eventsFor(firstNightId)).hasSize(1)
    }

    @Test
    fun migrate1To7_chainsAllMigrations() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertSequenceWithCountStage(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, 7, true, *ZenMigrations.ALL).use { db ->
            assertWaveDefaults(db)
            assertDepthDefaults(db)
        }
    }

    private fun insertNightWithBookmark(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO liminal_sessions (id, mode, placement_mode, profile_name, totem_sound_id, started_at, ended_at, " +
                "conditioning_completed, cues_fired, cues_deferred, bookmarks_count, outcome) " +
                "VALUES (5, 'PASSIVE_TLR', 'MATTRESS_PILLOW', 'p', 'totem_theta_shimmer', 1000, 9000, 1, 1, 0, 1, 'COMPLETED')",
        )
        db.execSQL("INSERT INTO liminal_events (id, session_id, kind, at_wall) VALUES (21, 5, 'USER_BOOKMARK', 6000)")
    }

    private fun assertDepthDefaults(db: SupportSQLiteDatabase) {
        db.query("SELECT s.name, s.target_count, s.short_count, s.deep_count, q.harmonic_progression FROM stages s JOIN sequences q ON q.id = s.sequence_id WHERE s.id = 11").use { c ->
            assertThat(c.moveToFirst()).isTrue()
            assertThat(c.getString(0)).isEqualTo("Kriya Pranayama")
            assertThat(c.getInt(1)).isEqualTo(24)
            assertThat(c.isNull(2)).isTrue()
            assertThat(c.isNull(3)).isTrue()
            assertThat(c.getInt(4)).isEqualTo(0)
        }
    }

    private fun insertSequenceWithCountStage(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO sequences (id, name, prep_seconds, start_bell_sound, start_bell_strikes, " +
                "start_bell_vibrate, start_bell_ears_sealed, final_bell_sound, final_bell_strikes, " +
                "final_bell_vibrate, final_bell_ears_sealed, sort_order, created_at, updated_at) " +
                "VALUES (7, 'Kriya', 10, 'bowl_soft', 1, 0, 0, 'gong_temple', 3, 0, 0, 0, 1, 1)",
        )
        db.execSQL(
            "INSERT INTO stages (id, sequence_id, position, name, spec_type, duration_seconds, target_count, " +
                "milestone_every, min_interval_ms, bell_sound, bell_strikes, bell_vibrate, bell_ears_sealed, " +
                "horizon_bell_vibrate, horizon_bell_ears_sealed) " +
                // Room writes a null @Embedded bell as explicit NULLs, overriding the column defaults.
                "VALUES (11, 7, 0, 'Kriya Pranayama', 'COUNT', 0, 24, 12, 3000, 'bowl_soft', 1, 0, 0, NULL, NULL)",
        )
    }

    private fun assertWaveDefaults(db: SupportSQLiteDatabase) {
        db.query(
            "SELECT name, target_count, wave_enabled, wave_inhale_ms, wave_crown_hold_ms, wave_exhale_ms, " +
                "wave_root_hold_ms, wave_lengthening_pct, wave_max_scale, wave_modality, wave_auto_count FROM stages WHERE id = 11",
        ).use { c ->
            assertThat(c.moveToFirst()).isTrue()
            assertThat(c.getString(0)).isEqualTo("Kriya Pranayama")
            assertThat(c.getInt(1)).isEqualTo(24)
            assertThat(c.getInt(2)).isEqualTo(0)
            assertThat(c.getLong(3)).isEqualTo(10_000L)
            assertThat(c.getLong(4)).isEqualTo(2_000L)
            assertThat(c.getLong(5)).isEqualTo(10_000L)
            assertThat(c.getLong(6)).isEqualTo(1_000L)
            assertThat(c.getFloat(7)).isEqualTo(2f)
            assertThat(c.getFloat(8)).isEqualTo(1.3f)
            assertThat(c.getString(9)).isEqualTo("HARMONIC_AUDIO")
            assertThat(c.getInt(10)).isEqualTo(0)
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
