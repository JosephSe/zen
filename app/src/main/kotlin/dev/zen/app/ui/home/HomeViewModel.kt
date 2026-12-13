package dev.zen.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.Clock
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.scheduling.BackgroundReliability
import dev.zen.core.scheduling.BackgroundReliabilityChecker
import dev.zen.core.wrist.WristLink
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.sequences.data.SequenceRepository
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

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
)

data class HubLiminalUi(
    val profileId: Long,
    val profileName: String,
    val whisperFloorDb: Float,
    val cueLevelDb: Float,
    val totemSoundId: String,
    val totemName: String,
    val audioOutput: AudioOutput,
    val silenceGateMinutes: Int,
    val wristGateEnabled: Boolean,
)

data class HomeUiState(
    val activePractice: ActivePracticeType = ActivePracticeType.NONE,
    val activeSanctum: ActiveSanctumUi? = null,
    val reliability: BackgroundReliability? = null,
    val zeroPhotonVeil: Boolean = true,
    val primarySequence: HubSequenceUi? = null,
    val liminalSummary: HubLiminalUi? = null,
    val watchReachable: Boolean? = null,
    val watchTransportAvailable: Boolean = true,
    val healthAccess: HealthAccess = HealthAccess.UNAVAILABLE,
    val previewingTotem: Boolean = false,
)

@HiltViewModel
class HomeViewModel private constructor(
    activePracticeCoordinator: ActivePracticeCoordinator,
    settingsRepository: SettingsRepository?,
    private val reliabilityChecker: BackgroundReliabilityChecker?,
    sequenceRepository: SequenceRepository?,
    sessionController: SessionController?,
    acousticProfileRepository: AcousticProfileRepository?,
    liminalController: LiminalController?,
    private val totemAudition: TotemAudition?,
    private val wristLink: WristLink?,
    private val sleepStageSource: SleepStageSource?,
    private val clock: Clock?,
    @Suppress("UNUSED_PARAMETER") marker: Int,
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
        marker = 0,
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
        marker = 1,
    )

    private val reliability = MutableStateFlow<BackgroundReliability?>(null)
    private val watchReachable = MutableStateFlow<Boolean?>(null)
    private val healthAccess = MutableStateFlow(sleepStageSource?.access() ?: HealthAccess.UNAVAILABLE)
    private val previewingTotem = MutableStateFlow(false)
    private var playJob: Job? = null
    private var monitorJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val tickFlow: Flow<Long> =
        if (clock == null) {
            flowOf(0L)
        } else {
            // The elapsed clock only shows while a practice runs; an idle Hub does not wake every second.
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

                            RuntimeCursor.Finished -> Quad("DONE", "", false, 1f)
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
                        subtitle = if (hasWave) "Pranic Wave active · Exact alarms armed" else "Exact alarms armed · Eyes-closed ready",
                        stageBadge = stageBadge,
                        elapsedMs = elapsed,
                        progress = progress,
                    )
                }

                ActivePracticeType.LIMINAL -> {
                    val runtime = activeNight?.runtime?.takeIf { !it.isFinished } ?: return@combine null
                    val phaseLabel =
                        when (runtime.phase) {
                            NightPhase.CONDITIONING -> "CONDITIONING"
                            NightPhase.SILENCE_GATE -> "SILENCE GATE"
                            NightPhase.WBTB_WAKE -> "WBTB WAKE"
                            NightPhase.WBTB_BRIDGE -> "WBTB BRIDGE"
                            NightPhase.REM_WINDOWS -> "REM WINDOWS"
                            NightPhase.FINISHED -> "COMPLETE"
                        }
                    val bookmarks = runtime.count(NightEventKind.USER_BOOKMARK)
                    val elapsed = (nowElapsed - runtime.startedElapsed).coerceAtLeast(0L)
                    ActiveSanctumUi(
                        practiceType = ActivePracticeType.LIMINAL,
                        title = "Liminal Night Chamber",
                        subtitle = if (bookmarks > 0) "$bookmarks phenomenon bookmarks logged" else "590 nm veil armed · Blind 1-tap ready",
                        stageBadge = phaseLabel,
                        elapsedMs = elapsed,
                        progress = if (runtime.phase == NightPhase.REM_WINDOWS) 0.72f else 0.35f,
                    )
                }

                ActivePracticeType.NONE -> null
            }
        }

    private val coreDataFlow =
        combine(
            activePracticeCoordinator.activePractice,
            sanctumFlow,
            settingsRepository?.settings ?: flowOf(ZenSettings()),
            sequenceRepository?.observeSequences() ?: flowOf(emptyList()),
            acousticProfileRepository?.observeProfiles() ?: flowOf(emptyList()),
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
                    )
                }

            val profile = profiles.firstOrNull()
            val liminalUi =
                profile?.let { p ->
                    val gateMinutes =
                        if (settings.liminalSilenceGateMinutes > 0) {
                            settings.liminalSilenceGateMinutes
                        } else {
                            LiminalConfig.DEFAULT_SILENCE_GATE.inWholeMinutes.toInt()
                        }
                    HubLiminalUi(
                        profileId = p.id,
                        profileName = p.name,
                        whisperFloorDb = p.whisperFloorDb,
                        cueLevelDb = p.cueLevelDb,
                        totemSoundId = p.totemSoundId,
                        totemName = BellCatalog.displayName(p.totemSoundId),
                        audioOutput = p.audioOutput,
                        silenceGateMinutes = gateMinutes,
                        wristGateEnabled = settings.liminalWristGate,
                    )
                }

            HomeUiState(
                activePractice = activePractice,
                activeSanctum = sanctum,
                zeroPhotonVeil = settings.zeroPhotonVeil,
                primarySequence = primaryUi,
                liminalSummary = liminalUi,
                watchTransportAvailable = wristLink?.transportAvailable ?: true,
            )
        }

    val uiState: StateFlow<HomeUiState> =
        combine(
            coreDataFlow,
            reliability,
            watchReachable,
            healthAccess,
            previewingTotem,
        ) { base, rel, watch, health, previewing ->
            base.copy(
                reliability = rel,
                watchReachable = watch,
                healthAccess = health,
                previewingTotem = previewing,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue =
            HomeUiState(
                activePractice = activePracticeCoordinator.activePractice.value,
                watchTransportAvailable = wristLink?.transportAvailable ?: true,
            ),
        )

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
        // Never cut across a running sit's or night's bells.
        if (uiState.value.activePractice != ActivePracticeType.NONE) return
        playJob?.cancel()
        monitorJob?.cancel()
        previewingTotem.value = true
        val job = audition.play(summary.totemSoundId, summary.audioOutput, summary.cueLevelDb)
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

    /** Ends only this screen's own preview; a sit's or night's bells are not ours to stop. */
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
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
