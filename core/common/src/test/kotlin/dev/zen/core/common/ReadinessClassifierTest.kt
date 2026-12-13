package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReadinessClassifierTest {
    @Test
    fun healthySit_producesZeroExceptions() {
        val exceptions = ReadinessClassifier.forSit(exactAlarmsAllowed = true, mutedStreamLabel = null)
        assertThat(exceptions).isEmpty()
    }

    @Test
    fun sitWithMissingAlarmsAndMutedStream_reportsBlockingAndDegraded() {
        val exceptions = ReadinessClassifier.forSit(exactAlarmsAllowed = false, mutedStreamLabel = "Alarm")
        assertThat(exceptions.map { it.severity }).containsExactly(ReadinessSeverity.BLOCKING, ReadinessSeverity.DEGRADED).inOrder()
        assertThat(exceptions[0].action).isEqualTo(ReadinessAction.FIX_EXACT_ALARMS)
        assertThat(exceptions[1].action).isEqualTo(ReadinessAction.FIX_AUDIO_VOLUME)
    }

    @Test
    fun healthyPhoneOnlyTonight_producesZeroExceptions() {
        val exceptions =
            ReadinessClassifier.forTonight(
                exactAlarmsAllowed = true,
                mutedStreamLabel = null,
                calibrationMismatchReason = null,
                chargingOnBedding = false,
            )
        assertThat(exceptions).isEmpty()
    }

    @Test
    fun tonightWithMissingAlarms_isBlockingAndCalibrationMismatchIsDegraded() {
        val exceptions =
            ReadinessClassifier.forTonight(
                exactAlarmsAllowed = false,
                mutedStreamLabel = null,
                calibrationMismatchReason = "Audio route changed since calibration.",
                chargingOnBedding = true,
            )
        assertThat(exceptions.any { it.severity == ReadinessSeverity.BLOCKING && it.action == ReadinessAction.FIX_EXACT_ALARMS }).isTrue()
        assertThat(exceptions.any { it.severity == ReadinessSeverity.DEGRADED && it.action == ReadinessAction.RECALIBRATE_FLOOR }).isTrue()
        assertThat(exceptions.any { it.severity == ReadinessSeverity.DEGRADED && it.action == ReadinessAction.REVIEW_TONIGHT }).isTrue()
    }
}
