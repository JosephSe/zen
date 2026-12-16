package dev.zen.feature.liminal.data

import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.audio.AudioRouteMonitor
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.ResonanceDescriptor
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.Clock
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.LiminalProfileEntity
import dev.zen.core.database.entity.SitTone
import dev.zen.core.datastore.SettingsRepository
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CalibrationFingerprint
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightBridgeSelection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class BridgeOptions(
    val tones: List<SitTone> = emptyList(),
    val draft: SitTone? = null,
    val floors: List<LiminalProfileEntity> = emptyList(),
    val route: AudioRouteInfo? = null,
) {
    fun selection(output: AudioOutput): NightBridgeSelection? {
        val link = draft?.link ?: return null
        val bowl = ResonanceCatalog.decode(link.descriptorJson) ?: return null
        val row = floors.firstOrNull { it.totemSoundId == bowl.soundId && it.audioOutput == output.name } ?: return null
        val raw = row.calibrationFingerprintJson ?: return null
        val fingerprint = runCatching { Json.decodeFromString(CalibrationFingerprint.serializer(), raw) }.getOrNull() ?: return null
        if (fingerprint.streamStep != row.calibratedStreamStep) return null
        return NightBridgeSelection(link.id, bowl, fingerprint, row.whisperFloorDb, row.cueBoostDb)
    }
}

class BridgeStore @Inject constructor(
    private val dao: LiminalDao,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val routes: AudioRouteMonitor,
    private val volumes: StreamVolumes,
) {
    private val time = flow {
        while (true) {
            emit(clock.currentTimeMillis())
            delay(60_000)
        }
    }

    val options = combine(dao.observeTones(clock.currentTimeMillis()), settings.settings, dao.observeProfiles(), routes.observeRoute(), time) { all, prefs, rows, route, now ->
        val eligible = all.filter { it.link.eligible(now) && ResonanceCatalog.decode(it.link.descriptorJson) != null }
        BridgeOptions(eligible, eligible.find { it.link.id == prefs.bridgeDraftId }, rows, route)
    }

    suspend fun floorId(bowl: ResonanceDescriptor, output: AudioOutput): Long {
        val row = dao.observeProfiles().first().find { it.totemSoundId == bowl.soundId && it.audioOutput == output.name }
        if (row != null) return row.id
        val profile = AcousticProfile(0L, "Bridge · ${ResonanceCatalog.pitch(bowl)}", bowl.soundId, audioOutput = output)
        return dao.insertProfile(profile.toEntity(clock.currentTimeMillis()))
    }

    fun matches(config: LiminalConfig): Boolean {
        val bridge = config.bridge ?: return false
        val output = config.profile.audioOutput
        return bridge.matches(output, config.placementMode, routes.currentRoute(), volumes.step(output).current)
    }

    suspend fun canArm(config: LiminalConfig): Boolean {
        val selection = config.bridge ?: return false
        val current = options.first()
        return current.draft?.link?.eligible(clock.currentTimeMillis()) == true &&
            selection == current.selection(config.profile.audioOutput) && matches(config)
    }

    suspend fun consume(id: String) {
        dao.consume(id)
        settings.update { if (it.bridgeDraftId == id) it.copy(bridgeDraftId = null) else it }
    }
}
