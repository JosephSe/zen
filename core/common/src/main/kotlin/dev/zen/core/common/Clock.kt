package dev.zen.core.common

import android.os.SystemClock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

interface Clock {
    fun elapsedRealtime(): Long

    fun currentTimeMillis(): Long

    fun zoneId(): ZoneId = ZoneId.systemDefault()
}

fun Clock.now(): Instant = Instant.ofEpochMilli(currentTimeMillis())

fun Clock.localTime(): LocalTime = ZonedDateTime.ofInstant(now(), zoneId()).toLocalTime()

@Singleton
class SystemClockImpl @Inject constructor() : Clock {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()

    override fun currentTimeMillis(): Long = System.currentTimeMillis()
}
