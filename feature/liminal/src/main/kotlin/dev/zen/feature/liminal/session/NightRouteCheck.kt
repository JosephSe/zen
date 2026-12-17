package dev.zen.feature.liminal.session

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.audio.AudioRouteMonitor
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.database.dao.LiminalDao
import dev.zen.feature.liminal.domain.CalibrationFingerprint
import dev.zen.feature.liminal.domain.CalibrationFingerprintMatcher
import dev.zen.feature.liminal.domain.CalibrationMatch
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.Suppression
import kotlinx.serialization.json.Json
import javax.inject.Inject

class NightRouteCheck @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val routes: AudioRouteMonitor,
    private val volumes: StreamVolumes,
    private val dao: LiminalDao,
) {
    suspend fun reason(config: LiminalConfig, carried: Boolean): Suppression? {
        val profile = config.profile
        val step = volumes.step(profile.audioOutput).current
        if (!carried) {
            val row = dao.getProfile(profile.id) ?: return Suppression.CALIBRATION
            val raw = row.calibrationFingerprintJson ?: return Suppression.CALIBRATION
            val fingerprint = runCatching { Json.decodeFromString(CalibrationFingerprint.serializer(), raw) }.getOrNull()
            if (row.totemSoundId != profile.totemSoundId || row.whisperFloorDb != profile.whisperFloorDb ||
                row.calibratedStreamStep != profile.calibratedStreamStep || row.cueBoostDb != profile.cueBoostDb ||
                CalibrationFingerprintMatcher.evaluate(fingerprint, profile, routes.currentRoute(), step, config.placementMode) != CalibrationMatch.Matched
            ) {
                return Suppression.CALIBRATION
            }
        }
        if (step <= 0) return Suppression.MUTED
        if (context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return Suppression.DND
        if (context.getSystemService(AudioManager::class.java)?.mode != AudioManager.MODE_NORMAL) return Suppression.UNAVAILABLE
        return null
    }
}
