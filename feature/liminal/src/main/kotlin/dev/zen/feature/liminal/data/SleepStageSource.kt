package dev.zen.feature.liminal.data

import android.content.Context
import android.content.pm.PackageManager
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.SleepSessionRecord
import android.os.OutcomeReceiver
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.feature.liminal.domain.SleepStage
import dev.zen.feature.liminal.domain.SleepStageInterval
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.Instant
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** Whether wearable sleep can be read right now. */
enum class HealthAccess {
    /** No Health Connect on this device. */
    UNAVAILABLE,

    /** Available, but the user has not allowed Zen to read sleep. */
    NOT_GRANTED,
    GRANTED,
}

/**
 * Wearable sleep stages from Android 14's built-in Health Connect (plan 0003 §4.2): read-only,
 * on-device, sleep only. Fitbit and Pixel Watch write their nights there.
 */
interface SleepStageSource {
    fun access(): HealthAccess

    /**
     * Stage intervals of the sleep sessions overlapping `[fromWall, toWall]`, oldest first; empty
     * when there are none, or when Health Connect is unavailable or not allowed.
     */
    suspend fun stages(fromWall: Long, toWall: Long): List<SleepStageInterval>

    companion object {
        const val PERMISSION: String = HealthPermissions.READ_SLEEP
    }
}

@Singleton
class HealthConnectSleepSource
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : SleepStageSource {
    private val manager: HealthConnectManager? get() = context.getSystemService(HealthConnectManager::class.java)

    override fun access(): HealthAccess = when {
        manager == null -> HealthAccess.UNAVAILABLE
        context.checkSelfPermission(SleepStageSource.PERMISSION) == PackageManager.PERMISSION_GRANTED -> HealthAccess.GRANTED
        else -> HealthAccess.NOT_GRANTED
    }

    override suspend fun stages(fromWall: Long, toWall: Long): List<SleepStageInterval> {
        val hc = manager ?: return emptyList()
        if (access() != HealthAccess.GRANTED) return emptyList()
        val range =
            TimeInstantRangeFilter
                .Builder()
                .setStartTime(Instant.ofEpochMilli(fromWall))
                .setEndTime(Instant.ofEpochMilli(toWall))
                .build()
        val sessions = mutableListOf<SleepSessionRecord>()
        var page: Long? = null
        var pages = 0
        do {
            val builder =
                ReadRecordsRequestUsingFilters
                    .Builder(SleepSessionRecord::class.java)
                    .setTimeRangeFilter(range)
                    .setPageSize(PAGE_SIZE)
            page?.let(builder::setPageToken)
            val response = read(hc, builder.build()) ?: break
            sessions += response.records
            page = response.nextPageToken.takeIf { it != NO_PAGE }
            pages++
        } while (page != null && pages < MAX_PAGES)
        return sessions.flatMap(::intervalsOf).sortedBy { it.startWall }
    }

    private suspend fun read(
        hc: HealthConnectManager,
        request: ReadRecordsRequestUsingFilters<SleepSessionRecord>,
    ): ReadRecordsResponse<SleepSessionRecord>? = suspendCancellableCoroutine { cont ->
        try {
            hc.readRecords(
                request,
                DIRECT,
                object : OutcomeReceiver<ReadRecordsResponse<SleepSessionRecord>, HealthConnectException> {
                    override fun onResult(result: ReadRecordsResponse<SleepSessionRecord>) = cont.resume(result)

                    override fun onError(error: HealthConnectException) {
                        Log.w(TAG, "Health Connect sleep read failed", error)
                        cont.resume(null)
                    }
                },
            )
        } catch (e: SecurityException) {
            // Permission revoked between the check and the read.
            Log.w(TAG, "Health Connect sleep read refused", e)
            cont.resume(null)
        }
    }

    private companion object {
        const val TAG = "ZenHealthConnect"
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 10
        const val NO_PAGE = -1L
        val DIRECT = Executor { it.run() }
    }
}

/** A session without stages still marks its span as unspecified sleep, not Light. */
internal fun intervalsOf(session: SleepSessionRecord): List<SleepStageInterval> {
    val origin = session.metadata.dataOrigin.packageName
    val recordId = session.metadata.id
    val modified = session.metadata.lastModifiedTime.toEpochMilli()
    val stages = session.stages
    if (stages.isEmpty()) {
        return listOf(
            SleepStageInterval(
                session.startTime.toEpochMilli(),
                session.endTime.toEpochMilli(),
                SleepStage.SLEEPING,
                origin,
                recordId,
                modified,
            ),
        )
    }
    return stages.map { stage ->
        SleepStageInterval(
            stage.startTime.toEpochMilli(),
            stage.endTime.toEpochMilli(),
            stageOf(stage.type),
            origin,
            recordId,
            modified,
        )
    }
}

internal fun stageOf(type: Int): SleepStage = when (type) {
    SleepSessionRecord.StageType.STAGE_TYPE_AWAKE,
    SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_IN_BED,
    SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_OUT_OF_BED,
    -> SleepStage.AWAKE

    SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT -> SleepStage.LIGHT

    SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP -> SleepStage.DEEP

    SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM -> SleepStage.REM

    SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING -> SleepStage.SLEEPING

    else -> SleepStage.UNKNOWN
}
