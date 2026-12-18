package dev.zen.core.database

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Explicit, schema-tested migrations (`schemas/…/<version>.json`). Never use destructive fallback. */
object ZenMigrations {
    /** v2 adds the Liminal tables (plan 0002 §4.2) and seeds the default Acoustic Profile. */
    val MIGRATION_1_2: Migration =
        object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `liminal_profiles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `totem_sound_id` TEXT NOT NULL, `whisper_floor_db` REAL NOT NULL, " +
                        "`cue_boost_db` REAL NOT NULL, `calibrated_stream_step` INTEGER NOT NULL, " +
                        "`audio_output` TEXT NOT NULL, `updated_at` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `liminal_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`mode` TEXT NOT NULL, `placement_mode` TEXT NOT NULL, `profile_name` TEXT NOT NULL, " +
                        "`totem_sound_id` TEXT NOT NULL, `started_at` INTEGER NOT NULL, `ended_at` INTEGER NOT NULL, " +
                        "`conditioning_completed` INTEGER NOT NULL, `cues_fired` INTEGER NOT NULL, " +
                        "`cues_deferred` INTEGER NOT NULL, `bookmarks_count` INTEGER NOT NULL, `outcome` TEXT NOT NULL, " +
                        "`notes` TEXT NOT NULL DEFAULT '', `tags_csv` TEXT NOT NULL DEFAULT '')",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_liminal_sessions_started_at` ON `liminal_sessions` (`started_at` DESC)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `liminal_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`session_id` INTEGER NOT NULL, `kind` TEXT NOT NULL, `at_wall` INTEGER NOT NULL, " +
                        "`level_db` REAL, `window_index` INTEGER, `pulse_index` INTEGER, " +
                        "FOREIGN KEY(`session_id`) REFERENCES `liminal_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_liminal_events_session_id` ON `liminal_events` (`session_id`)")
                seedDefaultLiminalProfile(db, System.currentTimeMillis())
            }
        }

    /** v3 adds the Organic Pranic Wave columns to `stages` (plan 0003 §1.2); existing stages keep the wave off. */
    val MIGRATION_2_3: Migration =
        object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "`wave_enabled` INTEGER NOT NULL DEFAULT 0",
                    "`wave_inhale_ms` INTEGER NOT NULL DEFAULT 10000",
                    "`wave_crown_hold_ms` INTEGER NOT NULL DEFAULT 2000",
                    "`wave_exhale_ms` INTEGER NOT NULL DEFAULT 10000",
                    "`wave_root_hold_ms` INTEGER NOT NULL DEFAULT 1000",
                    "`wave_lengthening_pct` REAL NOT NULL DEFAULT 2.0",
                    "`wave_max_scale` REAL NOT NULL DEFAULT 1.3",
                    "`wave_modality` TEXT NOT NULL DEFAULT 'HARMONIC_AUDIO'",
                    "`wave_auto_count` INTEGER NOT NULL DEFAULT 0",
                ).forEach { column -> db.execSQL("ALTER TABLE `stages` ADD COLUMN $column") }
            }
        }

    /**
     * v4 adds the Sadhana Depth bead overrides to `stages` (`NULL` = default) and the harmonic
     * stage ladder switch to `sequences` (plan 0003 §2); existing sequences keep their bells.
     */
    val MIGRATION_3_4: Migration =
        object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `stages` ADD COLUMN `short_count` INTEGER")
                db.execSQL("ALTER TABLE `stages` ADD COLUMN `deep_count` INTEGER")
                db.execSQL("ALTER TABLE `sequences` ADD COLUMN `harmonic_progression` INTEGER NOT NULL DEFAULT 0")
            }
        }

    /** v5 links a bookmark to its dark-screen voice memo (plan 0003 §3); `NULL` = no memo. */
    val MIGRATION_4_5: Migration =
        object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `liminal_events` ADD COLUMN `audio_memo_path` TEXT")
            }
        }

    /** v6 adds Repeat blocks (`spec_type = ROUNDS`) to `stages`; existing stages are untouched. */
    val MIGRATION_5_6: Migration =
        object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "`rounds` INTEGER NOT NULL DEFAULT 0",
                    "`rest_seconds` INTEGER NOT NULL DEFAULT 0",
                    "`round_steps` TEXT",
                    "`step_bell_sound` TEXT",
                    "`step_bell_strikes` INTEGER",
                    "`step_bell_vibrate` INTEGER DEFAULT 0",
                    "`step_bell_ears_sealed` INTEGER DEFAULT 0",
                ).forEach { column -> db.execSQL("ALTER TABLE `stages` ADD COLUMN $column") }
                // ADD COLUMN fills the DEFAULT 0 into every existing row, but Room reads a nullable
                // @Embedded bell as absent only when *all* its columns are NULL: clear them again.
                db.execSQL(
                    "UPDATE `stages` SET `step_bell_vibrate` = NULL, `step_bell_ears_sealed` = NULL " +
                        "WHERE `step_bell_sound` IS NULL",
                )
            }
        }

    /** v7 adds nullable unique `practice_token` for idempotent finalization and `recall_status` (plan 0004 §7.2, U3.2). */
    val MIGRATION_6_7: Migration =
        object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `session_log` ADD COLUMN `practice_token` TEXT")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_session_log_practice_token` ON `session_log` (`practice_token`)")
                db.execSQL("ALTER TABLE `liminal_sessions` ADD COLUMN `practice_token` TEXT")
                db.execSQL("ALTER TABLE `liminal_sessions` ADD COLUMN `recall_status` TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_liminal_sessions_practice_token` ON `liminal_sessions` (`practice_token`)")
            }
        }

    val MIGRATION_7_8: Migration =
        object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sequences ADD COLUMN bridge_choice TEXT")
                db.execSQL("ALTER TABLE liminal_profiles ADD COLUMN calibration_fingerprint_json TEXT")
                db.execSQL("ALTER TABLE liminal_sessions ADD COLUMN bridge_descriptor_json TEXT")
                db.execSQL("ALTER TABLE liminal_sessions ADD COLUMN bridge_source_session_id INTEGER REFERENCES session_log(id) ON DELETE SET NULL")
                db.execSQL("ALTER TABLE liminal_sessions ADD COLUMN bridge_familiar INTEGER")
                db.execSQL("CREATE INDEX index_liminal_sessions_bridge_source_session_id ON liminal_sessions(bridge_source_session_id)")
                db.execSQL(
                    """CREATE TABLE resonance_links (
                        id TEXT NOT NULL PRIMARY KEY,
                        source_session_id INTEGER REFERENCES session_log(id) ON DELETE SET NULL,
                        descriptor_json TEXT NOT NULL, created_wall INTEGER NOT NULL, expires_wall INTEGER NOT NULL,
                        note TEXT, consumed INTEGER NOT NULL
                    )""",
                )
                db.execSQL("CREATE INDEX index_resonance_links_source_session_id ON resonance_links(source_session_id)")
            }
        }

    val MIGRATION_8_9: Migration = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE night_anchor_observations (
                    id TEXT NOT NULL PRIMARY KEY, night_id INTEGER NOT NULL REFERENCES liminal_sessions(id) ON DELETE CASCADE,
                    last_input_wall INTEGER, evidence_start_wall INTEGER, evidence_end_wall INTEGER, chosen_anchor_wall INTEGER,
                    quality TEXT NOT NULL, fallback TEXT NOT NULL, source TEXT NOT NULL, algorithm_version INTEGER NOT NULL, automatic_start INTEGER NOT NULL
                )""",
            )
            db.execSQL("CREATE UNIQUE INDEX index_night_anchor_observations_night_id ON night_anchor_observations(night_id)")
        }
    }

    val MIGRATION_9_10: Migration = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE liminal_events ADD COLUMN event_uuid TEXT")
            db.execSQL("ALTER TABLE liminal_events ADD COLUMN phenomenon_tag TEXT")
            db.execSQL("ALTER TABLE liminal_events ADD COLUMN original_tag TEXT")
            db.execSQL("ALTER TABLE liminal_events ADD COLUMN input_source TEXT NOT NULL DEFAULT 'LEGACY'")
            db.execSQL("ALTER TABLE liminal_events ADD COLUMN capture_uncertainty_ms INTEGER")
            db.execSQL("ALTER TABLE liminal_events ADD COLUMN edited_at_wall INTEGER")
            db.execSQL("ALTER TABLE liminal_events ADD COLUMN event_detail TEXT")
            db.execSQL("UPDATE liminal_events SET event_uuid = printf('0000%04x-0000-4000-8000-%012x', (id >> 48) & 65535, id & 281474976710655)")
            db.execSQL("CREATE UNIQUE INDEX index_liminal_events_event_uuid ON liminal_events(event_uuid)")
        }
    }

    val MIGRATION_10_11: Migration = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE arrival_observations (id TEXT NOT NULL PRIMARY KEY, session_id INTEGER, " +
                    "kind TEXT NOT NULL, cycle_ms INTEGER, source TEXT NOT NULL, quality TEXT NOT NULL, " +
                    "coverage_pct INTEGER NOT NULL, hr_change_bpm REAL, algorithm_version INTEGER NOT NULL, " +
                    "captured_wall INTEGER NOT NULL, FOREIGN KEY(session_id) REFERENCES session_log(id) ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX index_arrival_observations_session_id ON arrival_observations(session_id)")
        }
    }

    val MIGRATION_11_12: Migration = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE stages ADD COLUMN input_policy_json TEXT")
            db.execSQL("CREATE TABLE ground_key_profiles (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, config_json TEXT NOT NULL, algorithm_version INTEGER NOT NULL, calibrated_wall INTEGER NOT NULL)")
        }
    }

    val MIGRATION_12_13: Migration = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE liminal_sessions ADD COLUMN output_contract_json TEXT")
            for (column in listOf("delivery_status", "suppression_reason", "cue_uuid")) db.execSQL("ALTER TABLE liminal_events ADD COLUMN $column TEXT")
            db.execSQL("CREATE UNIQUE INDEX index_liminal_events_cue_uuid ON liminal_events(cue_uuid)")
            db.execSQL("UPDATE liminal_events SET delivery_status='LEGACY_ATTEMPT' WHERE kind IN ('CONDITIONING_PULSE','GHOST_CUE_FIRED','WBTB_WAKE')")
        }
    }

    val MIGRATION_13_14: Migration = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE session_log ADD COLUMN cadence_deciseconds BLOB")
            db.execSQL("ALTER TABLE liminal_profiles ADD COLUMN calibrated_band_rms REAL")
            db.execSQL("ALTER TABLE stages ADD COLUMN wave_harmonic_lock INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `dream_fragment_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`night_id` INTEGER NOT NULL, `title` TEXT NOT NULL, `sort_order` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`night_id`) REFERENCES `liminal_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_dream_fragment_groups_night_id` ON `dream_fragment_groups` (`night_id`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `dream_fragment_members` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`group_id` INTEGER NOT NULL, `event_id` INTEGER NOT NULL, `sort_order` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`group_id`) REFERENCES `dream_fragment_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                    "FOREIGN KEY(`event_id`) REFERENCES `liminal_events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_dream_fragment_members_group_id` ON `dream_fragment_members` (`group_id`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_dream_fragment_members_event_id` ON `dream_fragment_members` (`event_id`)")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)

    const val DEFAULT_PROFILE_NAME = "Next to Pillow (Quiet)"
    const val DEFAULT_TOTEM_SOUND_ID = "totem_theta_shimmer"
    const val DEFAULT_WHISPER_FLOOR_DB = -36f
    const val DEFAULT_CUE_BOOST_DB = 2f

    /** Inserts the default profile; used by [MIGRATION_1_2] and by [SeedCallback] on a fresh install. */
    fun seedDefaultLiminalProfile(db: SupportSQLiteDatabase, nowWallMs: Long) {
        db.execSQL(
            "INSERT INTO `liminal_profiles` (`name`, `totem_sound_id`, `whisper_floor_db`, `cue_boost_db`, " +
                "`calibrated_stream_step`, `audio_output`, `updated_at`) VALUES (?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any>(
                DEFAULT_PROFILE_NAME,
                DEFAULT_TOTEM_SOUND_ID,
                DEFAULT_WHISPER_FLOOR_DB.toDouble(),
                DEFAULT_CUE_BOOST_DB.toDouble(),
                1,
                "ALARM",
                nowWallMs,
            ),
        )
    }

    /** Fresh installs start at the latest version and skip migrations, so seed here too. */
    object SeedCallback : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            seedDefaultLiminalProfile(db, System.currentTimeMillis())
        }
    }
}
