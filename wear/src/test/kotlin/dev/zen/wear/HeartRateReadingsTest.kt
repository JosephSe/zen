package dev.zen.wear

import android.os.Bundle
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.HeartRateAccuracy
import androidx.health.services.client.data.HeartRateAccuracy.SensorStatus
import androidx.health.services.client.data.SampleDataPoint
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class HeartRateReadingsTest {
    private fun reading(status: SensorStatus?, bpm: Double = 62.0) = SampleDataPoint(
        DataType.HEART_RATE_BPM,
        bpm,
        Duration.ofSeconds(5),
        Bundle(),
        status?.let { HeartRateAccuracy(it) },
    )

    @Test
    fun aWatchOffTheWristOrAnUnreliableSensor_isNotARead() {
        assertThat(reading(SensorStatus.NO_CONTACT).isUsableHeartRate()).isFalse()
        assertThat(reading(SensorStatus.UNRELIABLE).isUsableHeartRate()).isFalse()
    }

    @Test
    fun aGradedReading_isUsed_whateverItsGrade() {
        for (status in listOf(SensorStatus.ACCURACY_HIGH, SensorStatus.ACCURACY_MEDIUM, SensorStatus.ACCURACY_LOW)) {
            assertThat(reading(status).isUsableHeartRate()).isTrue()
        }
    }

    @Test
    fun aReadingWithNoStatus_isUsed_asTheWatchDoesNotSayItIsBad() {
        assertThat(reading(null).isUsableHeartRate()).isTrue()
        assertThat(reading(SensorStatus.UNKNOWN).isUsableHeartRate()).isTrue()
    }
}
