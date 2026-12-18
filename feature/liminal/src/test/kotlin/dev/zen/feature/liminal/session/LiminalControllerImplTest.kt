package dev.zen.feature.liminal.session

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.SensoryArbiterImpl
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputKind
import dev.zen.core.common.PracticeInputSource
import dev.zen.core.common.ReceiptStatus
import dev.zen.core.database.ZenDatabase
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.datastore.ActiveLiminalDataStore
import dev.zen.core.datastore.ActiveLiminalSnapshot
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.core.testing.FakeActivePracticeCoordinator
import dev.zen.core.testing.FakeAudioRouteMonitor
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.FakeStreamVolumes
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristVerdict
import dev.zen.core.wrist.WristVerdicts
import dev.zen.feature.liminal.data.AcousticProfileRepositoryImpl
import dev.zen.feature.liminal.data.BridgeStore
import dev.zen.feature.liminal.data.VoiceMemoStore
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CalibrationFingerprint
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.domain.NightstandPassthroughGate
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.ReturnAction
import dev.zen.feature.liminal.domain.ReturnAnchorPolicy
import dev.zen.feature.liminal.domain.SilenceContract
import dev.zen.feature.liminal.domain.Suppression
import dev.zen.feature.liminal.domain.WristCueMode
import dev.zen.feature.liminal.testing.AccelTraces
import dev.zen.feature.liminal.testing.FakeAccelerometerSource
import dev.zen.feature.liminal.testing.FakePowerStatus
import dev.zen.feature.liminal.testing.FakeVoiceMemoRecorder
import dev.zen.feature.liminal.testing.FakeWristLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LiminalControllerImplTest {
    private class FakeAlarms : LiminalAlarms {
        data class Armed(
            val token: String,
            val seq: Int,
            val atElapsed: Long,
        )

        var armed: Armed? = null
        var cancels = 0

        override fun schedule(token: String, sequenceNumber: Int, triggerAtElapsed: Long) {
            armed = Armed(token, sequenceNumber, triggerAtElapsed)
        }

        override fun cancel() {
            armed = null
            cancels++
        }
    }

    private class FakeSnapshots : ActiveLiminalDataStore {
        val state = MutableStateFlow<ActiveLiminalSnapshot?>(null)
        override val snapshot: Flow<ActiveLiminalSnapshot?> = state
        var failSaves = false

        override suspend fun get() = state.value

        override suspend fun save(snapshot: ActiveLiminalSnapshot) {
            if (failSaves) throw java.io.IOException("Simulated storage full")
            state.value = snapshot
        }

        override suspend fun clear() {
            state.value = null
        }
    }

    private lateinit var db: ZenDatabase
    private val t0 = 5_000_000L
    private val wall0 = 1_700_000_000_000L
    private val clock = FakeClock(initialElapsedRealtimeMs = t0, initialWallTimeMillis = wall0)
    private val alarms = FakeAlarms()
    private val snapshots = FakeSnapshots()
    private val bellPlayer = FakeBellPlayer()
    private val haptics = FakeHapticCuePlayer()
    private val coordinator = FakeActivePracticeCoordinator()
    private var bootCount = 7
    private var serviceStarts = 0
    private var serviceThrows = false
    private val accelerometer = FakeAccelerometerSource()
    private var mattressGate = MattressAccelerometerGate(accelerometer, clock)
    private val recorder = FakeVoiceMemoRecorder()
    private val wristLink = FakeWristLink(reachable = false)
    private val verdicts = WristVerdicts()

    /** Wrist sends run eagerly, so each test sees them as soon as the controller returns. */
    private val appScope = CoroutineScope(UnconfinedTestDispatcher())

    @get:Rule
    val tmp = TemporaryFolder()
    private val memoDir: File by lazy { tmp.newFolder(VoiceMemoStore.DIR) }
    private val memos by lazy { VoiceMemoStore(memoDir) }

    private val profile =
        AcousticProfile(
            id = 1L,
            name = "Next to Pillow (Quiet)",
            totemSoundId = BellCatalog.TOTEM_CRYSTAL_DROP,
            whisperFloorDb = -36f,
            cueBoostDb = 2f,
            audioOutput = AudioOutput.MEDIA,
        )

    @Before
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), ZenDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun controller(
        scope: CoroutineScope = appScope,
        recallDrafts: RecallDraftStore = RecallDraftStore.None,
        bridges: BridgeStore? = null,
        sampler: ReturnSampler? = null,
    ) = LiminalControllerImpl(
        clock = clock,
        liminalDao = db.liminalDao(),
        snapshots = snapshots,
        alarms = alarms,
        bellPlayer = bellPlayer,
        haptics = haptics,
        coordinator = coordinator,
        serviceLauncher = {
            serviceStarts++
            if (serviceThrows) throw IllegalStateException("ForegroundServiceStartNotAllowedException")
        },
        bootCountProvider = { bootCount },
        gates = RemGatesImpl(mattressGate, wristLink, verdicts, clock, scope),
        memos = memos,
        recorder = recorder,
        wrist = wristLink,
        appScope = scope,
        recallDrafts = recallDrafts,
        sensoryArbiter = SensoryArbiterImpl(haptics, clock),
        bridges = bridges,
        sampler = sampler,
    )

    private class PromptDrafts : RecallDraftStore by RecallDraftStore.None {
        val prompted = mutableListOf<Long>()

        override suspend fun markUnfinished(nightId: Long) {
            prompted += nightId
        }
    }

    /** L2 engine tests run on the nightstand (no stillness alarms); the L4 tests pass the mattress. */
    private fun config(
        mode: LiminalMode = LiminalMode.PASSIVE_TLR,
        placement: PlacementMode = PlacementMode.NIGHTSTAND,
    ) = LiminalConfig(mode = mode, profile = profile, placementMode = placement, ladderPulsesPerWindow = 3)

    private val token: String get() = alarms.armed?.token.orEmpty()

    /** Moves the clock to the armed alarm and delivers it, as `AlarmManager` would. */
    private suspend fun LiminalControllerImpl.deliverNext(): Boolean {
        val armed = alarms.armed ?: return false
        clock.advanceByMillis(armed.atElapsed - clock.elapsedRealtime())
        onAlarm(armed.token, armed.seq)
        return true
    }

    private fun played(): List<Pair<BellCue, BellPlaybackSettings>> = bellPlayer.played

    @Test fun quietKeepsCaptureDuringWakeAndNeverConfirmsAFailedWrite() = runTest {
        val owner = controller()
        owner.start(config(LiminalMode.WBTB_CANWILD).copy(runBedtimeConditioning = false))
        snapshots.failSaves = true
        owner.setQuiet(true)
        assertThat(owner.night.value!!.runtime.quietFailed).isTrue()
        assertThat(haptics.calls).isEmpty()
        snapshots.failSaves = false
        owner.deliverNext()
        assertThat(played()).isEmpty()
        assertThat(owner.tap()).isEqualTo(NightTapKind.BOOKMARKED)
        assertThat(owner.night.value!!.runtime.outputs.quiet).isTrue()
        assertThat(owner.night.value!!.runtime.quietFailed).isFalse()
    }

    @Test
    fun observation_reservesBeforeSamplingLocksThenRejectsOldAlarmAndStopsAfterTwoBlocks() = runTest {
        val sampler = ReturnSampler(accelerometer, FakePowerStatus(), wristLink, verdicts, clock)
        val owner = controller(backgroundScope, sampler = sampler)
        owner.start(
            config(LiminalMode.WBTB_CANWILD, PlacementMode.MATTRESS_PILLOW).copy(
                runBedtimeConditioning = false,
                returnPolicy = ReturnAnchorPolicy(observe = true),
            ),
        )
        owner.deliverNext()
        owner.tap()
        owner.deliverNext()
        val observing = NightRuntimeCodec.decode(requireNotNull(snapshots.state.value).payloadJson)!!
        assertThat(observing.anchor?.spentMs).isEqualTo(180_000)
        assertThat(played()).hasSize(1)
        runCurrent()
        assertThat(accelerometer.isRegistered).isTrue()
        accelerometer.emit(AccelTraces.stationary(clock.elapsedRealtime(), 180_000))
        clock.advanceByMillis(180_000)
        advanceTimeBy(180_000)
        runCurrent()
        assertThat(accelerometer.isRegistered).isFalse()
        val locked = requireNotNull(owner.night.value?.runtime)
        assertThat(locked.anchor?.chosen).isEqualTo(clock.elapsedRealtime() - 200L)
        val stale = requireNotNull(alarms.armed)
        owner.tap()
        runCurrent()
        assertThat(owner.night.value?.runtime?.anchor?.spentMs).isEqualTo(360_000)
        assertThat(alarms.armed?.atElapsed).isEqualTo(observing.anchor?.deadline)
        owner.onAlarm(stale.token, stale.seq)
        assertThat(played()).hasSize(1)
        owner.tap()
        runCurrent()
        assertThat(accelerometer.registrations).isEqualTo(2)
        assertThat(accelerometer.isRegistered).isFalse()
        owner.deliverNext()
        assertThat(owner.night.value?.runtime?.pendingCues).isEmpty()
        owner.end()
        val dao = db.liminalDao()
        val observation = dao.observation(dao.observeSessions().first().single().id)
        assertThat(observation?.quality).isEqualTo("TOUCH_ONLY")
        assertThat(observation?.fallback).isEqualTo("NO_REBOUND")
        assertThat(observation?.evidenceEndWall).isNull()
    }

    @Test
    fun return_restoreSpendsIncompleteBlockAndNightstandNeverRegistersPhone() = runTest {
        val sampler = ReturnSampler(accelerometer, FakePowerStatus(), wristLink, verdicts, clock)
        val owner = controller(backgroundScope, sampler = sampler)
        val plan = config(LiminalMode.WBTB_CANWILD, PlacementMode.MATTRESS_PILLOW).copy(
            runBedtimeConditioning = false,
            returnPolicy = ReturnAnchorPolicy(observe = true),
        )
        owner.start(plan)
        owner.deliverNext()
        owner.tap()
        owner.returnAction(ReturnAction.RECORD)
        val recovered = controller(backgroundScope, sampler = sampler)
        recovered.restoreIfNeeded()
        val restored = recovered.night.value!!.runtime.anchor!!
        assertThat(restored.spentMs).isEqualTo(360_000L)
        assertThat(restored.chosen).isNull()
        assertThat(restored.lastInput).isEqualTo(clock.elapsedRealtime())
        val again = controller(backgroundScope, sampler = sampler)
        again.restoreIfNeeded()
        assertThat(again.night.value!!.runtime.anchor?.blockStart).isNull()
        assertThat(sampler.possible(LiminalTimeline.start(plan.copy(placementMode = PlacementMode.NIGHTSTAND), 0, 0))).isFalse()
    }

    @Test
    fun carryRequiresExactFloorRestoresWithoutSourceAndSkipsChangedRoute() = runTest {
        val prefs = FakeSettingsRepository()
        val routes = FakeAudioRouteMonitor()
        val store = BridgeStore(db.liminalDao(), prefs, clock, routes, FakeStreamVolumes())
        val bowl = ResonanceCatalog.bowls[2]
        val log = SessionLogEntity(
            sequenceId = null, sequenceName = "Dusk", startedAt = wall0 - 60_000, endedAt = wall0,
            plannedSeconds = 60, meditatedSeconds = 60, stagesPlanned = 1, stagesCompleted = 1,
            outcome = "COMPLETED", stagesJson = "[]", practiceToken = "sit",
        )
        db.sessionLogDao().finish(log, bowl.encode())
        prefs.update { it.copy(bridgeDraftId = "sit") }
        assertThat(alarms.armed).isNull()
        val floorId = store.floorId(bowl, AudioOutput.MEDIA)
        assertThat(store.options.first().selection(AudioOutput.MEDIA)).isNull()
        val fingerprint = CalibrationFingerprint(
            "speaker",
            "Phone speaker",
            "MEDIA",
            1,
            bowl.soundId,
            placementModeName = "NIGHTSTAND",
            resonanceHash = bowl.contentHash,
        )
        val repo = AcousticProfileRepositoryImpl(db.liminalDao(), clock)
        repo.saveCalibration(floorId, -42f, 1, Json.encodeToString(CalibrationFingerprint.serializer(), fingerprint))
        assertThat(repo.observeProfiles().first()).isEmpty()
        val selection = requireNotNull(store.options.first().selection(AudioOutput.MEDIA))
        val plan = config().copy(bridge = selection)
        val owner = controller(bridges = store)
        assertThat(owner.start(plan.copy(placementMode = PlacementMode.MATTRESS_PILLOW))).isEqualTo(NightStartResult.NEEDS_CALIBRATION)
        assertThat(owner.start(plan.copy(bridge = selection.copy(descriptor = ResonanceCatalog.bowls[0])))).isEqualTo(NightStartResult.NEEDS_CALIBRATION)
        assertThat(selection.matches(AudioOutput.MEDIA, PlacementMode.NIGHTSTAND, routes.currentRoute(), 2)).isFalse()
        assertThat(owner.start(plan)).isEqualTo(NightStartResult.STARTED)
        val ordinary = LiminalTimeline.start(config(), t0, wall0)
        assertThat(owner.night.value!!.runtime.pendingCues.map { it.atElapsed }).isEqualTo(ordinary.pendingCues.map { it.atElapsed })
        assertThat(prefs.current.bridgeDraftId).isNull()
        db.sessionLogDao().deleteById(requireNotNull(db.sessionLogDao().idByPracticeToken("sit")))
        repo.delete(floorId)
        val restored = controller(bridges = store)
        restored.restoreIfNeeded()
        assertThat(restored.night.value!!.runtime.config).isEqualTo(plan)
        restored.deliverNext()
        assertThat(played().single().first.soundId).isEqualTo(bowl.soundId)
        assertThat(played().single().second.attenuationDb).isEqualTo(-38f)
        routes.setRoute(AudioRouteInfo("bt", "Bluetooth", true))
        restored.deliverNext()
        assertThat(played()).hasSize(1)
        assertThat(restored.night.value!!.runtime.outputs.receipts.last().reason).isEqualTo(Suppression.CALIBRATION)
        routes.setRoute(AudioRouteInfo.PHONE_SPEAKER)
        repeat(4) { restored.deliverNext() }
        assertThat(played()).hasSize(4)
        assertThat(played().last().first.soundId).isEqualTo(bowl.soundId)
        assertThat(played().last().second.attenuationDb).isEqualTo(-40f)
        restored.end()
        val night = db.liminalDao().observeSessions().first().single()
        assertThat(night.bridgeDescriptorJson).isEqualTo(bowl.encode())
        assertThat(night.bridgeSourceSessionId).isNull()
    }

    @Test
    fun start_armsTheFirstConditioningPulsePersistsAndStartsTheService() = runTest {
        val controller = controller()

        assertThat(controller.start(config())).isEqualTo(NightStartResult.STARTED)

        assertThat(alarms.armed?.atElapsed).isEqualTo(t0 + 15_000L)
        assertThat(alarms.armed?.seq).isEqualTo(0)
        assertThat(snapshots.state.value?.token).isEqualTo(token)
        assertThat(snapshots.state.value?.bootCount).isEqualTo(7)
        assertThat(snapshots.state.value?.plannedEndWallMs).isEqualTo(controller.night.value?.runtime?.endsAtElapsed?.let { wall0 + it - t0 })
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.LIMINAL)
        assertThat(serviceStarts).isEqualTo(1)
        assertThat(played()).isEmpty()
    }

    @Test
    fun start_expiredSingleChimeReleasesNothingAndDoesNotThrow() = runTest {
        val owner = controller()
        val minute = Instant.ofEpochMilli(wall0).atZone(ZoneOffset.UTC).let { it.hour * 60 + it.minute + 1 }
        val plan = config().copy(
            runBedtimeConditioning = false,
            silenceGate = 2.hours,
            singleChimeSlot = 2,
            contract = SilenceContract(cutoffMinute = minute, zone = "UTC"),
        )
        assertThat(LiminalTimeline.scheduleBlocker(plan, t0, wall0)).isNotNull()
        assertThat(LiminalTimeline.start(plan, t0, wall0).pendingCues.none { it.kind == CueKind.GHOST }).isTrue()
        assertThat(owner.start(plan)).isEqualTo(NightStartResult.NOT_SCHEDULABLE)
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.NONE)
        assertThat(owner.night.value).isNull()
    }

    @Test
    fun start_isRefusedWhileASitIsRunning() = runTest {
        coordinator.setActive(ActivePracticeType.SEQUENCE)

        assertThat(controller().start(config())).isEqualTo(NightStartResult.BUSY)
        assertThat(alarms.armed).isNull()
        assertThat(snapshots.state.value).isNull()
    }

    @Test
    fun simulatedNight_conditioningThenSilenceGateThenGhostChimes_thenLogsAndReleases() = runTest {
        val controller = controller()
        controller.start(config())

        repeat(4) { controller.deliverNext() }
        assertThat(played().map { it.first.soundId }.distinct()).containsExactly(BellCatalog.TOTEM_CRYSTAL_DROP)
        assertThat(played().map { it.second.copy(nightDeadlineElapsed = null, onNightEmission = null) }.distinct())
            .containsExactly(BellPlaybackSettings(volumePct = 100f, output = AudioOutput.MEDIA, attenuationDb = -32f))

        controller.deliverNext()
        assertThat(controller.night.value?.runtime?.phase).isEqualTo(NightPhase.SILENCE_GATE)
        assertThat(alarms.armed?.atElapsed).isEqualTo(t0 + 180_000L + 4.hours.inWholeMilliseconds + 45.minutes.inWholeMilliseconds)

        while (controller.deliverNext()) Unit

        val ghost = played().drop(4)
        assertThat(ghost).hasSize(9)
        assertThat(ghost.take(3).map { it.second.attenuationDb }).containsExactly(-34f, -34f, -34f).inOrder()
        assertThat(controller.night.value?.runtime?.isFinished).isTrue()
        assertThat(snapshots.state.value).isNull()
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.NONE)
        assertThat(alarms.cancels).isAtLeast(1)

        val logged = db.liminalDao().observeSessions().first().single()
        assertThat(logged.outcome).isEqualTo("COMPLETED")
        assertThat(logged.mode).isEqualTo("PASSIVE_TLR")
        assertThat(logged.profileName).isEqualTo("Next to Pillow (Quiet)")
        assertThat(logged.totemSoundId).isEqualTo(BellCatalog.TOTEM_CRYSTAL_DROP)
        assertThat(logged.conditioningCompleted).isTrue()
        assertThat(logged.cuesFired).isEqualTo(9)
        assertThat(logged.startedAt).isEqualTo(wall0)
        val events = db.liminalDao().eventsFor(logged.id)
        assertThat(events.map { it.kind }.count { it == "CONDITIONING_PULSE" }).isEqualTo(4)
        assertThat(events.first().atWall).isEqualTo(wall0 + 15_000L)
        assertThat(events.last().kind).isEqualTo("GHOST_CUE_FIRED")
        assertThat(events.last().windowIndex).isEqualTo(2)
        assertThat(events.last().pulseIndex).isEqualTo(2)
    }

    @Test
    fun bookmark_ticksAndWithholdsTheRestOfTheWindow() = runTest {
        val controller = controller()
        controller.start(config())
        repeat(6) { controller.deliverNext() } // 4 conditioning, lights-out, first Ghost Chime
        assertThat(played()).hasSize(5)
        clock.advanceByMillis(20_000L)

        assertThat(controller.tap()).isEqualTo(NightTapKind.BOOKMARKED)

        assertThat(haptics.calls).containsExactly("bead")
        val runtime = requireNotNull(controller.night.value).runtime
        assertThat(runtime.pulsesCancelled).isEqualTo(2)
        assertThat(alarms.armed?.seq).isEqualTo(runtime.transitionSeq)
        assertThat(alarms.armed?.atElapsed).isEqualTo(runtime.pendingCues.first().atElapsed)
        assertThat(runtime.pendingCues.first().windowIndex).isEqualTo(1)
    }

    // The watch ticks for a wrist tap; the phone on the nightstand buzzed too.
    @Test
    fun aWristTap_bookmarksWithoutVibratingThePhone() = runTest {
        val controller = controller()
        controller.start(config())
        repeat(6) { controller.deliverNext() }
        clock.advanceByMillis(20_000L)

        assertThat(controller.tap(feelOnPhone = false)).isEqualTo(NightTapKind.BOOKMARKED)

        assertThat(haptics.calls).isEmpty()
        assertThat(requireNotNull(controller.night.value).runtime.pulsesCancelled).isEqualTo(2)
    }

    @Test
    fun aWristTapOnTheWakeBowl_silencesItWithoutVibratingThePhone() = runTest {
        val controller = controller()
        controller.start(config(LiminalMode.WBTB_CANWILD))
        repeat(6) { controller.deliverNext() }

        assertThat(controller.tap(feelOnPhone = false)).isEqualTo(NightTapKind.WAKE_ACKNOWLEDGED)
        assertThat(bellPlayer.isPlaying.value).isFalse()
        assertThat(haptics.calls).isEmpty()
    }

    @Test
    fun wbtb_wakeBowlStopsOnTheAcknowledgingTap_thenTheNodChimeAndReboundCues() = runTest {
        val controller = controller()
        controller.start(config(LiminalMode.WBTB_CANWILD))
        repeat(5) { controller.deliverNext() } // conditioning + lights-out
        controller.deliverNext() // wake bowl, attempt 1

        assertThat(played().last().first.soundId).isEqualTo(BellCatalog.BOWL_SOFT)
        assertThat(played().last().second.attenuationDb).isEqualTo(-26f)
        assertThat(bellPlayer.isPlaying.value).isTrue()

        assertThat(controller.tap()).isEqualTo(NightTapKind.WAKE_ACKNOWLEDGED)
        assertThat(bellPlayer.isPlaying.value).isFalse()
        assertThat(haptics.calls).containsExactly("milestone")
        assertThat(controller.night.value?.runtime?.phase).isEqualTo(NightPhase.WBTB_BRIDGE)

        controller.deliverNext()
        assertThat(played().last().first.soundId).isEqualTo(BellCatalog.CHIME_WOOD)
        assertThat(controller.night.value?.runtime?.phase).isEqualTo(NightPhase.REM_WINDOWS)
        controller.deliverNext()
        assertThat(played().last().first.soundId).isEqualTo(BellCatalog.TOTEM_CRYSTAL_DROP)
    }

    @Test
    fun staleAndDuplicateAlarms_areIgnored() = runTest {
        val controller = controller()
        controller.start(config())
        val first = requireNotNull(alarms.armed)
        clock.advanceByMillis(first.atElapsed - clock.elapsedRealtime())
        controller.onAlarm(first.token, first.seq)
        val after = controller.night.value

        controller.onAlarm(first.token, first.seq)
        controller.onAlarm("someone-else", after?.runtime?.transitionSeq ?: 0)

        assertThat(controller.night.value).isEqualTo(after)
        assertThat(played()).hasSize(1)
    }

    @Test
    fun restoreAfterProcessDeath_rearmsTheOverdueCueAndRingsItOnce() = runTest {
        controller().start(config())
        val armed = requireNotNull(alarms.armed)
        clock.advanceByMillis(armed.atElapsed - clock.elapsedRealtime() + 5_000L)

        val revived = controller()
        revived.restoreIfNeeded()
        assertThat(revived.night.value?.token).isEqualTo(armed.token)
        assertThat(alarms.armed?.atElapsed).isEqualTo(armed.atElapsed)
        assertThat(played()).isEmpty()

        revived.onAlarm(armed.token, armed.seq)
        revived.onAlarm(armed.token, armed.seq)
        assertThat(played()).hasSize(1)
    }

    @Test
    fun restoreWhileASitHoldsTheClaim_startsNothingAndKeepsTheSnapshot() = runTest {
        controller().start(config())
        val saved = snapshots.state.value
        coordinator.setActive(ActivePracticeType.SEQUENCE)
        alarms.armed = null
        val startsBefore = serviceStarts

        val revived = controller()
        revived.restoreIfNeeded()

        assertThat(revived.night.value).isNull()
        assertThat(alarms.armed).isNull()
        assertThat(serviceStarts).isEqualTo(startsBefore)
        assertThat(snapshots.state.value).isEqualTo(saved)
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)
    }

    // Batch 4: a night started in a fresh process before the restore initializer ran overwrote the saved night unlogged.
    @Test
    fun startInAFreshProcess_beforeRestore_resumesTheSavedNightInsteadOfOverwritingIt() = runTest {
        controller().start(config())
        val saved = snapshots.state.value

        val revived = controller()
        val result = revived.start(config())

        assertThat(result).isEqualTo(NightStartResult.BUSY)
        assertThat(revived.night.value?.token).isEqualTo(saved?.token)
        assertThat(snapshots.state.value?.token).isEqualTo(saved?.token)
        assertThat(db.liminalDao().observeSessions().first()).isEmpty()
    }

    @Test
    fun startInAFreshProcess_beforeRestore_keepsTheSavedNightsMemos() = runTest {
        val first = controller()
        first.start(voiceConfig())
        first.startVoiceMemo()
        first.stopVoiceMemo()
        val recorded = memoDir.list()?.toList().orEmpty()
        assertThat(recorded).isNotEmpty()

        controller().start(voiceConfig())

        assertThat(memoDir.list()?.toList()).containsExactlyElementsIn(recorded)
    }

    @Test
    fun startInAFreshProcess_afterAReboot_logsTheSavedNightThenStarts() = runTest {
        controller().start(config())
        val saved = snapshots.state.value
        bootCount = 8

        val revived = controller()
        val result = revived.start(config())

        assertThat(result).isEqualTo(NightStartResult.STARTED)
        assertThat(db.liminalDao().observeSessions().first().map { it.outcome }).contains("INTERRUPTED")
        assertThat(snapshots.state.value?.token).isNotEqualTo(saved?.token)
    }

    @Test
    fun restoreAfterReboot_logsTheNightAsInterruptedAndReleases() = runTest {
        controller().start(config())
        coordinator.setActive(ActivePracticeType.LIMINAL)
        bootCount = 8

        val revived = controller()
        revived.restoreIfNeeded()

        assertThat(revived.night.value).isNull()
        assertThat(snapshots.state.value).isNull()
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.NONE)
        val logged = db.liminalDao().observeSessions().first().single()
        assertThat(logged.outcome).isEqualTo("INTERRUPTED")
        assertThat(logged.endedAt).isEqualTo(wall0)
    }

    @Test
    fun endNight_beforeTheCues_isLoggedCancelled() = runTest {
        val controller = controller()
        controller.start(config())
        clock.advanceByMillis(60 * 60_000L)

        controller.end()

        assertThat(controller.night.value?.runtime?.isFinished).isTrue()
        assertThat(alarms.armed).isNull()
        val logged = db.liminalDao().observeSessions().first().single()
        assertThat(logged.outcome).isEqualTo("CANCELLED")
        assertThat(logged.endedAt).isEqualTo(wall0 + 60 * 60_000L)
        assertThat(controller.tap()).isEqualTo(NightTapKind.IGNORED)

        controller.dismissFinished()
        assertThat(controller.night.value).isNull()
        assertThat(controller.start(config())).isEqualTo(NightStartResult.STARTED)
    }

    @Test
    fun aRefusedServiceStart_neverBreaksTheNight() = runTest {
        serviceThrows = true
        val controller = controller()

        assertThat(controller.start(config())).isEqualTo(NightStartResult.STARTED)
        assertThat(controller.deliverNext()).isTrue()
        assertThat(played()).hasSize(1)
    }

    // --- L4: mattress stillness gate -------------------------------------------------------

    private val ghostLevelDb = -34f
    private val firstWindowAfterLightsOut = (4.hours + 45.minutes).inWholeMilliseconds
    private val sixMinutes = 6.minutes.inWholeMilliseconds

    private fun mattressNight() = config(placement = PlacementMode.MATTRESS_PILLOW).copy(runBedtimeConditioning = false)

    @Test
    fun mattress_sensorIsOffThroughTheSilenceGateAndListensSixMinutesAhead() = runTest {
        val controller = controller()
        controller.start(mattressNight())

        assertThat(accelerometer.isRegistered).isFalse()
        assertThat(alarms.armed?.atElapsed).isEqualTo(t0 + firstWindowAfterLightsOut - sixMinutes)

        controller.deliverNext()

        assertThat(accelerometer.isRegistered).isTrue()
        assertThat(played()).isEmpty()
        assertThat(alarms.armed?.atElapsed).isEqualTo(t0 + firstWindowAfterLightsOut)
    }

    @Test
    fun mattress_stationaryTrace_firesOnTimeAndUnregistersTheSensorImmediately() = runTest {
        val controller = controller()
        controller.start(mattressNight())
        controller.deliverNext() // start listening
        accelerometer.emit(AccelTraces.stationary(clock.elapsedRealtime(), sixMinutes))

        controller.deliverNext() // first pulse

        assertThat(clock.elapsedRealtime()).isEqualTo(t0 + firstWindowAfterLightsOut)
        assertThat(played().single().second.attenuationDb).isEqualTo(ghostLevelDb)
        assertThat(accelerometer.isRegistered).isFalse()
        assertThat(accelerometer.unregistrations).isEqualTo(1)
        assertThat(controller.night.value?.runtime?.count(NightEventKind.GHOST_CUE_DEFERRED)).isEqualTo(0)
    }

    @Test
    fun mattress_tossAndTurnTrace_defersTheChimeTenMinutesAndLogsGhostCueDeferred() = runTest {
        val controller = controller()
        controller.start(mattressNight())
        controller.deliverNext()
        val sampleStart = clock.elapsedRealtime()
        accelerometer.emit(AccelTraces.tossAndTurn(sampleStart, sixMinutes, turnAtElapsed = sampleStart + 4.minutes.inWholeMilliseconds))

        controller.deliverNext() // first pulse is due: the sleeper is moving

        assertThat(played()).isEmpty()
        assertThat(accelerometer.isRegistered).isFalse()
        val night = requireNotNull(controller.night.value).runtime
        assertThat(night.events.map { it.kind }).containsExactly(NightEventKind.GHOST_CUE_DEFERRED)
        // Listening resumes 6 min before the new time, i.e. 4 min from now.
        assertThat(alarms.armed?.atElapsed).isEqualTo(t0 + firstWindowAfterLightsOut + 4.minutes.inWholeMilliseconds)

        controller.deliverNext()
        assertThat(accelerometer.isRegistered).isTrue()
        accelerometer.emit(AccelTraces.stationary(clock.elapsedRealtime(), sixMinutes))
        controller.deliverNext()

        assertThat(clock.elapsedRealtime()).isEqualTo(t0 + firstWindowAfterLightsOut + 10.minutes.inWholeMilliseconds)
        assertThat(played()).hasSize(1)
        assertThat(accelerometer.isRegistered).isFalse()

        controller.end()
        val logged = db.liminalDao().observeSessions().first().single()
        assertThat(logged.cuesDeferred).isEqualTo(1)
        assertThat(logged.cuesFired).isEqualTo(1)
    }

    @Test
    fun mattress_endingTheNightWhileListening_unregistersTheSensor() = runTest {
        val controller = controller()
        controller.start(mattressNight())
        controller.deliverNext()
        assertThat(accelerometer.isRegistered).isTrue()

        controller.end()

        assertThat(accelerometer.isRegistered).isFalse()
    }

    @Test
    fun mattress_restoreWhileListening_registersTheSensorAgain() = runTest {
        val controller = controller()
        controller.start(mattressNight())
        controller.deliverNext()
        // The process died: its listener and gate went with it.
        accelerometer.unregister()
        mattressGate = MattressAccelerometerGate(accelerometer, clock)

        controller().restoreIfNeeded()

        assertThat(accelerometer.isRegistered).isTrue()
    }

    @Test
    fun nightstand_neverTouchesTheSensor() = runTest {
        val controller = controller()
        controller.start(config().copy(runBedtimeConditioning = false))

        controller.deliverNext()

        assertThat(clock.elapsedRealtime()).isEqualTo(t0 + firstWindowAfterLightsOut)
        assertThat(played()).hasSize(1)
        assertThat(accelerometer.registrations).isEqualTo(0)
    }

    // K5: Pixel Watch REM gate and wrist Ghost Tap.

    @Test
    fun wristGate_onTheNightstand_asksTheWatchSixMinutesAhead_andItsDeferralHolds() = runTest {
        wristLink.reachable = true
        val controller = controller()
        controller.start(config().copy(runBedtimeConditioning = false, wristGate = true))
        assertThat(alarms.armed?.atElapsed).isEqualTo(t0 + firstWindowAfterLightsOut - sixMinutes)

        controller.deliverNext()
        assertThat(wristLink.paths).containsExactly(WristProtocol.QUERY_STATE)
        // The phone's own sensor never runs on the nightstand.
        assertThat(accelerometer.registrations).isEqualTo(0)

        // The wrist moved 2 minutes before the window.
        clock.advanceByMillis(4.minutes.inWholeMilliseconds)
        verdicts.record(WristVerdict.DEFER, clock.elapsedRealtime())
        controller.deliverNext()

        assertThat(played()).isEmpty()
        assertThat(wristLink.paths.last()).isEqualTo(WristProtocol.STOP_SAMPLING)
        assertThat(controller.night.value?.runtime?.events?.map { it.kind }).containsExactly(NightEventKind.GHOST_CUE_DEFERRED)
    }

    @Test
    fun wristGate_withTheWatchGone_fallsBackToTheMattressSensor() = runTest {
        val controller = controller()
        controller.start(mattressNight().copy(wristGate = true))
        controller.deliverNext()
        assertThat(accelerometer.isRegistered).isTrue()
        accelerometer.emit(AccelTraces.stationary(clock.elapsedRealtime(), sixMinutes))

        controller.deliverNext()

        assertThat(played().single().second.attenuationDb).isEqualTo(ghostLevelDb)
        assertThat(wristLink.sent).isEmpty()
    }

    @Test fun wristOnlyDoesNotSendOrSubstituteAfterDeclineOrDisconnect() = runTest {
        val controller = controller()
        wristLink.reachable = true
        controller.start(config().copy(runBedtimeConditioning = false, wristCue = WristCueMode.WRIST_ONLY))
        controller.deliverNext()
        controller.onGhostTapDeclined(0)
        controller.onGhostTapDeclined(0)
        wristLink.reachable = false
        controller.deliverNext()
        assertThat(played()).isEmpty()
        assertThat(haptics.calls).isEmpty()
        assertThat(wristLink.sent).isEmpty()
        assertThat(controller.night.value!!.runtime.outputs.receipts.map { it.reason }).containsExactly(Suppression.UNAVAILABLE, Suppression.UNAVAILABLE)
        controller.end()
        controller.onGhostTapDeclined(1)
        assertThat(played()).isEmpty()
    }

    @Test fun unsupportedCombinedRouteFailsClosedIncludingWakeAndConditioning() = runTest {
        val controller = controller()
        controller.start(config(LiminalMode.WBTB_CANWILD).copy(wristCue = WristCueMode.WITH_CHIME))
        repeat(6) { controller.deliverNext() }
        assertThat(played()).isEmpty()
        assertThat(wristLink.sent).isEmpty()
    }

    @Test fun quietSurvivesRestoreAndResumingDoesNotReplaySkippedCues() = runTest {
        val controller = controller()
        controller.start(config().copy(runBedtimeConditioning = false))
        controller.setQuiet(true)
        val restored = controller()
        coordinator.release(ActivePracticeType.LIMINAL)
        restored.restoreIfNeeded()
        assertThat(restored.night.value!!.runtime.outputs.quiet).isTrue()
        restored.deliverNext()
        assertThat(played()).isEmpty()
        restored.setQuiet(false)
        restored.deliverNext()
        assertThat(played()).hasSize(1)
        assertThat(restored.night.value!!.runtime.outputs.claimedPulses).isEqualTo(1)
    }

    @Test fun captureOnlySuppressesConditioningWakeAndWindowsButAllowsBookmarks() = runTest {
        val controller = controller()
        controller.start(config(LiminalMode.WBTB_CANWILD).copy(contract = SilenceContract(captureOnly = true)))
        assertThat(controller.night.value!!.runtime.pendingCues).isEmpty()
        assertThat(controller.tap()).isEqualTo(NightTapKind.BOOKMARKED)
        controller.deliverNext()
        assertThat(played()).isEmpty()
    }

    // K3: dark-screen voice recall.

    private fun voiceConfig() = config().copy(runBedtimeConditioning = false, voiceRecall = true)

    private suspend fun loggedMemos(): List<String?> = db.liminalDao().eventsFor(db.liminalDao().observeSessions().first().single().id)
        .filter { it.kind == "USER_BOOKMARK" }
        .map { it.audioMemoPath }

    @Test
    fun voiceMemo_holdBookmarksAndRecords_releaseLinksTheFile_andTheNightLogsIt() = runTest {
        val controller = controller()
        controller.start(voiceConfig())
        clock.advanceByMillis(1.hours.inWholeMilliseconds)
        val holdWall = clock.currentTimeMillis()

        assertThat(controller.startVoiceMemo()).isTrue()
        assertThat(controller.recordingMemo.value).isTrue()
        assertThat(haptics.calls).containsExactly("milestone")
        val runtime = controller.night.value?.runtime ?: error("no night")
        assertThat(runtime.count(NightEventKind.USER_BOOKMARK)).isEqualTo(1)
        assertThat(recorder.recording?.name).isEqualTo("night_${wall0}_$holdWall.m4a")

        clock.advanceByMillis(20_000L)
        controller.stopVoiceMemo()

        assertThat(controller.recordingMemo.value).isFalse()
        assertThat(haptics.calls).containsExactly("milestone", "bead").inOrder()
        val linked = controller.night.value?.runtime?.events?.single { it.kind == NightEventKind.USER_BOOKMARK }
        assertThat(linked?.audioMemo).isEqualTo("night_${wall0}_$holdWall.m4a")
        assertThat(NightRuntimeCodec.decode(snapshots.state.value?.payloadJson.orEmpty())?.events?.last()?.audioMemo).isEqualTo(linked?.audioMemo)

        controller.end()
        assertThat(loggedMemos()).containsExactly("night_${wall0}_$holdWall.m4a")
        assertThat(memos.exists("night_${wall0}_$holdWall.m4a")).isTrue()
    }

    @Test
    fun voiceMemo_isRefusedWithoutVoiceRecall_duringConditioning_andWhileTheWakeRings() = runTest {
        val off = controller()
        off.start(config().copy(runBedtimeConditioning = false))
        assertThat(off.startVoiceMemo()).isFalse()
        off.end()

        val conditioning = controller()
        conditioning.dismissFinished()
        conditioning.start(config().copy(voiceRecall = true))
        assertThat(conditioning.startVoiceMemo()).isFalse()
        conditioning.end()
        conditioning.dismissFinished()

        val wake = controller()
        wake.start(config(mode = LiminalMode.WBTB_CANWILD).copy(runBedtimeConditioning = false, voiceRecall = true))
        while (wake.night.value?.runtime?.phase != NightPhase.WBTB_WAKE) check(wake.deliverNext())
        assertThat(wake.startVoiceMemo()).isFalse()
        assertThat(wake.night.value?.runtime?.phase).isEqualTo(NightPhase.WBTB_WAKE)

        assertThat(recorder.started).isEmpty()
        assertThat(haptics.calls).doesNotContain("milestone")
    }

    @Test
    fun voiceMemo_tooShortToKeep_deletesTheFile_butKeepsTheBookmark() = runTest {
        val controller = controller()
        controller.start(voiceConfig())
        recorder.durationMs = null

        controller.startVoiceMemo()
        val file = recorder.recording ?: error("not recording")
        controller.stopVoiceMemo()

        assertThat(file.exists()).isFalse()
        val bookmark = controller.night.value?.runtime?.events?.single { it.kind == NightEventKind.USER_BOOKMARK }
        assertThat(bookmark?.audioMemo).isNull()
        assertThat(haptics.calls).doesNotContain("bead")
    }

    @Test
    fun voiceMemo_withoutTheMicrophone_isAPlainBookmark() = runTest {
        val controller = controller()
        controller.start(voiceConfig())
        recorder.available = false

        assertThat(controller.startVoiceMemo()).isFalse()
        controller.stopVoiceMemo()

        assertThat(controller.recordingMemo.value).isFalse()
        assertThat(controller.night.value?.runtime?.count(NightEventKind.USER_BOOKMARK)).isEqualTo(1)
        assertThat(memoDir.list()?.toList().orEmpty()).isEmpty()
        // One tick for the bookmark, never the "listening" pulse.
        assertThat(haptics.calls).containsExactly("bead")
    }

    @Test
    fun endNight_whileRecording_keepsTheMemo() = runTest {
        val controller = controller()
        controller.start(voiceConfig())
        controller.startVoiceMemo()

        controller.end()

        assertThat(recorder.recording).isNull()
        assertThat(loggedMemos().single()).isNotNull()
    }

    @Test
    fun aNightThatEndsByItselfWhileRecording_stillGetsTheMemo() = runTest {
        val controller = controller()
        controller.start(voiceConfig())
        val endsAt = controller.night.value?.runtime?.endsAtElapsed ?: error("open-ended")
        while ((alarms.armed?.atElapsed ?: error("no alarm")) < endsAt) check(controller.deliverNext())
        clock.advanceByMillis(maxOf(0L, endsAt - 60_000L - clock.elapsedRealtime()))
        assertThat(controller.startVoiceMemo()).isTrue()

        check(controller.deliverNext())

        assertThat(controller.night.value?.runtime?.isFinished).isTrue()
        assertThat(recorder.recording).isNull()
        assertThat(controller.recordingMemo.value).isFalse()
        assertThat(loggedMemos().single()).isNotNull()
        assertThat(memoDir.list()?.toList()).hasSize(1)
    }

    @Test
    fun voiceMemo_saysListeningOnlyOnceTheMicrophoneIsOpen() = runTest {
        val controller = controller()
        controller.start(voiceConfig())
        var feltWhileOpening = emptyList<String>()
        recorder.onStart = { feltWhileOpening = haptics.calls.toList() }

        controller.startVoiceMemo()

        assertThat(feltWhileOpening).isEmpty()
        assertThat(haptics.calls).containsExactly("milestone")
    }

    @Test
    fun voiceMemo_silencesARingingChime_beforeTheMicrophoneOpens() = runTest {
        val controller = controller()
        controller.start(voiceConfig())
        while (played().isEmpty()) check(controller.deliverNext())
        assertThat(bellPlayer.isPlaying.value).isTrue()
        var ringingWhileOpening = true
        recorder.onStart = { ringingWhileOpening = bellPlayer.isPlaying.value }

        controller.startVoiceMemo()

        assertThat(ringingWhileOpening).isFalse()
    }

    @Test
    fun aMemoSheltersTheWholeWindowAndTheNextWindowRemainsAvailable() = runTest {
        wristLink.reachable = true
        val controller = controller()
        controller.start(voiceConfig())
        controller.startVoiceMemo()

        // The memo bookmarked before the first window, so every window is still to come.
        check(controller.deliverNext())
        assertThat(controller.night.value!!.runtime.outputs.receipts.last().reason).isEqualTo(Suppression.RECORDING)

        assertThat(played()).isEmpty()
        assertThat(wristLink.sent.map { it.first }).doesNotContain(WristProtocol.GHOST_TAP)

        controller.stopVoiceMemo()
        repeat(2) { check(controller.deliverNext()) }
        assertThat(played()).isEmpty()
        check(controller.deliverNext())
        assertThat(played()).hasSize(1)
    }

    @Test
    fun aWakeAlarm_whileRecordingAMemo_staysSilentAndKeepsTheMemo() = runTest {
        val controller = controller()
        controller.start(config(mode = LiminalMode.WBTB_CANWILD).copy(runBedtimeConditioning = false, voiceRecall = true))
        assertThat(controller.startVoiceMemo()).isTrue()

        check(controller.deliverNext())
        assertThat(played()).isEmpty()
        assertThat(controller.recordingMemo.value).isTrue()
        controller.stopVoiceMemo()

        assertThat(controller.night.value?.runtime?.phase).isEqualTo(NightPhase.WBTB_WAKE)
        assertThat(controller.recordingMemo.value).isFalse()
        assertThat(recorder.recording).isNull()
        assertThat(controller.night.value?.runtime?.events?.single { it.kind == NightEventKind.USER_BOOKMARK }?.audioMemo).isNotNull()
    }

    @Test
    fun voiceMemo_stopsByItselfAtTheThreeMinuteCeiling() = runTest {
        val controller = controller(CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        controller.start(voiceConfig())
        controller.startVoiceMemo()

        advanceTimeBy(LiminalControllerImpl.MEMO_CEILING_MS - 1L)
        runCurrent()
        assertThat(controller.recordingMemo.value).isTrue()
        advanceTimeBy(2L)
        runCurrent()

        assertThat(controller.recordingMemo.value).isFalse()
        assertThat(recorder.stops).isEqualTo(1)
    }

    @Test
    fun aStoppedMemosCeiling_neverCutsTheNextOneShort() = runTest {
        val controller = controller(CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        controller.start(voiceConfig())
        controller.startVoiceMemo()
        controller.stopVoiceMemo()
        advanceTimeBy(2 * 60 * 1_000L)
        clock.advanceByMillis(2 * 60 * 1_000L)
        controller.startVoiceMemo()

        // Past the first memo's ceiling, well within the second's.
        advanceTimeBy(2 * 60 * 1_000L)
        runCurrent()

        assertThat(controller.recordingMemo.value).isTrue()
        assertThat(recorder.stops).isEqualTo(1)
        controller.stopVoiceMemo()
    }

    @Test
    fun start_sweepsMemoFilesNoLoggedBookmarkLinks() = runTest {
        val first = controller()
        first.start(voiceConfig())
        first.startVoiceMemo()
        first.stopVoiceMemo()
        first.end()
        val kept = loggedMemos().single() ?: error("no memo")
        memos.fileFor("night_1_2.m4a")?.writeText("half-written")

        first.start(voiceConfig())

        assertThat(memoDir.list()?.toList()).containsExactly(kept)
    }

    @Test
    fun glyphFailure_stopsLadderWithoutConfirmingOrSaving() = runTest {
        val owner = controller()
        owner.start(config().copy(runBedtimeConditioning = false, glyphs = true))
        owner.deliverNext()
        val before = requireNotNull(owner.night.value).runtime
        val old = requireNotNull(alarms.armed)
        snapshots.failSaves = true
        assertThat(owner.glyph(PhenomenonTag.OBE_EXIT)).isEqualTo(NightTapKind.IGNORED)
        val after = requireNotNull(owner.night.value).runtime
        assertThat(after.captureFailed).isTrue()
        assertThat(after.pulsesCancelled).isGreaterThan(before.pulsesCancelled)
        assertThat(after.events).isEqualTo(before.events)
        owner.onAlarm(old.token, old.seq)
        assertThat(haptics.calls).isEmpty()
        snapshots.failSaves = false
        owner.glyph(PhenomenonTag.LUCID_DREAM)
        assertThat(haptics.calls).containsExactly("LUCID_DREAM")
        assertThat(NightRuntimeCodec.decode(snapshots.state.value!!.payloadJson)!!.events.last().originalTag).isEqualTo("LUCID_DREAM")
    }

    @Test
    fun silentGlyph_survivesRestoreAndMorningCorrectionWithItsOriginalTime() = runTest {
        val owner = controller()
        owner.start(config().copy(runBedtimeConditioning = false, glyphs = true))
        val uuid = java.util.UUID.randomUUID().toString()
        val input = PracticeInput(
            practiceToken = token,
            eventId = uuid,
            inputKind = PracticeInputKind.NIGHT_BOOKMARK,
            source = PracticeInputSource.WRIST,
            sourceSequence = 1L,
            sourceBootId = bootCount,
            payload = "LUCID_DREAM",
            ageMs = 255,
        )
        assertThat(owner.handlePracticeInput(input.copy(practiceToken = "stale")).status).isEqualTo(ReceiptStatus.STALE_TOKEN)
        assertThat(owner.handlePracticeInput(input).status).isEqualTo(ReceiptStatus.ACCEPTED)
        val restored = controller()
        restored.restoreIfNeeded()
        assertThat(restored.handlePracticeInput(input).status).isEqualTo(ReceiptStatus.DUPLICATE)
        clock.advanceByMillis(799)
        restored.handlePracticeInput(input.copy(eventId = "two", sourceSequence = 2))
        assertThat(restored.night.value!!.runtime.events).hasSize(1)
        clock.advanceByMillis(1)
        restored.handlePracticeInput(input.copy(eventId = "three", sourceSequence = 3))
        assertThat(restored.handlePracticeInput(input.copy(eventId = "four", sourceSequence = 4, stageInstanceId = "OTHER")).status).isEqualTo(ReceiptStatus.IGNORED)
        restored.end()
        val dao = db.liminalDao()
        val night = dao.observeSessions().first().single()
        assertThat(night.bookmarksCount).isEqualTo(2)
        dao.editBookmark(night.id, uuid, null, "My note", wall0 + 5000)
        val event = dao.eventsFor(night.id).single { it.eventUuid == uuid }
        assertThat(event.originalTag).isEqualTo("LUCID_DREAM")
        assertThat(event.phenomenonTag).isNull()
        assertThat(event.inputSource).isEqualTo("WRIST")
        assertThat(event.captureUncertaintyMs).isEqualTo(255)
        assertThat(event.atWall).isEqualTo(wall0)
        assertThat(event.eventDetail).isEqualTo("My note")
        assertThat(event.editedAtWall).isEqualTo(wall0 + 5000)
    }

    @Test
    fun tap_saveFailure_rollsBackBookmarkAndEmitsNoHaptic() = runTest {
        val controller = controller()
        controller.start(config().copy(runBedtimeConditioning = false))
        snapshots.failSaves = true

        assertThat(controller.tap()).isEqualTo(NightTapKind.IGNORED)
        assertThat(haptics.calls).isEmpty()
        assertThat(controller.night.value?.runtime?.count(NightEventKind.USER_BOOKMARK)).isEqualTo(0)
    }

    @Test
    fun handlePracticeInput_delayedBookmark_marksTimingUncertain_andDeduplicatesAcrossRestore() = runTest {
        val controller = controller()
        controller.start(config().copy(runBedtimeConditioning = false))
        val nightToken = token

        val delayed =
            PracticeInput(
                practiceToken = nightToken,
                eventId = "night-ev-1",
                inputKind = PracticeInputKind.NIGHT_BOOKMARK,
                source = PracticeInputSource.WRIST,
                sourceSequence = 1L,
                sourceBootId = bootCount,
                ageMs = 5_000L,
            )
        val receipt = controller.handlePracticeInput(delayed)
        assertThat(receipt.status).isEqualTo(ReceiptStatus.ACCEPTED)
        assertThat(receipt.timingUncertain).isTrue()
        assertThat(haptics.calls).isEmpty()

        val restored = controller()
        restored.restoreIfNeeded()
        assertThat(restored.handlePracticeInput(delayed).status).isEqualTo(ReceiptStatus.DUPLICATE)
        assertThat(restored.night.value?.runtime?.count(NightEventKind.USER_BOOKMARK)).isEqualTo(1)
    }

    @Test
    fun finalization_withSamePracticeToken_isIdempotentInRoom() = runTest {
        val controller = controller()
        controller.start(config().copy(runBedtimeConditioning = false))
        val nightToken = token
        controller.end()

        val rows = db.liminalDao().observeSessions().first()
        assertThat(rows).hasSize(1)
        assertThat(rows.single().practiceToken).isEqualTo(nightToken)
        assertThat(rows.single().recallStatus).isEqualTo("UNKNOWN")

        val duplicateId = db.liminalDao().insertSessionWithEvents(rows.single().copy(id = 0L), emptyList())
        assertThat(duplicateId).isEqualTo(rows.single().id)
        assertThat(db.liminalDao().observeSessions().first()).hasSize(1)
    }

    @Test
    fun finalization_promptsOnce_andACompletedReplayDoesNotPromptAgain() = runTest {
        val drafts = PromptDrafts()
        val controller = controller(recallDrafts = drafts)
        controller.start(config().copy(runBedtimeConditioning = false))
        controller.end()

        assertThat(drafts.prompted).hasSize(1)
        val nightId = drafts.prompted.single()
        assertThat(db.liminalDao().recallStatusOf(nightId)).isEqualTo("UNKNOWN")
        db.liminalDao().updateRecall(nightId, notes = "kept", recallStatus = "COMPLETE")

        val finished = controller.night.value ?: error("finished night missing")
        snapshots.state.value =
            ActiveLiminalSnapshot(
                token = finished.token,
                bootCount = bootCount,
                savedAtWallMs = clock.currentTimeMillis(),
                plannedEndWallMs = finished.runtime.endsAtElapsed?.let(finished.runtime::wallTimeOf),
                payloadJson = NightRuntimeCodec.encode(finished.runtime),
            )
        controller.dismissFinished()

        val restored = controller(recallDrafts = drafts)
        restored.restoreIfNeeded()

        assertThat(drafts.prompted).containsExactly(nightId)
        assertThat(db.liminalDao().recallStatusOf(nightId)).isEqualTo("COMPLETE")
    }
}
