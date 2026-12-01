package dev.zen.feature.sequences.testing

import dev.zen.core.testing.FakeClock
import dev.zen.feature.sequences.data.SessionHistoryRepository
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionPlan
import dev.zen.feature.sequences.domain.SessionRecord
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.TapFeedback
import dev.zen.feature.sequences.session.ActiveSession
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.session.StartResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration

object SessionFixtures {
    val soft = Bell("bowl_soft")
    val final = Bell("gong_temple", strikes = 3)

    fun timed(duration: Duration, name: String = "") = Stage(StageId.NEW, name, StageSpec.Timed(duration), soft)

    fun count(target: Int, milestone: Int = 12, minIntervalMs: Long = 500L, name: String = "") = Stage(StageId.NEW, name, StageSpec.Count(target, milestone, minIntervalMs), soft)

    fun open(minimum: Duration, name: String = "") = Stage(StageId.NEW, name, StageSpec.OpenHorizon(minimum, soft), soft)

    fun plan(vararg stages: Stage, prep: Duration = Duration.ZERO, id: Long = 7L, name: String = "Test sit") = SessionPlan(
        sequenceId = SequenceId(id),
        sequenceName = name,
        stages = stages.toList(),
        prepDuration = prep,
        startBell = null,
        finalBell = final,
    )

    fun record(id: Long, meditatedMs: Long = 60_000L, sequenceId: Long? = 7L) = SessionRecord(
        id = id,
        sequenceId = sequenceId?.let(::SequenceId),
        sequenceName = "Sit $id",
        startedWall = 1_700_000_000_000L + id,
        endedWall = 1_700_000_060_000L + id,
        outcome = SessionOutcome.COMPLETED,
        meditatedMs = meditatedMs,
        plannedMs = meditatedMs,
        totalBreathsCounted = 0,
        stagesPlanned = 1,
        stagesCompleted = 1,
        stagesSkipped = 0,
    )
}

/** Drives the real [SessionTimeline] against a [FakeClock]; records calls by name. */
class FakeSessionController(
    private val clock: FakeClock,
) : SessionController {
    private val state = MutableStateFlow<ActiveSession?>(null)
    override val session: StateFlow<ActiveSession?> = state.asStateFlow()

    val calls = mutableListOf<String>()

    fun begin(plan: SessionPlan) {
        state.value = ActiveSession("token", SessionTimeline.start(plan, clock.elapsedRealtime(), clock.currentTimeMillis()).runtime)
    }

    fun set(runtime: SessionRuntime) {
        state.value = ActiveSession("token", runtime)
    }

    private fun update(transform: (SessionRuntime) -> SessionRuntime) {
        val active = state.value ?: return
        state.value = active.copy(runtime = transform(active.runtime))
    }

    override suspend fun start(sequenceId: SequenceId, depth: SadhanaDepth): StartResult {
        calls += "start"
        return StartResult.NOT_FOUND
    }

    override suspend fun pause() {
        calls += "pause"
        update { SessionTimeline.pause(it, clock.elapsedRealtime()) }
    }

    override suspend fun resume() {
        calls += "resume"
        update { SessionTimeline.resume(it, clock.elapsedRealtime()) }
    }

    override suspend fun skip() {
        calls += "skip"
        update { SessionTimeline.skip(it, clock.elapsedRealtime()).runtime }
    }

    override suspend fun end() {
        calls += "end"
        update { SessionTimeline.end(it, clock.elapsedRealtime()).runtime }
    }

    /** Whether each tap asked for the phone's own tick. */
    val tapsFeltOnPhone = mutableListOf<Boolean>()

    override suspend fun recordCountTap(feelOnPhone: Boolean): TapFeedback? {
        calls += "tap"
        tapsFeltOnPhone += feelOnPhone
        var feedback: TapFeedback? = null
        update { rt -> SessionTimeline.recordTap(rt, clock.elapsedRealtime()).also { feedback = it.feedback }.runtime }
        return feedback
    }

    override suspend fun onAlarm(token: String, sequenceNumber: Int) = Unit

    /** A sit saved on disk by a process that has since died; [restoreIfNeeded] brings it back. */
    var savedSit: SessionPlan? = null

    override suspend fun restoreIfNeeded() {
        calls += "restore"
        val saved = savedSit ?: return
        if (state.value == null) begin(saved)
    }

    override fun dismissFinished() {
        calls += "dismiss"
        if (state.value?.runtime?.isFinished == true) state.value = null
    }
}

class FakeSessionHistoryRepository(
    initial: List<SessionRecord> = emptyList(),
) : SessionHistoryRepository {
    val records = MutableStateFlow(initial)

    override fun observeHistory(): Flow<List<SessionRecord>> = records

    override suspend fun latest(): SessionRecord? = records.value.firstOrNull()

    val deleted = mutableListOf<Long>()

    override suspend fun delete(id: Long) {
        deleted += id
        records.value = records.value.filterNot { it.id == id }
    }
}
