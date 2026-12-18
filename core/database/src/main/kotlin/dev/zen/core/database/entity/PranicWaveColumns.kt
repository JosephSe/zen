package dev.zen.core.database.entity

import androidx.room.ColumnInfo

/**
 * Organic Pranic Wave settings of a Timed/Count stage (plan 0003 §1.2), embedded in `stages`
 * with the `wave_` prefix. Every column has a default so `MIGRATION_2_3` is a plain `ADD COLUMN`.
 */
data class PranicWaveColumns(
    @ColumnInfo(name = "enabled", defaultValue = "0")
    val enabled: Boolean = false,
    @ColumnInfo(name = "inhale_ms", defaultValue = "10000")
    val inhaleMs: Long = 10_000L,
    @ColumnInfo(name = "crown_hold_ms", defaultValue = "2000")
    val crownHoldMs: Long = 2_000L,
    @ColumnInfo(name = "exhale_ms", defaultValue = "10000")
    val exhaleMs: Long = 10_000L,
    @ColumnInfo(name = "root_hold_ms", defaultValue = "1000")
    val rootHoldMs: Long = 1_000L,
    @ColumnInfo(name = "lengthening_pct", defaultValue = "2.0")
    val lengtheningPct: Float = 2f,
    @ColumnInfo(name = "max_scale", defaultValue = "1.3")
    val maxScale: Float = 1.3f,
    /** `WaveModality` name. */
    @ColumnInfo(name = "modality", defaultValue = "'HARMONIC_AUDIO'")
    val modality: String = "HARMONIC_AUDIO",
    /** Count stages only: one bead per completed wave cycle. */
    @ColumnInfo(name = "auto_count", defaultValue = "0")
    val autoCountFromWave: Boolean = false,
    /** Snap the carrier to the stage bowl (plan 0006 J). */
    @ColumnInfo(name = "harmonic_lock", defaultValue = "0")
    val harmonicLock: Boolean = false,
)
