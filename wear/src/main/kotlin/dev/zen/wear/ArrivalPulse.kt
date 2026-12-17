package dev.zen.wear

import android.content.Context
import android.os.SystemClock
import androidx.health.services.client.HealthServices
import androidx.health.services.client.MeasureCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import dev.zen.core.wrist.HrSample
import kotlinx.coroutines.delay

/** A local, foreground-only comparison. No companion transport or background permission. */
internal object ArrivalPulse {
    const val UNKNOWN = "Insufficient reading"

    fun compare(samples: List<HrSample>, start: Long): String {
        val valid = samples.filter { it.bpm.isFinite() && it.bpm > 0 }.distinctBy { it.atElapsed }
        fun median(from: Long): Float? {
            val list = valid.filter { it.atElapsed - start in from until from + 20_000L }.map { it.bpm }.sorted()
            if (list.size < 5) return null
            return (list[(list.size - 1) / 2] + list[list.size / 2]) / 2
        }
        val before = median(0) ?: return UNKNOWN
        val after = median(40_000) ?: return UNKNOWN
        return if (before - after >= 3) "Pulse lower in this observation" else "No clear change"
    }

    suspend fun measure(context: Context): String {
        fun available() = WristNightService.heartRateAllowed(context) && !WristRuntime.isCharging(context)
        if (!available()) return UNKNOWN
        val measure = HealthServices.getClient(context).measureClient
        val start = SystemClock.elapsedRealtime()
        val points = mutableListOf<HrSample>()
        var valid = true
        val callback = object : MeasureCallback {
            override fun onAvailabilityChanged(dataType: DeltaDataType<*, *>, availability: Availability) = Unit
            override fun onDataReceived(data: DataPointContainer) {
                data.getData(DataType.HEART_RATE_BPM).forEach {
                    val ms = it.timeDurationFromBoot.toMillis()
                    if (ms in start until start + 60_000L) {
                        if (!it.isUsableHeartRate() || !available()) {
                            valid = false
                        } else {
                            points += HrSample(ms, it.value.toFloat())
                        }
                    }
                }
            }
        }
        try {
            measure.registerMeasureCallback(DataType.HEART_RATE_BPM, callback)
            delay(60_000L)
        } finally {
            measure.unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, callback)
        }
        return if (available() && valid) compare(points, start) else UNKNOWN
    }
}
