package dev.zen.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A calibrated Acoustic Profile for Liminal Ghost Chimes (plan 0002 §3.2, §4.2). */
@Entity(tableName = "liminal_profiles")
data class LiminalProfileEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "totem_sound_id")
    val totemSoundId: String,
    /** Calibrated whisper floor in dBFS, `-54..-6`. */
    @ColumnInfo(name = "whisper_floor_db")
    val whisperFloorDb: Float,
    /** Ghost Chime level above the floor in dB, `-1..+6`. */
    @ColumnInfo(name = "cue_boost_db")
    val cueBoostDb: Float,
    /** System stream step at calibration time; a later change triggers a recalibration warning. */
    @ColumnInfo(name = "calibrated_stream_step")
    val calibratedStreamStep: Int,
    /** `AudioOutput` name. */
    @ColumnInfo(name = "audio_output")
    val audioOutput: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "calibration_fingerprint_json") val calibrationFingerprintJson: String? = null,
    /** Scalar 1/3-octave band RMS from Floor Finder. Null until a check is stored. */
    @ColumnInfo(name = "calibrated_band_rms")
    val calibratedBandRms: Float? = null,
)
