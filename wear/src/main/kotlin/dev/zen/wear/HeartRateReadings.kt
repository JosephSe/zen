package dev.zen.wear

import androidx.health.services.client.data.HeartRateAccuracy
import androidx.health.services.client.data.HeartRateAccuracy.SensorStatus
import androidx.health.services.client.data.SampleDataPoint

/**
 * A reading from a watch that is off the wrist (`NO_CONTACT`) or whose sensor cannot be trusted
 * (`UNRELIABLE`) is noise: kept, it widens the spread and looks like a REM pulse. A reading with no
 * status at all is used, since the watch has not said it is bad.
 */
internal fun SampleDataPoint<Double>.isUsableHeartRate(): Boolean {
    val status = (accuracy as? HeartRateAccuracy)?.sensorStatus
    return status != SensorStatus.NO_CONTACT && status != SensorStatus.UNRELIABLE
}
