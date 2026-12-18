package dev.zen.app.ui.home

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.app.R
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.DurationFormatter
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.ReadinessAction
import dev.zen.core.common.ReadinessException
import dev.zen.core.common.ReadinessSeverity
import dev.zen.core.common.SanctumFace
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.InstrumentAxis
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeStops
import dev.zen.core.designsystem.component.ScoreItem
import dev.zen.core.designsystem.component.SequenceScore
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.NightAmberColorScheme
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.domain.CalibrationMatch
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.ui.bedside.AcousticHorizonPanel
import dev.zen.feature.liminal.ui.bedside.BedTurnPanel
import dev.zen.feature.liminal.ui.setup.NightScore
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.RunPlan
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SitFit
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.toScoreItems
import dev.zen.feature.sequences.domain.truthfulSummaryLabel
import dev.zen.feature.sequences.ui.rehearse.CrossingRehearsal
import kotlin.time.Duration.Companion.minutes
import dev.zen.core.common.BuildConfig as Trials

@Composable
fun HomeRouteScreen(
    viewModel: HomeViewModel,
    featureEntries: Set<FeatureEntry>,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit = { _, _ -> },
    onOpenSequenceEditor: (SequenceId) -> Unit = {},
    onOpenStudio: () -> Unit = {},
    onOpenJournal: () -> Unit = {},
    onOpenNightSetup: () -> Unit = {},
    onOpenNight: () -> Unit = {},
    onOpenCalibration: (Long) -> Unit = {},
    onReleaseNightSafeLatch: () -> Unit = {},
    onKeepRecall: (Long) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") embeddedInShell: Boolean = false,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val openSystemSettings: (Intent?) -> Unit = { intent ->
        try {
            if (intent == null) onOpenSettings() else context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            onOpenSettings()
        } catch (_: SecurityException) {
            onOpenSettings()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshDiagnostics()
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.stopTotemPreview() }
    }

    SanctumScreen(
        uiState = uiState,
        featureEntries = featureEntries.toList(),
        onFeatureClick = onFeatureClick,
        onSelectFace = viewModel::selectFace,
        onAlarmSettings = { openSystemSettings(viewModel.exactAlarmSettings()) },
        onSoundSettings = { openSystemSettings(Intent(Settings.ACTION_SOUND_SETTINGS)) },
        onReturnToActiveSession = onReturnToActiveSession,
        onOpenSettings = onOpenSettings,
        onStartSequence = onStartSequence,
        onOpenSequenceEditor = onOpenSequenceEditor,
        onOpenStudio = onOpenStudio,
        onOpenJournal = onOpenJournal,
        onOpenNightSetup = onOpenNightSetup,
        onPreviewNight = viewModel::previewTotem,
        onArmTonight = { viewModel.armTonight(it, onArmed = onOpenNight) },
        onDetent = viewModel::detent,
        onChimeSlot = viewModel::selectChimeSlot,
        onNightLevel = viewModel::rememberNightLevel,
        onListenCrossing = viewModel::previewCrossingBell,
        onStopCrossing = viewModel::stopCrossingBell,
        onNightstand = { viewModel.setPlacement(PlacementMode.NIGHTSTAND) },
        onMattress = { viewModel.setPlacement(PlacementMode.MATTRESS_PILLOW) },
        onPing = viewModel::playBedPing,
        onArmUnchanged = viewModel::armUnchanged,
        onSaveRoom = viewModel::saveRoomFloor,
        onWhisperTrim = viewModel::setWhisperTrim,
        onHoldStart = viewModel::onHoldStart,
        onHoldCancel = viewModel::onHoldCancel,
        onOpenCalibration = onOpenCalibration,
        onReleaseNightSafeLatch = onReleaseNightSafeLatch,
        onKeepRecall = onKeepRecall,
        modifier = modifier,
    )
}

/** Standalone entry point preserved for legacy HomeScreen unit tests. */
@Composable
fun HomeScreen(
    featureEntries: List<FeatureEntry>,
    activePractice: ActivePracticeType,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SanctumScreen(
        uiState = HomeUiState(activePractice = activePractice, faceResolved = true),
        legacyEntries = true,
        featureEntries = featureEntries,
        onFeatureClick = onFeatureClick,
        onSelectFace = {},
        onReturnToActiveSession = onReturnToActiveSession,
        onOpenSettings = onOpenSettings,
        onStartSequence = { _, _ -> },
        onOpenSequenceEditor = {},
        onOpenStudio = {},
        onOpenJournal = {},
        onOpenNightSetup = {},
        onArmTonight = {},
        onHoldStart = {},
        onHoldCancel = {},
        onOpenCalibration = {},
        onReleaseNightSafeLatch = {},
        modifier = modifier,
    )
}

@Composable
fun SanctumScreen(
    uiState: HomeUiState,
    featureEntries: List<FeatureEntry>,
    onFeatureClick: (FeatureEntry) -> Unit,
    onSelectFace: (SanctumFace) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit,
    onOpenSequenceEditor: (SequenceId) -> Unit,
    onOpenStudio: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenNightSetup: () -> Unit,
    onArmTonight: (NightLevel) -> Unit,
    onChimeSlot: (Int) -> Unit = {},
    onNightLevel: (NightLevel) -> Unit = {},
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
    onOpenCalibration: (Long) -> Unit,
    onListenCrossing: (String) -> Unit = {},
    onStopCrossing: () -> Unit = {},
    onNightstand: () -> Unit = {},
    onMattress: () -> Unit = {},
    onPing: () -> Unit = {},
    onArmUnchanged: () -> Unit = {},
    onSaveRoom: (Double) -> Unit = {},
    onWhisperTrim: (Int) -> Unit = {},
    onReleaseNightSafeLatch: () -> Unit,
    onKeepRecall: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    legacyEntries: Boolean = false,
    onAlarmSettings: () -> Unit = onOpenSettings,
    onSoundSettings: () -> Unit = onOpenSettings,
    onPreviewNight: () -> Unit = {},
    onDetent: () -> Unit = {},
) {
    val night = uiState.selectedFace == SanctumFace.TONIGHT
    val protected = ZenTheme.lightPolicy != LightPolicy.DAY
    val amber = night || protected
    val scheme = when {
        ZenTheme.lightPolicy == LightPolicy.BLACK -> MaterialTheme.colorScheme

        amber -> NightAmberColorScheme

        ZenTheme.colors.isLight -> MaterialTheme.colorScheme.copy(
            background = Paper,
            surface = Paper,
            onBackground = Ink,
            onSurface = Ink,
            onSurfaceVariant = Color(0xFF63645A),
            primary = Ink,
            onPrimary = Paper,
            outlineVariant = Ink.copy(alpha = .18f),
        )

        else -> MaterialTheme.colorScheme
    }
    var depth by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var level by rememberSaveable(uiState.captureOnly, uiState.nightWindows) {
        mutableStateOf(
            when {
                uiState.captureOnly -> NightLevel.QUIET
                uiState.nightWindows <= 1 -> NightLevel.ONE
                else -> NightLevel.STANDARD
            },
        )
    }
    val sequence = uiState.practices.find { it.id.value == selectedId } ?: uiState.primarySequence?.sequence
    val fitKey = "${sequence?.id?.value ?: 0L}:${depth.name}"
    var fittedRounds by rememberSaveable(fitKey) { mutableStateOf<Int?>(null) }
    var fittedSaved by rememberSaveable(fitKey) { mutableStateOf(0) }
    var fittedUsed by rememberSaveable(fitKey) { mutableStateOf(0L) }
    var fittedSpare by rememberSaveable(fitKey) { mutableStateOf(0L) }
    var fittedStage by rememberSaveable(fitKey) { mutableStateOf(0L) }
    val budget = nightBudget(level, uiState.captureOnly, uiState.nightPulses, uiState.nightConditioning, uiState.nightWindows)
    val exceptions = when {
        !night -> uiState.sitExceptions

        budget.level == NightLevel.QUIET -> uiState.tonightExceptions.filterNot {
            it.action == ReadinessAction.RECALIBRATE_FLOOR || it.action == ReadinessAction.FIX_AUDIO_VOLUME
        }

        else -> uiState.tonightExceptions
    }
    val scroll = key(uiState.selectedFace) { rememberScrollState() }
    val view = LocalView.current
    val light = !amber && ZenTheme.colors.isLight
    DisposableEffect(view, light) {
        val window = (view.context as? androidx.activity.ComponentActivity)?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val previous = bars?.isAppearanceLightStatusBars
        val previousNav = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = light
        bars?.isAppearanceLightNavigationBars = light
        onDispose {
            if (previous != null) bars.isAppearanceLightStatusBars = previous
            if (previousNav != null) bars.isAppearanceLightNavigationBars = previousNav
        }
    }
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize().testTag("sanctum_screen").then(modifier), color = scheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().testTag("sanctum_scroll").verticalScroll(scroll),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (legacyEntries && featureEntries.isNotEmpty()) {
                        HomeHeader(onOpenStudio, onOpenJournal, onOpenSettings)
                        if (uiState.activePractice != ActivePracticeType.NONE) {
                            ActivePracticeReturnRow(uiState.activePractice, uiState.activeSanctum) {
                                onReturnToActiveSession(uiState.activePractice)
                            }
                        }
                        featureEntries.sortedBy { it.order }.forEach { entry ->
                            FeatureEntryRow(entry) { onFeatureClick(entry) }
                        }
                        return@Column
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        HomeHeader(onOpenStudio, onOpenJournal, onOpenSettings)
                        SanctumFaceSelector(
                            selected = uiState.selectedFace,
                            onSelect = onSelectFace,
                            modifier = Modifier.widthIn(max = if (isLargeFontScale()) 340.dp else 234.dp),
                        )
                        uiState.unfinishedRecallNightId?.let { id ->
                            TextButton({ onKeepRecall(id) }, Modifier.testTag("sanctum_keep_recall")) {
                                Text(stringResource(R.string.sanctum_keep_recall))
                            }
                        }
                        if (uiState.activePractice != ActivePracticeType.NONE) {
                            ActivePracticeReturnRow(uiState.activePractice, uiState.activeSanctum) {
                                onReturnToActiveSession(uiState.activePractice)
                            }
                        }
                        Spacer(Modifier.height(26.dp))
                        if (night) {
                            NightTitle(uiState, budget.level == NightLevel.QUIET, onOpenNightSetup)
                        } else {
                            SitTitle(sequence, depth, uiState.practices, { selectedId = it }, onOpenStudio)
                        }
                        if (exceptions.isNotEmpty()) {
                            ReadinessExceptionsBlock(exceptions) { action ->
                                when (action) {
                                    ReadinessAction.RECALIBRATE_FLOOR ->
                                        uiState.liminalSummary?.let { onOpenCalibration(it.profileId) } ?: onOpenNightSetup()

                                    ReadinessAction.REVIEW_TONIGHT -> onOpenNightSetup()

                                    ReadinessAction.FIX_EXACT_ALARMS -> onAlarmSettings()

                                    ReadinessAction.FIX_AUDIO_VOLUME -> onSoundSettings()

                                    ReadinessAction.OPEN_INSTRUMENT -> onOpenSettings()
                                }
                            }
                        }
                        if (night) {
                            NightBody(
                                uiState, budget, {
                                    if (level != it) onDetent()
                                    level = it
                                    onNightLevel(it)
                                }, { slot ->
                                    if (uiState.chimeSlot != slot) {
                                        onDetent()
                                        onChimeSlot(slot)
                                    }
                                }, onOpenNightSetup, onPreviewNight, onOpenCalibration,
                                onNightstand, onMattress, onPing, onSaveRoom, onWhisperTrim, onArmUnchanged,
                            )
                            uiState.lastNight?.let { previous ->
                                TextButton({ onKeepRecall(previous.id) }, Modifier.testTag("night_previous")) {
                                    Text("Last session · ${previous.summary}", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        } else if (sequence != null) {
                            SitBody(
                                sequence,
                                depth,
                                {
                                    if (depth != it) onDetent()
                                    depth = it
                                },
                                uiState.activePractice != ActivePracticeType.NONE,
                                onListenCrossing,
                                onStopCrossing,
                                fittedRounds.takeIf { Trials.FIT },
                                { fittedRounds = it },
                                fittedSaved,
                                { fittedSaved = it },
                                fittedUsed,
                                { fittedUsed = it },
                                fittedSpare,
                                { fittedSpare = it },
                                fittedStage,
                                { fittedStage = it },
                            )
                        }
                        if (protected && uiState.activePractice == ActivePracticeType.NONE) {
                            TextButton(onReleaseNightSafeLatch, Modifier.testTag("sanctum_use_daytime_light")) {
                                Text(stringResource(R.string.settings_use_daytime_light))
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    if (night && uiState.liminalSummary != null) {
                        NightGround(uiState, budget, { onArmTonight(budget.level) }, onHoldStart, onHoldCancel, onOpenNightSetup)
                    } else if (night) {
                        StartPill(stringResource(R.string.sanctum_review_tonight), onOpenNightSetup, Modifier.testTag("sanctum_review_tonight"))
                    } else if (!night && sequence != null) {
                        SitGround(
                            sequence,
                            uiState.canStartSit,
                            fittedRounds.takeIf { Trials.FIT },
                            fittedSaved,
                            fittedUsed,
                            fittedSpare,
                            fittedStage,
                            { onStartSequence(sequence.id, depth) },
                            { onOpenSequenceEditor(sequence.id) },
                        )
                    } else if (!night) {
                        StartPill(stringResource(R.string.sanctum_choose_practice), onOpenStudio, Modifier.testTag("sanctum_choose_practice"))
                    }
                }
            }
        }
    }
}

// Measure text and controls first. The scenery yields its space before controls scroll.
@Composable
private fun PracticeLayout(
    viewport: Int,
    showLandscape: Boolean,
    index: Int,
    amber: Boolean,
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
) {
    val large = isLargeFontScale()
    Layout(
        content = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) { top() }
            if (showLandscape) Landscape(index, amber) else Spacer(Modifier)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) { bottom() }
        },
    ) { children, limits ->
        val header = children[0].measure(limits)
        val actions = children[2].measure(limits)
        val remaining = viewport - header.height - actions.height
        val height = if (!showLandscape || large) 0 else remaining.coerceAtLeast(100.dp.roundToPx())
        val scene = children[1].measure(Constraints.fixed(limits.maxWidth, height))
        layout(limits.maxWidth, header.height + actions.height + height) {
            header.place(0, 0)
            scene.place(0, header.height)
            actions.place(0, header.height + height)
        }
    }
}

@Composable
private fun SitTitle(
    sequence: MeditationSequence?,
    depth: SadhanaDepth,
    practices: List<MeditationSequence>,
    select: (Long) -> Unit,
    studio: () -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (sequence == null) {
        FaceTitle(stringResource(R.string.sanctum_your_practice), studio, "sanctum_sit_empty")
        Subtitle(stringResource(R.string.sanctum_choose_practice_body))
        return
    }
    FaceTitle(
        sequence.name.ifBlank { stringResource(R.string.hub_default_sadhana_name) },
        { if (practices.isEmpty()) studio() else choosing = true },
        "sanctum_pinned_title",
    )
    val summary = remember(sequence, depth) { SadhanaScaler.scale(sequence, depth).truthfulSummaryLabel() }
    Subtitle(summary.replace(" + ", "  ·  "), Modifier.testTag("sanctum_truthful_summary"))
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.sanctum_choose_practice), style = PracticeHeading) },
            text = {
                LazyColumn {
                    items(practices, key = { it.id.value }) { practice ->
                        TextButton(
                            onClick = {
                                select(practice.id.value)
                                choosing = false
                            },
                            modifier = Modifier.fillMaxWidth().testTag("practice_${practice.id.value}"),
                        ) { Text(practice.name.ifBlank { stringResource(R.string.hub_default_sadhana_name) }) }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    choosing = false
                    studio()
                }) { Text(stringResource(R.string.door_studio)) }
            },
        )
    }
}

@Composable
private fun SitBody(
    sequence: MeditationSequence,
    depth: SadhanaDepth,
    change: (SadhanaDepth) -> Unit,
    practiceRunning: Boolean,
    listen: (String) -> Unit,
    stopListen: () -> Unit,
    fitted: Int?,
    onFitted: (Int?) -> Unit,
    savedRounds: Int,
    onSaved: (Int) -> Unit,
    usedMs: Long,
    onUsed: (Long) -> Unit,
    spareMs: Long,
    onSpare: (Long) -> Unit,
    fittedStage: Long,
    onStage: (Long) -> Unit,
) {
    var drawer by rememberSaveable(sequence.id.value) { mutableStateOf<String?>(null) }
    var budgetMin by rememberSaveable(sequence.id.value) { mutableStateOf(12) }
    val note = stringResource(R.string.sanctum_repeat_unchanged)
    val score = remember(sequence, depth, note, fitted, savedRounds, usedMs, spareMs) {
        sequence.toScoreItems(depth, note).map { item ->
            if (item is ScoreItem.Repeat && fitted != null) {
                item.copy(
                    rounds = fitted!!,
                    unchangedNote = "Today · $fitted of $savedRounds · ${usedMs / 60_000} min · ${spareMs / 1000} s spare",
                )
            } else {
                item
            }
        }
    }
    SequenceScore(
        items = score,
        bookend = true,
        canOpen = { if (it is ScoreItem.Repeat) Trials.FIT else Trials.REHEARSE },
        onItemClick = { id ->
            drawer = if (score.find { it.id == id } is ScoreItem.Repeat) "fit" else "rehearse:$id"
        },
        modifier = Modifier.testTag("sanctum_stave"),
    )
    if (Trials.FIT && drawer == "fit") {
        val preview = SitFit.preview(sequence, depth, budgetMin.minutes)
        Column(Modifier.fillMaxWidth().testTag("fit_rounds"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Fit this sit · today only", style = PracticeHeading)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(8, 12, 20).forEach { minutes ->
                    TextButton({ budgetMin = minutes }, Modifier.testTag("fit_budget_$minutes")) {
                        Text(if (budgetMin == minutes) "$minutes min" else "$minutes")
                    }
                }
            }
            Text(
                if (preview == null) {
                    "That budget does not fit one whole round. The saved practice stays as it is."
                } else {
                    "Today · ${preview.rounds} of ${preview.saved} rounds · ${preview.usedMs / 60_000} min · ${preview.spareMs / 1000} s spare"
                },
                modifier = Modifier.testTag("fit_preview"),
            )
            if (preview != null) {
                TextButton({
                    onFitted(preview.rounds)
                    onSaved(preview.saved)
                    onUsed(preview.usedMs)
                    onSpare(preview.spareMs)
                    val stage = sequence.stages.firstOrNull { it.spec is StageSpec.Rounds }
                    if (stage != null) {
                        onStage(stage.id.value)
                        RunPlan.arm(
                            dev.zen.feature.sequences.domain.ApprovedFit(
                                sequence.id.value,
                                stage.id.value,
                                preview.rounds,
                                preview.saved,
                                preview.usedMs,
                                preview.spareMs,
                            ),
                        )
                    }
                    drawer = null
                }, Modifier.testTag("fit_approve")) { Text("Use for this sit") }
            }
            TextButton({
                onFitted(null)
                RunPlan.clear()
                drawer = null
            }) { Text("Leave the saved rounds") }
        }
    }
    val rehearseId = drawer?.removePrefix("rehearse:")?.takeIf { drawer?.startsWith("rehearse:") == true }
    if (Trials.REHEARSE && rehearseId != null) {
        val index = sequence.stages.indexOfFirst { stage ->
            val id = if (stage.id.isNew) "stage-${sequence.stages.indexOf(stage)}" else "stage-${stage.id.value}"
            id == rehearseId
        }
        val from = sequence.stages.getOrNull(index)?.spec
        val to = sequence.stages.getOrNull(index + 1)?.spec
        val bell = sequence.stages.getOrNull(index)?.endBell?.soundId ?: sequence.finalBell.soundId
        if (from != null && to != null) {
            CrossingRehearsal(
                from = from,
                to = to,
                bellId = bell,
                activePractice = practiceRunning,
                onDone = { drawer = null },
                onListen = listen,
                onStopListen = stopListen,
            )
        }
    }
    PracticeStops(
        labels = listOf(R.string.sanctum_depth_short, R.string.sanctum_depth_daily, R.string.sanctum_depth_deep),
        tags = SadhanaDepth.entries.map { "sanctum_depth_${it.name}" },
        selected = depth.ordinal,
    ) { change(SadhanaDepth.entries[it]) }
}

@Composable
private fun SitGround(
    sequence: MeditationSequence,
    enabled: Boolean,
    fittedRounds: Int?,
    fittedSaved: Int,
    fittedUsed: Long,
    fittedSpare: Long,
    fittedStage: Long,
    begin: () -> Unit,
    edit: () -> Unit,
) {
    StartPill(
        stringResource(R.string.sanctum_begin),
        {
            val stage = sequence.stages.firstOrNull { it.id.value == fittedStage && it.spec is StageSpec.Rounds }
            if (fittedRounds != null && stage != null) {
                RunPlan.arm(
                    dev.zen.feature.sequences.domain.ApprovedFit(
                        sequence.id.value,
                        stage.id.value,
                        fittedRounds,
                        fittedSaved,
                        fittedUsed,
                        fittedSpare,
                    ),
                )
            } else {
                RunPlan.clear()
            }
            begin()
        },
        Modifier.fillMaxWidth().testTag("sanctum_begin"),
        enabled,
    )
    TextButton(edit, Modifier.testTag("sanctum_engrave")) { Text(stringResource(R.string.home_edit)) }
}

@Composable
private fun NightTitle(state: HomeUiState, quiet: Boolean, review: () -> Unit) {
    FaceTitle(if (quiet) "Silent night" else stringResource(R.string.home_ghost), review, "sanctum_tonight_face")
    val profile = state.liminalSummary
    if (profile == null) {
        Subtitle(stringResource(R.string.home_setup))
        return
    }
    if (quiet) {
        Subtitle(if (state.captureOnly) "Capture only is saved" else "Capture only for tonight")
        return
    }
    val status = when (profile.calibrationMatch) {
        CalibrationMatch.Matched -> stringResource(R.string.sanctum_tonight_calibrated, profile.totemName, profile.routeLabel)
        CalibrationMatch.UnverifiedLegacy -> stringResource(R.string.sanctum_tonight_unverified, profile.totemName, profile.routeLabel)
        is CalibrationMatch.Mismatch -> stringResource(R.string.sanctum_tonight_mismatch, profile.routeLabel)
    }
    Subtitle(stringResource(R.string.home_passive, status), Modifier.testTag("sanctum_tonight_calibration_status"))
}

@Composable
private fun NightBody(
    state: HomeUiState,
    budget: NightBudget,
    select: (NightLevel) -> Unit,
    onSlot: (Int) -> Unit,
    review: () -> Unit,
    preview: () -> Unit,
    calibrate: (Long) -> Unit,
    nightstand: () -> Unit,
    mattress: () -> Unit,
    ping: () -> Unit,
    saveRoom: (Double) -> Unit,
    trim: (Int) -> Unit,
    armUnchanged: () -> Unit,
) {
    val profile = state.liminalSummary ?: return
    val quiet = budget.level == NightLevel.QUIET
    val one = budget.level == NightLevel.ONE
    val plan = state.nightPlan?.let {
        it.copy(
            contract = it.contract.copy(captureOnly = quiet),
            runBedtimeConditioning = if (one) false else budget.conditioning,
            cueWindowCount = if (one) 1 else state.nightWindows.coerceIn(1, 3),
            ladderPulsesPerWindow = if (one) 1 else budget.pulses.coerceAtLeast(1),
            singleChimeSlot = if (one) dev.zen.feature.liminal.domain.NightPlans.slotForNewNight(state.chimeSlot) else null,
            profile = it.profile.withRunTrim(state.whisperTrimDb),
        )
    }
    var rig by rememberSaveable { mutableStateOf(false) }
    val place = profile.placement.name.lowercase().replace('_', ' ')
    val sounds = scheduledSounds(plan, quiet, one, budget)
    TextButton({ rig = !rig }, Modifier.testTag("tonight_rig"), shape = RoundedCornerShape(12.dp)) {
        Text("${if (quiet) "Quiet" else "Passive"} · $place · ${profile.totemName} · ${dev.zen.feature.liminal.domain.SoundBudget.sentence(sounds)}")
    }
    if (rig) {
        Column(Modifier.fillMaxWidth().testTag("tonight_rig_drawer"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(review, Modifier.testTag("sanctum_review_tonight")) { Text("Protocol and placement") }
            TextButton(nightstand, Modifier.testTag("rig_nightstand")) { Text("Nightstand") }
            TextButton(mattress, Modifier.testTag("rig_mattress")) { Text("Mattress") }
            if (Trials.BED_TURN) BedTurnPanel(onNightstand = nightstand, onMattress = mattress, onPing = ping)
            val band = dev.zen.core.common.AcousticHorizon.bandHz(dev.zen.core.audio.BellCatalog.fundamentalHz(profile.totemSoundId))
            val choices = listOf(-3, -6).mapNotNull { requested ->
                val achieved = dev.zen.feature.liminal.domain.AcousticLevels.achievedTrimDb(
                    profile.whisperFloorDb,
                    profile.cueBoostDb,
                    requested,
                )
                if (achieved == 0) null else requested to "Whisper trim $achieved dB"
            }
            if (Trials.HORIZON) {
                AcousticHorizonPanel(
                    calibratedDb = profile.bandRms?.toDouble(),
                    lowHz = band.first,
                    highHz = band.second,
                    trimChoices = choices,
                    onSave = saveRoom,
                    onTrim = trim,
                    onArmUnchanged = armUnchanged,
                    onRecalibrate = { calibrate(profile.profileId) },
                )
            }
        }
    }
    if (plan != null) NightScore(plan, onSlot = onSlot)
    if (!quiet && profile.calibrationMatch == CalibrationMatch.Matched && !state.captureOnly) {
        TextButton(
            preview,
            enabled = state.activePractice == ActivePracticeType.NONE,
            modifier = Modifier.testTag("night_listen"),
        ) {
            Text(if (state.previewingTotem) "Stop sound check" else "Hear tonight’s chime")
        }
    }
    state.armNote?.let { Text(it, Modifier.testTag("tonight_arm_note")) }
    if (!quiet && !state.captureOnly) {
        val cutoff = "%02d:%02d".format(state.cutoffMinute / 60, state.cutoffMinute % 60)
        val sounds = scheduledSounds(plan, quiet, one, budget)
        Subtitle(
            androidx.compose.ui.res.pluralStringResource(R.plurals.home_budget, sounds, sounds, cutoff),
            Modifier.testTag("night_budget"),
        )
    }
    if (!state.captureOnly) {
        PracticeStops(
            labels = listOf(R.string.home_quiet, R.string.home_one, R.string.home_standard),
            tags = NightLevel.entries.map { "night_${it.name}" },
            selected = budget.level.ordinal,
        ) { select(NightLevel.entries[it]) }
    } else {
        Text("Quiet is on. No chimes are scheduled.", Modifier.testTag("night_budget"))
    }
}

private fun scheduledSounds(plan: dev.zen.feature.liminal.domain.LiminalConfig?, quiet: Boolean, one: Boolean, budget: NightBudget): Int = when {
    quiet -> 0
    plan != null -> dev.zen.feature.liminal.domain.SoundBudget.maximum(plan)
    one -> 1
    else -> budget.windows * budget.pulses + if (budget.conditioning) dev.zen.feature.liminal.domain.LiminalTimeline.CONDITIONING_OFFSETS_MS.size else 0
}

@Composable
private fun NightGround(
    state: HomeUiState,
    budget: NightBudget,
    arm: () -> Unit,
    hold: () -> Unit,
    cancel: () -> Unit,
    review: () -> Unit,
) {
    val quiet = budget.level == NightLevel.QUIET
    val profile = state.liminalSummary ?: return
    val one = budget.level == NightLevel.ONE
    val plan = state.nightPlan?.copy(
        contract = state.nightPlan.contract.copy(captureOnly = quiet),
        runBedtimeConditioning = if (one) false else budget.conditioning,
        cueWindowCount = if (one) 1 else state.nightWindows.coerceIn(1, 3),
        ladderPulsesPerWindow = if (one) 1 else budget.pulses.coerceAtLeast(1),
        singleChimeSlot = if (one) dev.zen.feature.liminal.domain.NightPlans.slotForNewNight(state.chimeSlot) else null,
    )
    val fits = plan?.let { nightScoreFits(it) } ?: true
    val matched = profile.calibrationMatch == CalibrationMatch.Matched
    val blocker = state.tonightExceptions.firstOrNull { it.severity == ReadinessSeverity.BLOCKING }
    state.armErrorMessage?.let { Text(it, Modifier.testTag("sanctum_arm_error"), color = MaterialTheme.colorScheme.error) }
    if (state.captureOnly || blocker != null || !fits) {
        StartPill(
            when {
                state.captureOnly -> "Set up chimes"
                !fits -> "That chime does not fit"
                else -> "Fix tonight"
            },
            review,
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp).testTag(if (state.captureOnly) "night_enable_sound" else "sanctum_fix_tonight"),
        )
    }
    HoldToConfirmButton(
        shape = RoundedCornerShape(50),
        label = stringResource(R.string.sanctum_hold_to_arm),
        onConfirm = arm,
        enabled = state.canArmTonight && (quiet || matched) && fits && blocker == null,
        onHoldStart = hold,
        onHoldCancel = cancel,
        containerColor = MaterialTheme.colorScheme.onBackground,
        contentColor = MaterialTheme.colorScheme.background,
        progressColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp).testTag("sanctum_arm_tonight"),
    )
}

private fun nightScoreFits(config: dev.zen.feature.liminal.domain.LiminalConfig): Boolean {
    if (config.contract.captureOnly) return true
    val plan = dev.zen.feature.liminal.ui.setup.projectNight(config, System.currentTimeMillis())
    return plan.cueWalls.any { it < plan.cutoffWall }
}

@Composable
private fun ReadinessExceptionsBlock(
    exceptions: List<ReadinessException>,
    onAction: (ReadinessAction) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("sanctum_readiness_exception"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InstrumentAxis()
        exceptions.forEach { ex ->
            val actionLabel =
                when (ex.action) {
                    ReadinessAction.RECALIBRATE_FLOOR -> stringResource(R.string.sanctum_recalibrate_action)
                    ReadinessAction.REVIEW_TONIGHT -> stringResource(R.string.sanctum_review_tonight)
                    ReadinessAction.FIX_AUDIO_VOLUME -> stringResource(R.string.home_sound_settings)
                    ReadinessAction.OPEN_INSTRUMENT -> stringResource(R.string.settings_title)
                    ReadinessAction.FIX_EXACT_ALARMS -> stringResource(R.string.settings_reliability_exact_alarms)
                }
            val textColor =
                if (ex.severity == ReadinessSeverity.BLOCKING) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = ex.message,
                    style = ZenTheme.typographyTokens.secondaryReadable,
                    color = textColor,
                )
                TextButton(
                    onClick = { onAction(ex.action) },
                    modifier = Modifier.align(Alignment.End).zenMinTouchTarget().testTag("readiness_fix_${ex.id}"),
                ) {
                    Text(
                        text = actionLabel,
                        style = ZenTheme.typographyTokens.instrumentLabel,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        InstrumentAxis()
    }
}

@Composable
private fun ActivePracticeReturnRow(
    activePractice: ActivePracticeType,
    sanctum: ActiveSanctumUi?,
    onReturn: () -> Unit,
) {
    val fallbackTitle =
        stringResource(
            when (activePractice) {
                ActivePracticeType.SEQUENCE -> R.string.home_active_banner_sequence
                ActivePracticeType.LIMINAL -> R.string.home_active_banner_liminal
                ActivePracticeType.NONE -> R.string.home_active_banner_sequence
            },
        )
    InstrumentCard(
        onClick = onReturn,
        borderColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.zenMinTouchTarget().testTag("active_practice_banner"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = sanctum?.title ?: fallbackTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = sanctum?.subtitle ?: stringResource(R.string.sanctum_return_active),
                    style = ZenTheme.typographyTokens.secondaryReadable,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (sanctum != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = DurationFormatter.formatCountUp(sanctum.elapsedMs),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun FeatureEntryRow(
    entry: FeatureEntry,
    onClick: () -> Unit,
) {
    InstrumentCard(
        onClick = onClick,
        modifier = Modifier.zenMinTouchTarget().testTag("feature_card_${entry.id}"),
    ) {
        Text(
            text = stringResource(entry.titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(entry.subtitleRes),
            style = ZenTheme.typographyTokens.secondaryReadable,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
