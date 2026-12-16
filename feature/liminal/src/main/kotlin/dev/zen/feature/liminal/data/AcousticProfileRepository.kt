package dev.zen.feature.liminal.data

import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.Clock
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.LiminalProfileEntity
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AcousticProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

interface AcousticProfileRepository {
    fun observeProfiles(): Flow<List<AcousticProfile>>

    fun observeProfile(id: Long): Flow<AcousticProfile?>

    /** Inserts a profile with default levels; returns its ID. */
    suspend fun create(name: String): Long

    /** Saves every editable field, clamping levels to their ranges. */
    suspend fun update(profile: AcousticProfile)

    /** Stores a calibration result together with the stream step it was measured at. */
    suspend fun saveCalibration(id: Long, whisperFloorDb: Float, streamStep: Int, fingerprint: String? = null)

    suspend fun delete(id: Long)
}

class AcousticProfileRepositoryImpl
@Inject
constructor(
    private val dao: LiminalDao,
    private val clock: Clock,
) : AcousticProfileRepository {
    override fun observeProfiles(): Flow<List<AcousticProfile>> = dao.observeProfiles().map { rows -> rows.filterNot { it.totemSoundId.startsWith(ResonanceCatalog.PREFIX) }.map { it.toDomain() } }

    override fun observeProfile(id: Long): Flow<AcousticProfile?> = dao.observeProfile(id).map { it?.toDomain() }

    override suspend fun create(name: String): Long = dao.insertProfile(AcousticProfile(id = 0L, name = name).toEntity(clock.currentTimeMillis()))

    override suspend fun update(profile: AcousticProfile) {
        dao.updateProfile(profile.toEntity(clock.currentTimeMillis()))
    }

    override suspend fun saveCalibration(id: Long, whisperFloorDb: Float, streamStep: Int, fingerprint: String?) {
        val current = dao.getProfile(id) ?: return
        dao.updateProfile(
            current.copy(
                whisperFloorDb = AcousticLevels.clampFloor(whisperFloorDb),
                calibrationFingerprintJson = fingerprint,
                calibratedStreamStep = streamStep.coerceAtLeast(0),
                updatedAt = clock.currentTimeMillis(),
            ),
        )
    }

    override suspend fun delete(id: Long) {
        dao.deleteProfile(id)
    }
}

internal fun LiminalProfileEntity.toDomain(): AcousticProfile = AcousticProfile(
    id = id,
    name = name,
    totemSoundId = totemSoundId,
    whisperFloorDb = AcousticLevels.clampFloor(whisperFloorDb),
    cueBoostDb = AcousticLevels.clampBoost(cueBoostDb),
    calibratedStreamStep = calibratedStreamStep,
    audioOutput = AudioOutput.entries.firstOrNull { it.name == audioOutput } ?: AudioOutput.ALARM,
)

internal fun AcousticProfile.toEntity(updatedAt: Long): LiminalProfileEntity = LiminalProfileEntity(
    id = id,
    name = name.trim(),
    totemSoundId = totemSoundId,
    whisperFloorDb = AcousticLevels.clampFloor(whisperFloorDb),
    cueBoostDb = AcousticLevels.clampBoost(cueBoostDb),
    calibratedStreamStep = calibratedStreamStep,
    audioOutput = audioOutput.name,
    updatedAt = updatedAt,
)
