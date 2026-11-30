package dev.zen.core.testing

import dev.zen.core.common.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.time.Duration

class FakeClock(
    initialElapsedRealtimeMs: Long = 10_000L,
    initialWallTimeMillis: Long = 1_700_000_000_000L,
    private var zone: ZoneId = ZoneId.of("UTC"),
) : Clock {
    var elapsedRealtimeMs: Long = initialElapsedRealtimeMs
    var currentTimeMillisValue: Long = initialWallTimeMillis

    override fun elapsedRealtime(): Long = elapsedRealtimeMs

    override fun currentTimeMillis(): Long = currentTimeMillisValue

    override fun zoneId(): ZoneId = zone

    fun advanceBy(duration: Duration) {
        advanceByMillis(duration.inWholeMilliseconds)
    }

    fun advanceByMillis(millis: Long) {
        elapsedRealtimeMs += millis
        currentTimeMillisValue += millis
    }

    fun setWallTime(instant: Instant) {
        currentTimeMillisValue = instant.toEpochMilli()
    }

    fun shiftWallClockOnly(millis: Long) {
        currentTimeMillisValue += millis
    }

    fun setZoneId(zoneId: ZoneId) {
        zone = zoneId
    }
}
