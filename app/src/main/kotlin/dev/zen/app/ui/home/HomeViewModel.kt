package dev.zen.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.audio.AudioRouteMonitor
import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.SensoryArbiter
import dev.zen.core.audio.SensoryPriority
import dev.zen.core.audio.StreamStep
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.Clock
import dev.zen.core.common.ReadinessClassifier
import dev.zen.core.common.ReadinessException
import dev.zen.core.common.ReadinessSeverity
import dev.zen.core.common.SanctumEntryContext
import dev.zen.core.common.SanctumFace
import dev.zen.core.common.SanctumFaceResolver
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.scheduling.BackgroundReliability
import dev.zen.core.scheduling.BackgroundReliabilityChecker
import dev.zen.core.scheduling.ReliabilityFix
import dev.zen.core.wrist.WristLink
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.PowerState
import dev.zen.feature.liminal.data.PowerStatus
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CalibrationFingerprintMatcher
import dev.zen.feature.liminal.domain.CalibrationMatch
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightPlans
import dev.zen.feature.liminal.domain.NightPlayback
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.SilenceContract
import dev.zen.feature.liminal.domain.WristCueMode
import dev.zen.feature.liminal.domain.playback
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.liminal.session.NightStartResult
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.ui.start.DepthPreview
import dev.zen.feature.sequences.ui.start.depthPreviews
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

data class ActiveSanctumUi(
    val practiceType: ActivePracticeType,
    val title: String,
    val subtitle: String,
    val stageBadge: String,
    val elapsedMs: Long,
    val progress: Float,
)

data class HubSequenceUi(
    val id: SequenceId,
    val name: String,
    val hasAscendingBowls: Boolean,
    val hasPranicWave: Boolean,
    val depthPreviews: List<DepthPreview>,
    val countTargetBreaths: Int?,
    val sequence: MeditationSequence,
)

data class HubLiminalUi(
    val profileId: Long,
    val profileName: String,
    val whisperFloorDb: Float,
    val cueBoostDb: Float = 0f,
    val cueLevelDb: Float,
    val totemSoundId: String,
    val totemName: String,
    val audioOutput: AudioOutput,
    val silenceGateMinutes: Int,
    val wristGateEnabled: Boolean,
    val routeLabel: String = AudioRouteInfo.PHONE_SPEAKER.label,
    val calibrationMatch: CalibrationMatch = CalibrationMatch.UnverifiedLegacy,
    val mode: LiminalMode = LiminalMode.PASSIVE_TLR,
    val placement: PlacementMode = PlacementMode.MATTRESS_PILLOW,
    val bandRms: Float? = null,
)

enum class NightLevel { QUIET, ONE, STANDARD }

/** A temporary ceiling on the saved plan. A silent preference always wins. */
internal data class NightBudget(val level: NightLevel, val windows: Int, val pulses: Int, val conditioning: Boolean)

internal fun nightBudget(level: NightLevel, captureOnly: Boolean, pulses: Int, conditioning: Boolean, windows: Int = 3): NightBudget = when {
    captureOnly || level == NightLevel.QUIET -> NightBudget(NightLevel.QUIET, 0, 0, false)
    level == NightLevel.ONE -> NightBudget(level, 1, 1, false)
    else -> NightBudget(level, windows.coerceIn(1, 3), pulses.coerceIn(1, 3), conditioning)
}

internal fun quickNightConfig(
    level: NightLevel,
    settings: ZenSettings,
    profile: AcousticProfile,
    wristAllowed: Boolean,
    chimeSlot: Int = 0,
    micGranted: Boolean = false,
): LiminalConfig {
    val budget = nightBudget(
        level,
        settings.captureOnly || settings.liminalWristCue != "OFF",
        settings.nightPulses,
        settings.nightConditioning,
    )
    val gate =
        if (settings.liminalSilenceGateMinutes > 0) {
            settings.liminalSilenceGateMinutes.minutes
        } else {
            LiminalConfig.DEFAULT_SILENCE_GATE
        }
    val cue = runCatching { WristCueMode.valueOf(settings.liminalWristCue) }.getOrDefault(WristCueMode.OFF)
    val placement = PlacementMode.entries.find { it.name == settings.liminalPlacement }
        ?: profile.calibratedPlacement
    return NightPlans.build(
        mode = LiminalMode.PASSIVE_TLR,
        profile = profile,
        placement = placement,
        silenceGate = gate,
        voiceRecall = settings.liminalVoiceRecall,
        micGranted = micGranted,
        glyphs = settings.silentGlyphs,
        wristGate = settings.liminalWristGate,
        wristAllowed = wristAllowed,
        wristCue = cue,
        pulses = settings.nightPulses,
        conditioning = settings.nightConditioning,
        captureOnly = settings.captureOnly || budget.level == NightLevel.QUIET,
        cutoffMinute = settings.cutoffMinute,
        windows = if (budget.level == NightLevel.ONE) 1 else settings.nightWindows.coerceIn(1, 3),
        chimeSlot = if (budget.level == NightLevel.ONE) chimeSlot.coerceIn(0, 2) else null,
    )
}

data class HomeUiState(
    val practices: List<MeditationSequence> = emptyList(),
    val nightPlan: LiminalConfig? = null,
    val lastNight: NightPlayback? = null,
    val captureOnly: Boolean = false,
    val nightPulses: Int = 1,
    val nightConditioning: Boolean = true,
    val cutoffMinute: Int = 480,
    val activePractice: ActivePracticeType = ActivePracticeType.NONE,
    val activeSanctum: ActiveSanctumUi? = null,
    val selectedFace: SanctumFace = SanctumFace.SIT,
    val faceResolved: Boolean = false,
    val reliability: BackgroundReliability? = null,
    val zeroPhotonVeil: Boolean = true,
    val nightSafeLatched: Boolean = false,
    val primarySequence: HubSequenceUi? = null,
    val liminalSummary: HubLiminalUi? = null,
    val sitExceptions: List<ReadinessException> = emptyList(),
    val tonightExceptions: List<ReadinessException> = emptyList(),
    val watchReachable: Boolean? = null,
    val watchTransportAvailable: Boolean = true,
    val healthAccess: HealthAccess = HealthAccess.UNAVAILABLE,
    val previewingTotem: Boolean = false,
    val armingNight: Boolean = false,
    val armErrorMessage: String? = null,
    /** Night whose recall is still unanswered. Null hides the Sanctum line. */
    val unfinishedRecallNightId: Long? = null,
    val chimeSlot: Int = 0,
    val nightWindows: Int = 3,
    val whisperTrimDb: Int = 0,
    val armNote: String? = null,
) {
    val canStartSit: Boolean
        get() = activePractice == ActivePracticeType.NONE && primarySequence != null

    val canArmTonight: Boolean
        get() =
            activePractice == ActivePracticeType.NONE &&
                liminalSummary != null &&
                !armingNight &&
                tonightExceptions.none { it.severity == ReadinessSeverity.BLOCKING }
}

@HiltViewModel
class HomeViewModel internal constructor(
    activePracticeCoordinator: ActivePracticeCoordinator,
    private val settingsRepository: SettingsRepository?,
    private val reliabilityChecker: BackgroundReliabilityChecker?,
    sequenceRepository: SequenceRepository?,
    sessionController: SessionController?,
    private val acousticProfileRepository: AcousticProfileRepository?,
    private val liminalController: LiminalController?,
    private val totemAudition: TotemAudition?,
    private val wristLink: WristLink?,
    private val sleepStageSource: SleepStageSource?,
    private val clock: Clock?,
    private val bellPlayer: BellPlayer?,
    private val streamVolumes: StreamVolumes?,
    private val audioRouteMonitor: AudioRouteMonitor?,
    private val powerStatus: PowerStatus?,
    private val haptics: HapticCuePlayer?,
    private val sensory: SensoryArbiter? = null,
    private val zonedDateTimeProvider: () -> ZonedDateTime,
    private val recallDrafts: RecallDraftStore? = null,
    history: NightHistoryRepository? = null,
    private val mic: dev.zen.feature.liminal.data.MicPermission? = null,
) : ViewModel() {
    @Inject
    constructor(
        activePracticeCoordinator: ActivePracticeCoordinator,
        settingsRepository: SettingsRepository,
        reliabilityChecker: BackgroundReliabilityChecker,
        sequenceRepository: SequenceRepository,
        sessionController: SessionController,
        acousticProfileRepository: AcousticProfileRepository,
        liminalController: LiminalController,
        totemAudition: TotemAudition,
        wristLink: WristLink,
        sleepStageSource: SleepStageSource,
        clock: Clock,
        bellPlayer: BellPlayer,
        streamVolumes: StreamVolumes,
        audioRouteMonitor: AudioRouteMonitor,
        powerStatus: PowerStatus,
        haptics: HapticCuePlayer,
        sensory: SensoryArbiter,
        recallDrafts: RecallDraftStore,
        history: NightHistoryRepository,
        mic: dev.zen.feature.liminal.data.MicPermission,
    ) : this(
        activePracticeCoordinator = activePracticeCoordinator,
        settingsRepository = settingsRepository,
        reliabilityChecker = reliabilityChecker,
        sequenceRepository = sequenceRepository,
        sessionController = sessionController,
        acousticProfileRepository = acousticProfileRepository,
        liminalController = liminalController,
        totemAudition = totemAudition,
        wristLink = wristLink,
        sleepStageSource = sleepStageSource,
        clock = clock,
        bellPlayer = bellPlayer,
        streamVolumes = streamVolumes,
        audioRouteMonitor = audioRouteMonitor,
        powerStatus = powerStatus,
        haptics = haptics,
        sensory = sensory,
        zonedDateTimeProvider = { ZonedDateTime.now() },
        recallDrafts = recallDrafts,
        history = history,
        mic = mic,
    )

    /** 11-argument constructor preserved for existing MainAndHomeViewModelTest. */
    constructor(
        activePracticeCoordinator: ActivePracticeCoordinator,
        settingsRepository: SettingsRepository,
        reliabilityChecker: BackgroundReliabilityChecker,
        sequenceRepository: SequenceRepository,
        sessionController: SessionController,
        acousticProfileRepository: AcousticProfileRepository,
        liminalController: LiminalController,
        totemAudition: TotemAudition,
        wristLink: WristLink,
        sleepStageSource: SleepStageSource,
        clock: Clock,
    ) : this(
        activePracticeCoordinator = activePracticeCoordinator,
        settingsRepository = settingsRepository,
        reliabilityChecker = reliabilityChecker,
        sequenceRepository = sequenceRepository,
        sessionController = sessionController,
        acousticProfileRepository = acousticProfileRepository,
        liminalController = liminalController,
        totemAudition = totemAudition,
        wristLink = wristLink,
        sleepStageSource = sleepStageSource,
        clock = clock,
        bellPlayer = null,
        streamVolumes = null,
        audioRouteMonitor = null,
        powerStatus = null,
        haptics = null,
        zonedDateTimeProvider = { ZonedDateTime.now() },
    )

    /** Lightweight constructor for standalone Compose unit tests. */
    constructor(activePracticeCoordinator: ActivePracticeCoordinator) : this(
        activePracticeCoordinator = activePracticeCoordinator,
        settingsRepository = null,
        reliabilityChecker = null,
        sequenceRepository = null,
        sessionController = null,
        acousticProfileRepository = null,
        liminalController = null,
        totemAudition = null,
        wristLink = null,
        sleepStageSource = null,
        clock = null,
        bellPlayer = null,
        streamVolumes = null,
        audioRouteMonitor = null,
        powerStatus = null,
        haptics = null,
        zonedDateTimeProvider = { ZonedDateTime.now() },
    )

    private val reliability = MutableStateFlow<BackgroundReliability?>(null)
    private val watchReachable = MutableStateFlow<Boolean?>(null)
    private val healthAccess = MutableStateFlow(sleepStageSource?.access() ?: HealthAccess.UNAVAILABLE)
    private val previewingTotem = MutableStateFlow(false)
    private val armingNight = MutableStateFlow(false)
    private val armErrorMessage = MutableStateFlow<String?>(null)
    private val whisperTrim = MutableStateFlow(0)
    private val armNote = MutableStateFlow<String?>(null)

    /**
     * Open Sanctum face state (plan 0004 §2.2, U2.1):
     * resolved once on cold/idle entry, then changed only by explicit user selection so a clock tick
     * (e.g., 06:59 → 07:00) never rearranges an open route underneath the practitioner's finger.
     */
    private val selectedFace = MutableStateFlow<SanctumFace?>(null)
    private var latestSettings: ZenSettings = ZenSettings()
    private var latestProfile: AcousticProfile? = null
    private var playJob: Job? = null
    private var monitorJob: Job? = null

    init {
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    latestSettings = settings
                    if (selectedFace.value == null) {
                        val resolved =
                            SanctumFaceResolver.resolve(
                                SanctumEntryContext(
                                    activePractice = activePracticeCoordinator.activePractice.value,
                                    manualFace = settings.sanctumManualFace,
                                    manualFaceExpiresAtEpochMs = settings.sanctumManualFaceExpiresAtEpochMs,
                                    lastFace = settings.sanctumLastFace,
                                    schedule = settings.nightWindowSchedule,
                                    scheduleSuggestionEnabled = settings.autoNightAmber,
                                    now = zonedDateTimeProvider(),
                                ),
                            )
                        selectedFace.value = resolved.face
                    }
                }
            }
        } else {
            selectedFace.value = SanctumFace.SIT
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val tickFlow: Flow<Long> =
        if (clock == null) {
            flowOf(0L)
        } else {
            activePracticeCoordinator.activePractice.flatMapLatest { active ->
                if (active == ActivePracticeType.NONE) {
                    flowOf(0L)
                } else {
                    flow {
                        while (true) {
                            emit(clock.elapsedRealtime())
                            delay(1_000L)
                        }
                    }
                }
            }
        }

    private val sanctumFlow: Flow<ActiveSanctumUi?> =
        combine(
            activePracticeCoordinator.activePractice,
            sessionController?.session ?: flowOf(null),
            liminalController?.night ?: flowOf(null),
            tickFlow,
        ) { activeType, activeSit, activeNight, nowElapsed ->
            when (activeType) {
                ActivePracticeType.SEQUENCE -> {
                    val runtime = activeSit?.runtime?.takeIf { !it.isFinished } ?: return@combine null
                    val totalStages = runtime.plan.stages.size
                    val (stageBadge, stageName, hasWave, progress) =
                        when (val cursor = runtime.cursor) {
                            RuntimeCursor.Preparing ->
                                Quad("PREP", "Preparation", false, 0.05f)

                            is RuntimeCursor.InStage -> {
                                val stage = runtime.plan.stages.getOrNull(cursor.index)
                                val label = stage?.name?.ifBlank { "Stage ${cursor.index + 1}" } ?: "Stage ${cursor.index + 1}"
                                val wave =
                                    when (val spec = stage?.spec) {
                                        is StageSpec.Timed -> spec.wave != null
                                        is StageSpec.Count -> spec.wave != null
                                        else -> false
                                    }
                                val frac = ((cursor.index + 0.5f) / totalStages.coerceAtLeast(1)).coerceIn(0.05f, 1f)
                                Quad("STAGE ${cursor.index + 1} OF $totalStages", label, wave, frac)
                            }

                            RuntimeCursor.Finished, is RuntimeCursor.Tail -> Quad("DONE", "", false, 1f)
                        }
                    val stageActiveMs =
                        if (runtime.cursor is RuntimeCursor.InStage) {
                            val effectiveNow = runtime.pausedAtElapsed ?: nowElapsed
                            (effectiveNow - runtime.cursorStartedElapsed - runtime.cursorPausedMs).coerceAtLeast(0L)
                        } else {
                            0L
                        }
                    val elapsed = (runtime.accumulatedMeditatedMs + stageActiveMs).coerceAtLeast(0L)
                    ActiveSanctumUi(
                        practiceType = ActivePracticeType.SEQUENCE,
                        title = "${runtime.plan.sequenceName.ifBlank { "Sadhana" }} · $stageName",
                        subtitle = if (hasWave) "Pranic Wave active" else "Practice in progress",
                        stageBadge = stageBadge,
                        elapsedMs = elapsed,
                        progress = progress,
                    )
                }

                ActivePracticeType.LIMINAL -> {
                    val runtime = activeNight?.runtime?.takeIf { !it.isFinished } ?: return@combine null
                    val phaseLabel =
                        when (runtime.phase) {
                            NightPhase.CONDITIONING -> "Conditioning"
                            NightPhase.SILENCE_GATE -> "Silence gate"
                            NightPhase.WBTB_WAKE -> "WBTB wake"
                            NightPhase.OBSERVING_RETURN -> "Observing quiet"
                            NightPhase.WBTB_BRIDGE -> "WBTB bridge"
                            NightPhase.REM_WINDOWS -> "Quiet windows"
                            NightPhase.FINISHED -> "Complete"
                        }
                    val bookmarks = runtime.count(NightEventKind.USER_BOOKMARK)
                    val elapsed = (nowElapsed - runtime.startedElapsed).coerceAtLeast(0L)
                    ActiveSanctumUi(
                        practiceType = ActivePracticeType.LIMINAL,
                        title = "Tonight in progress",
                        subtitle = if (bookmarks > 0) "$bookmarks bookmarks saved" else "Night screen armed",
                        stageBadge = phaseLabel,
                        elapsedMs = elapsed,
                        progress = if (runtime.phase == NightPhase.REM_WINDOWS) 0.72f else 0.35f,
                    )
                }

                ActivePracticeType.NONE -> null
            }
        }

    private val profilesFlow: Flow<List<AcousticProfile>> =
        acousticProfileRepository?.observeProfiles() ?: flowOf(emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val nightStreamStepFlow: Flow<StreamStep?> =
        if (streamVolumes == null) {
            flowOf(null)
        } else {
            profilesFlow
                .map { it.firstOrNull()?.audioOutput }
                .distinctUntilChanged()
                .flatMapLatest { output ->
                    output?.let { streamVolumes.observe(it) } ?: flowOf(null)
                }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val sitStreamStepFlow: Flow<StreamStep?> =
        if (streamVolumes == null || settingsRepository == null) {
            flowOf(null)
        } else {
            settingsRepository.settings
                .map { it.audioOutput }
                .distinctUntilChanged()
                .flatMapLatest { output -> streamVolumes.observe(output) }
        }

    private val routeFlow: Flow<AudioRouteInfo> =
        audioRouteMonitor?.observeRoute()?.onStart { emit(audioRouteMonitor.currentRoute()) }
            ?: flowOf(AudioRouteInfo.PHONE_SPEAKER)

    private val powerFlow: Flow<PowerState> =
        powerStatus?.observe() ?: flowOf(PowerState(isCharging = false, batteryPct = -1))

    private data class LiveEnvironment(
        val route: AudioRouteInfo,
        val sitStep: StreamStep?,
        val nightStep: StreamStep?,
        val power: PowerState,
        val reliability: BackgroundReliability?,
    )

    private val environmentFlow: Flow<LiveEnvironment> =
        combine(routeFlow, sitStreamStepFlow, nightStreamStepFlow, powerFlow, reliability) { route, sitStep, nightStep, power, rel ->
            LiveEnvironment(route, sitStep, nightStep, power, rel)
        }

    private val coreDataFlow =
        combine(
            activePracticeCoordinator.activePractice,
            sanctumFlow,
            settingsRepository?.settings ?: flowOf(ZenSettings()),
            sequenceRepository?.observeSequences() ?: flowOf(emptyList()),
            profilesFlow,
        ) { activePractice, sanctum, settings, sequences, profiles ->
            val primary = sequences.firstOrNull()
            val primaryUi =
                primary?.let { seq ->
                    val hasWave =
                        seq.stages.any { st ->
                            when (val spec = st.spec) {
                                is StageSpec.Timed -> spec.wave != null
                                is StageSpec.Count -> spec.wave != null
                                else -> false
                            }
                        }
                    val totalCountBreaths =
                        seq.stages.sumOf { st ->
                            (st.spec as? StageSpec.Count)?.targetCount ?: 0
                        }.takeIf { it > 0 }
                    HubSequenceUi(
                        id = seq.id,
                        name = seq.name,
                        hasAscendingBowls = seq.harmonicProgression,
                        hasPranicWave = hasWave,
                        depthPreviews = seq.depthPreviews(),
                        countTargetBreaths = totalCountBreaths,
                        sequence = seq,
                    )
                }
            val profile = profiles.firstOrNull()
            latestProfile = profile
            CoreSnapshot(
                activePractice = activePractice,
                sanctum = sanctum,
                settings = settings,
                primarySequence = primaryUi,
                practices = sequences,
                profile = profile,
            )
        }

    private val auxiliaryFlow =
        combine(
            selectedFace,
            watchReachable,
            healthAccess,
            previewingTotem,
            combine(armingNight, armErrorMessage, whisperTrim, armNote) { arming, err, trim, note ->
                Quad(arming, err, trim, note)
            },
        ) { face, watch, health, previewing, extra ->
            AuxiliaryState(face, watch, health, previewing, extra.first, extra.second, extra.third, extra.fourth)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val lastNight = history?.observeNights()
        ?.map { it.firstOrNull()?.id }
        ?.distinctUntilChanged()
        ?.flatMapLatest { id -> id?.let(history::observeNight) ?: flowOf(null) }
        ?.map { it?.playback() }
        ?.onStart { emit(null) } ?: flowOf(null)

    private val unfinishedRecall = recallDrafts?.promptNightId ?: flowOf(null)

    val uiState: StateFlow<HomeUiState> =
        combine(coreDataFlow, environmentFlow, auxiliaryFlow, unfinishedRecall, lastNight) { core, env, aux, recallNightId, previous ->
            val exactAlarmsAllowed = env.reliability?.exactAlarmsAllowed ?: true
            val sitMutedLabel =
                when {
                    env.sitStep != null && env.sitStep.max > 0 && env.sitStep.current == 0 ->
                        streamLabel(core.settings.audioOutput)

                    bellPlayer != null && bellPlayer.isOutputStreamMuted(core.settings.audioOutput) ->
                        streamLabel(core.settings.audioOutput)

                    else -> null
                }

            val profile = core.profile
            val nightStreamMutedLabel =
                if (profile != null && env.nightStep != null && env.nightStep.max > 0 && env.nightStep.current == 0) {
                    streamLabel(profile.audioOutput)
                } else {
                    null
                }
            val calibrationMatch =
                if (profile != null) {
                    CalibrationFingerprintMatcher.evaluate(
                        saved = profile.calibration,
                        profile = profile,
                        currentRoute = env.route,
                        currentStreamStep = env.nightStep?.current ?: 0,
                        currentPlacement = effectivePlacement(core.settings.liminalPlacement, profile.calibratedPlacement),
                    )
                } else {
                    CalibrationMatch.UnverifiedLegacy
                }

            val liminalUi =
                profile?.let { p ->
                    val gateMinutes =
                        if (core.settings.liminalSilenceGateMinutes > 0) {
                            core.settings.liminalSilenceGateMinutes
                        } else {
                            LiminalConfig.DEFAULT_SILENCE_GATE.inWholeMinutes.toInt()
                        }
                    HubLiminalUi(
                        profileId = p.id,
                        profileName = p.name,
                        whisperFloorDb = p.whisperFloorDb,
                        cueBoostDb = p.cueBoostDb,
                        cueLevelDb = p.withRunTrim(aux.trim).cueLevelDb,
                        totemSoundId = p.totemSoundId,
                        totemName = BellCatalog.displayName(p.totemSoundId),
                        audioOutput = p.audioOutput,
                        silenceGateMinutes = gateMinutes,
                        wristGateEnabled = core.settings.liminalWristGate,
                        routeLabel = env.route.label,
                        placement = effectivePlacement(core.settings.liminalPlacement, p.calibratedPlacement),
                        calibrationMatch = calibrationMatch,
                        bandRms = p.calibratedBandRms,
                    )
                }

            val sitExceptions =
                ReadinessClassifier.forSit(
                    exactAlarmsAllowed = exactAlarmsAllowed,
                    mutedStreamLabel = sitMutedLabel,
                )
            val tonightExceptions =
                ReadinessClassifier.forTonight(
                    exactAlarmsAllowed = exactAlarmsAllowed,
                    mutedStreamLabel = nightStreamMutedLabel,
                    calibrationMismatchReason = (calibrationMatch as? CalibrationMatch.Mismatch)?.reason,
                    chargingOnBedding = profile?.let {
                        effectivePlacement(core.settings.liminalPlacement, it.calibratedPlacement) == PlacementMode.MATTRESS_PILLOW
                    } == true && env.power.isCharging,
                )

            HomeUiState(
                activePractice = core.activePractice,
                activeSanctum = core.sanctum,
                selectedFace = aux.face ?: SanctumFace.SIT,
                faceResolved = aux.face != null,
                reliability = env.reliability,
                zeroPhotonVeil = core.settings.zeroPhotonVeil,
                nightSafeLatched = core.settings.nightSafeLatched,
                primarySequence = core.primarySequence,
                practices = core.practices,
                liminalSummary = liminalUi,
                nightPlan = profile?.let {
                    quickNightConfig(
                        NightLevel.STANDARD,
                        core.settings,
                        it,
                        wristLink?.transportAvailable == true,
                        micGranted = mic?.granted() == true,
                    )
                },
                captureOnly = core.settings.captureOnly || core.settings.liminalWristCue != "OFF", nightPulses = core.settings.nightPulses, nightConditioning = core.settings.nightConditioning, cutoffMinute = core.settings.cutoffMinute,
                chimeSlot = core.settings.singleChimeSlot.coerceIn(0, 2),
                nightWindows = core.settings.nightWindows.coerceIn(1, 3),
                sitExceptions = sitExceptions,
                tonightExceptions = tonightExceptions,
                watchReachable = aux.watch,
                watchTransportAvailable = wristLink?.transportAvailable ?: true,
                healthAccess = aux.health,
                previewingTotem = aux.previewing,
                armingNight = aux.arming,
                armErrorMessage = aux.armError,
                whisperTrimDb = aux.trim,
                armNote = aux.note,
                unfinishedRecallNightId = recallNightId,
                lastNight = previous,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue =
            HomeUiState(
                activePractice = activePracticeCoordinator.activePractice.value,
                selectedFace = selectedFace.value ?: SanctumFace.SIT,
                faceResolved = selectedFace.value != null,
                watchTransportAvailable = wristLink?.transportAvailable ?: true,
            ),
        )

    fun selectFace(face: SanctumFace) {
        selectedFace.value = face
        armErrorMessage.value = null
        val repo = settingsRepository ?: return
        val now = zonedDateTimeProvider()
        val expiresAt = latestSettings.nightWindowSchedule.nextBoundaryEpochMs(now)
        viewModelScope.launch {
            repo.update { current ->
                current.copy(
                    sanctumManualFace = face,
                    sanctumManualFaceExpiresAtEpochMs = expiresAt,
                    sanctumLastFace = face,
                )
            }
        }
    }

    /**
     * Commits Tonight's night plan directly from Sanctum's 1.5 s hold (plan 0004 §2.1, §6.2).
     * Persists before confirming; failures stay in Night-safe with an explicit explanation.
     */
    fun setWhisperTrim(db: Int) {
        val profile = latestProfile
        val achieved = if (profile == null) {
            0
        } else {
            dev.zen.feature.liminal.domain.AcousticLevels.achievedTrimDb(
                profile.whisperFloorDb,
                profile.cueBoostDb,
                db,
            )
        }
        whisperTrim.value = achieved
        armNote.value = when {
            db < 0 && achieved == 0 -> "This calibration is already at the quiet limit."
            db < achieved -> "The quietest this calibration allows is $achieved dB."
            achieved < 0 -> "Tonight's chime is $achieved dB for this arm only."
            else -> null
        }
    }

    fun clearWhisperTrim() {
        whisperTrim.value = 0
    }

    fun armUnchanged() {
        whisperTrim.value = 0
        armNote.value = "Hold to arm the saved level."
    }

    fun armTonight(level: NightLevel, onArmed: () -> Unit, trimDb: Int = whisperTrim.value) {
        val controller = liminalController ?: return
        val profile = latestProfile ?: return
        if (armingNight.value) return
        if (uiState.value.activePractice != ActivePracticeType.NONE) {
            armErrorMessage.value = "Another practice is already running."
            return
        }
        val reliabilityNow = reliabilityChecker?.check()
        if (reliabilityNow != null) reliability.value = reliabilityNow
        if (reliabilityNow?.exactAlarmsAllowed == false) {
            armErrorMessage.value = "Exact alarms are required to arm tonight."
            return
        }

        val slot = latestSettings.singleChimeSlot.coerceIn(0, 2)
        val trimmed = profile.withRunTrim(trimDb)
        val config = quickNightConfig(
            level,
            latestSettings,
            trimmed,
            wristLink?.transportAvailable == true,
            slot,
            micGranted = mic?.granted() == true,
        )
        val elapsed = clock?.elapsedRealtime()
        val wall = clock?.currentTimeMillis()
        if (elapsed != null && wall != null) {
            LiminalTimeline.scheduleBlocker(config, elapsed, wall)?.let { reason ->
                armErrorMessage.value = reason
                return
            }
        }
        stopTotemPreview()
        armingNight.value = true
        armErrorMessage.value = null
        viewModelScope.launch {
            try {
                when (controller.start(config)) {
                    NightStartResult.STARTED -> {
                        feel(SensoryPriority.USER_STOP) { it.covenantCommit() }
                        onArmed()
                    }

                    NightStartResult.NEEDS_CALIBRATION -> armErrorMessage.value = "Recheck Floor Finder in Night Setup."

                    NightStartResult.BUSY -> {
                        armErrorMessage.value = "Another practice is already running."
                    }

                    NightStartResult.NOT_SCHEDULABLE -> {
                        armErrorMessage.value = "That chime does not fit before the cutoff."
                    }
                }
            } catch (_: Exception) {
                armErrorMessage.value = "Could not save tonight's plan. Nothing was armed."
            } finally {
                armingNight.value = false
                whisperTrim.value = 0
            }
        }
    }

    fun rememberNightLevel(level: NightLevel) {
        if (level == NightLevel.QUIET) return
        val repo = settingsRepository ?: return
        val windows = if (level == NightLevel.ONE) 1 else 3
        viewModelScope.launch { repo.update { it.copy(nightWindows = windows) } }
    }

    fun selectChimeSlot(slot: Int) {
        val repo = settingsRepository ?: return
        val chosen = slot.coerceIn(0, 2)
        viewModelScope.launch { repo.update { it.copy(singleChimeSlot = chosen) } }
    }

    fun detent() {
        sensory?.request(SensoryPriority.PREVIEW, clock?.elapsedRealtime() ?: return, 40L) { it.detent() }
    }

    fun onHoldStart() = feel(SensoryPriority.USER_STOP) { it.covenantRise() }

    fun onHoldCancel() {
        clearWhisperTrim()
        armNote.value = null
        feel(SensoryPriority.USER_STOP) { it.covenantRelease() }
    }

    fun previewCrossingBell(soundId: String) {
        val player = bellPlayer ?: return
        player.launch(BellCue(soundId), BellPlaybackSettings(volumePct = latestSettings.bellVolumePct, output = latestSettings.audioOutput))
    }

    fun playBedPing() {
        val player = bellPlayer ?: return
        player.launch(
            BellCue(dev.zen.core.audio.BellCatalog.CHIME_WOOD),
            BellPlaybackSettings(volumePct = latestSettings.bellVolumePct, output = latestSettings.audioOutput, attenuationDb = -18f),
        )
    }

    fun stopCrossingBell() = bellPlayer?.stop()

    fun setPlacement(mode: PlacementMode) {
        val repo = settingsRepository ?: return
        viewModelScope.launch { repo.update { it.copy(liminalPlacement = mode.name) } }
    }

    fun saveRoomFloor(rmsDbfs: Double) {
        val id = latestProfile?.id ?: return
        val repo = acousticProfileRepository ?: return
        viewModelScope.launch { repo.saveBandRms(id, rmsDbfs.toFloat()) }
    }

    private fun feel(priority: SensoryPriority, effect: (dev.zen.core.audio.HapticCuePlayer) -> Unit) {
        val player = haptics ?: return
        val arbiter = sensory
        val now = clock?.elapsedRealtime() ?: 0L
        if (arbiter == null) effect(player) else arbiter.request(priority, now, 1_600L, effect)
    }

    fun exactAlarmSettings() = reliabilityChecker?.fixIntent(ReliabilityFix.EXACT_ALARMS)

    fun refreshDiagnostics() {
        reliabilityChecker?.let { reliability.value = it.check() }
        sleepStageSource?.let { healthAccess.value = it.access() }
        val link = wristLink ?: return
        viewModelScope.launch {
            watchReachable.value = runCatching { link.reachable() }.getOrDefault(false)
        }
    }

    fun previewTotem() {
        val audition = totemAudition ?: return
        val summary = uiState.value.liminalSummary ?: return
        if (previewingTotem.value) {
            stopTotemPreview()
            return
        }
        if (uiState.value.activePractice != ActivePracticeType.NONE) return
        playJob?.cancel()
        monitorJob?.cancel()
        previewingTotem.value = true
        val job = audition.play(summary.totemSoundId, summary.audioOutput, summary.cueLevelDb, clock?.elapsedRealtime())
        playJob = job
        monitorJob =
            viewModelScope.launch {
                try {
                    job.join()
                } finally {
                    if (playJob === job) {
                        playJob = null
                        previewingTotem.value = false
                    }
                }
            }
    }

    fun stopTotemPreview() {
        playJob?.cancel()
        monitorJob?.cancel()
        playJob = null
        monitorJob = null
        previewingTotem.value = false
    }

    override fun onCleared() {
        stopTotemPreview()
    }

    private fun streamLabel(output: AudioOutput): String = when (output) {
        AudioOutput.ALARM -> "Alarm"
        AudioOutput.MEDIA -> "Media"
    }

    private data class CoreSnapshot(
        val activePractice: ActivePracticeType,
        val sanctum: ActiveSanctumUi?,
        val settings: ZenSettings,
        val primarySequence: HubSequenceUi?,
        val practices: List<MeditationSequence>,
        val profile: AcousticProfile?,
    )

    private data class AuxiliaryState(
        val face: SanctumFace?,
        val watch: Boolean?,
        val health: HealthAccess,
        val previewing: Boolean,
        val arming: Boolean,
        val armError: String?,
        val trim: Int = 0,
        val note: String? = null,
    )
}

internal fun effectivePlacement(saved: String, calibrated: PlacementMode): PlacementMode = PlacementMode.entries.find { it.name == saved } ?: calibrated

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
