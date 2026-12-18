package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AcousticProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeAcousticProfileRepository(
    initial: List<AcousticProfile> = listOf(AcousticProfile(id = 1L, name = "Next to Pillow (Quiet)")),
) : AcousticProfileRepository {
    val profiles = MutableStateFlow(initial)
    val calibrations = mutableListOf<Triple<Long, Float, Int>>()
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

    override fun observeProfiles(): Flow<List<AcousticProfile>> = profiles

    override fun observeProfile(id: Long): Flow<AcousticProfile?> = profiles.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun create(name: String): Long {
        val id = nextId++
        profiles.value = profiles.value + AcousticProfile(id = id, name = name)
        return id
    }

    override suspend fun update(profile: AcousticProfile) {
        profiles.value = profiles.value.map { if (it.id == profile.id) profile.copy(cueBoostDb = AcousticLevels.clampBoost(profile.cueBoostDb)) else it }
    }

    override suspend fun saveCalibration(id: Long, whisperFloorDb: Float, streamStep: Int, fingerprint: String?) {
        calibrations += Triple(id, whisperFloorDb, streamStep)
        profiles.value =
            profiles.value.map {
                if (it.id == id) {
                    it.copy(
                        whisperFloorDb = AcousticLevels.clampFloor(whisperFloorDb),
                        calibratedStreamStep = streamStep,
                        calibratedBandRms = null,
                    )
                } else {
                    it
                }
            }
    }

    override suspend fun saveBandRms(id: Long, rmsDbfs: Float) {
        profiles.value = profiles.value.map { if (it.id == id) it.copy(calibratedBandRms = rmsDbfs) else it }
    }

    override suspend fun delete(id: Long) {
        profiles.value = profiles.value.filterNot { it.id == id }
    }

    fun get(id: Long): AcousticProfile = profiles.value.single { it.id == id }
}
