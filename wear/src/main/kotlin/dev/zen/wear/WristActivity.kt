package dev.zen.wear

import android.Manifest
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.ambient.AmbientLifecycleObserver
import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputEvent
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.BlindInputReducer
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.wrist.WristHandshake
import dev.zen.core.wrist.WristPracticeInput
import dev.zen.core.wrist.WristProtocol
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * The `#000000` wrist screen (plan 0003 §5.3, updated for plan 0004 §6.6 & U1.1): when stock Data Layer
 * lacks an enforceable Bluetooth-only guarantee, it discloses `Companion link unavailable in strict-offline mode`
 * and directs the practitioner to phone controls without transmitting any payload.
 */
class WristActivity : ComponentActivity() {
    private var ambient by mutableStateOf(false)
    private var baselineJob: Job? = null
    private var pulseJob: Job? = null
    private var exitedAmbientAtElapsed by mutableStateOf(0L)
    private var wakeGuardActive by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // In ambient (low-power) mode the screen stays up for the night; it draws nothing, to spare burn-in.
        lifecycle.addObserver(
            AmbientLifecycleObserver(
                this,
                object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                    override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                        baselineJob?.cancel()
                        pulseJob?.cancel()
                        ambient = true
                        wakeGuardActive = false
                    }

                    override fun onExitAmbient() {
                        ambient = false
                        exitedAmbientAtElapsed = SystemClock.elapsedRealtime()
                        wakeGuardActive = true
                    }
                },
            ),
        )
        setContent {
            val link = remember { WristRuntime.link(this) }
            val linkAvailable = link.transportAvailable
            val notice by WristRuntime.notice.collectAsStateWithLifecycle()
            val armed by WristRuntime.armed.collectAsStateWithLifecycle()
            var heartRate by remember { mutableStateOf(WristNightService.heartRateAllowed(this)) }
            var baselineLabel by remember(armed) { mutableStateOf("Measure awake baseline · 60 s") }
            val requestBackground = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                baselineLabel = if (granted) "Measure awake baseline · 60 s" else "Passive heart rate unavailable"
            }
            LaunchedEffect(ambient, exitedAmbientAtElapsed) {
                if (!ambient && wakeGuardActive) {
                    delay(AMBIENT_WAKE_GUARD_MS)
                    wakeGuardActive = false
                }
            }
            LifecycleResumeEffect(linkAvailable) {
                heartRate = WristNightService.heartRateAllowed(this@WristActivity)
                if (linkAvailable) {
                    WristNightService.restoreIfArmed(this@WristActivity)
                    lifecycleScope.launch {
                        link.send(
                            WristProtocol.HANDSHAKE,
                            WristProtocol.encodeHandshake(
                                WristHandshake(protocolVersion = WristProtocol.PROTOCOL_VERSION),
                            ),
                        )
                    }
                }
                onPauseOrDispose {
                    baselineJob?.cancel()
                    pulseJob?.cancel()
                }
            }
            val askHeartRate = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { heartRate = it }
            var pulseLabel by remember { mutableStateOf("Check pulse · 60 s") }
            var checkingPulse by remember { mutableStateOf(false) }
            fun checkPulse() {
                if (ambient || baselineJob?.isActive == true) return
                if (pulseJob?.isActive == true) {
                    pulseJob?.cancel()
                    return
                }
                pulseJob = lifecycleScope.launch {
                    checkingPulse = true
                    val view = window.decorView
                    val previous = view.keepScreenOn
                    view.keepScreenOn = true
                    try {
                        pulseLabel = ArrivalPulse.measure(this@WristActivity)
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        pulseLabel = "Check pulse · 60 s"
                        throw cancel
                    } catch (_: Exception) {
                        pulseLabel = ArrivalPulse.UNKNOWN
                    } finally {
                        checkingPulse = false
                        view.keepScreenOn = previous
                    }
                }
            }
            val pulsePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                heartRate = it
                if (it) checkPulse() else pulseLabel = ArrivalPulse.UNKNOWN
            }
            // Asked once, when arming: the gate itself runs without it, only the way back from the watch face needs it.
            val askNotifications =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { WristNightService.arm(this, on = true) }
            val unreachableText = stringResource(R.string.phone_unreachable)
            val remainingMs = remember(notice) { notice?.let { (STATUS_VISIBLE_MS - (SystemClock.elapsedRealtime() - it.atElapsed)).coerceAtLeast(0L) } ?: 0L }
            val noticeText =
                when (val current = notice) {
                    is WristRuntime.WristNotice.Tap -> WristFeedback.label(current.result)
                    is WristRuntime.WristNotice.Unreachable -> unreachableText
                    null -> null
                }
            val status = rememberExpiringStatus(key = notice, text = noticeText, visibleMs = remainingMs)
            val capturePending by WristRuntime.pendingTap.collectAsStateWithLifecycle()
            val queue by WatchCaptures.pending.collectAsStateWithLifecycle()
            val handshake by WristRuntime.handshake.collectAsStateWithLifecycle()
            val motor = remember { WristVibes(this) }
            LaunchedEffect(Unit) { WatchCaptures.load(applicationContext) }
            fun capture(tag: PhenomenonTag?) {
                if (!linkAvailable || ambient || wakeGuardActive) return
                if (exitedAmbientAtElapsed != 0L && SystemClock.elapsedRealtime() - exitedAmbientAtElapsed < AMBIENT_WAKE_GUARD_MS) return
                val ack = WristRuntime.handshake.value
                if (ack?.accepted == true && ack.practiceToken != null) {
                    WatchCaptures.send(applicationContext, link, ack, tag)
                } else if (tag == null && WristRuntime.markTapPending()) {
                    lifecycleScope.launch {
                        if (!link.send(WristProtocol.TAP)) WristRuntime.onPhoneUnreachable()
                    }
                }
            }

            WristScreen(
                label = status,
                pulseLabel = if (checkingPulse) "Stop pulse check" else pulseLabel,
                checkingPulse = checkingPulse,
                onPulse = {
                    if (WristNightService.heartRateAllowed(this)) {
                        checkPulse()
                    } else {
                        pulsePermission.launch(WristNightService.heartRatePermission)
                    }
                },
                heartRate = heartRate,
                armed = armed,
                ambient = ambient,
                wakeGuardActive = wakeGuardActive,
                linkAvailable = linkAvailable,
                capturePending = capturePending || queue.isNotEmpty(),
                baselineLabel = baselineLabel,
                onBaseline = {
                    if (!WristNightService.backgroundHeartRateAllowed(this)) {
                        requestBackground.launch(WristNightService.backgroundHeartRatePermission)
                    } else if (baselineJob?.isActive != true && pulseJob?.isActive != true && !ambient) {
                        baselineJob = lifecycleScope.launch {
                            baselineLabel = "Measuring awake baseline"
                            val ok = runCatching { QuietWatch.measureBaseline(this@WristActivity) }.getOrDefault(false)
                            baselineLabel = if (ok) "Awake baseline saved" else "Baseline unavailable · retry"
                        }
                    }
                },
                onTap = { capture(null) },
                onGlyph = { capture(it) },
                glyphsAvailable = handshake?.reason == "SILENT_GLYPHS" && motor.supportsGlyphs(),
                preview = motor::glyph,
                pendingLabels = queue.map { item ->
                    PhenomenonTag.entries.find { it.name == item.tag }?.label ?: item.kind.lowercase().replace('_', ' ')
                },
                onAllowHeartRate = { askHeartRate.launch(WristNightService.heartRatePermission) },
                onArm = {
                    if (WristNightService.notificationsAllowed(this)) {
                        WristNightService.arm(this, on = true)
                    } else {
                        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onDisarm = { WristNightService.arm(this, on = false) },
            )
        }
    }
}

/** Closed Night-safe amber on #000000 (plan 0004 §3.1): B == 0, G <= 0x5A, >= 4.5:1 contrast. */
private val AmberPrimary = Color(0xFFE05A00)
private val AmberAccent = Color(0xFFC85A00)

/** Wear Material's side margin on a round face, as a share of its width: a flat margin clips at the corners. */
private const val ROUND_INSET_FRACTION = 0.146f
private val SquareInset = 24.dp
internal const val AMBIENT_WAKE_GUARD_MS = 350L
internal const val WRIST_CONTROLS_IDLE_MS = 4_000L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WristScreen(
    label: String?,
    heartRate: Boolean,
    armed: Boolean,
    onTap: () -> Unit,
    onAllowHeartRate: () -> Unit,
    onArm: () -> Unit,
    onDisarm: () -> Unit,
    ambient: Boolean = false,
    wakeGuardActive: Boolean = false,
    linkAvailable: Boolean = true,
    capturePending: Boolean = false,
    baselineLabel: String = "",
    onBaseline: () -> Unit = {},
    glyphsAvailable: Boolean = false,
    onGlyph: (PhenomenonTag) -> Unit = {},
    preview: (PhenomenonTag) -> Unit = {},
    pendingLabels: List<String> = emptyList(),
    pulseLabel: String = "",
    checkingPulse: Boolean = false,
    onPulse: () -> Unit = {},
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val manager = context.getSystemService(AccessibilityManager::class.java)
    val prefs = remember { context.getSharedPreferences("glyphs", 0) }
    var learned by remember { mutableStateOf(prefs.getBoolean("enabled", false)) }
    var practice by remember { mutableStateOf(0) }
    val currentTap by rememberUpdatedState(onTap)
    val currentGlyph by rememberUpdatedState(onGlyph)

    val inset = if (configuration.isScreenRound) (configuration.screenWidthDp * ROUND_INSET_FRACTION).dp else SquareInset
    var controlsVisible by remember { mutableStateOf(true) }
    var awaitingReleaseAfterReveal by remember { mutableStateOf(false) }
    var touchingControls by remember { mutableStateOf(false) }
    var controlsFocused by remember { mutableStateOf(false) }
    val tapEnabled = linkAvailable && !ambient && !wakeGuardActive

    LaunchedEffect(controlsVisible, touchingControls, controlsFocused, awaitingReleaseAfterReveal, ambient, linkAvailable, checkingPulse, pulseLabel) {
        if (linkAvailable && !checkingPulse && !ambient && controlsVisible && !touchingControls && !controlsFocused && !awaitingReleaseAfterReveal) {
            delay(WRIST_CONTROLS_IDLE_MS)
            controlsVisible = false
        }
    }

    Box(
        modifier =
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("wrist_tap_area")
            .then(
                if (tapEnabled) {
                    Modifier.semantics {
                        onClick("Bookmark") {
                            onTap()
                            true
                        }
                    }.pointerInput(glyphsAvailable, learned, tapEnabled) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            val interior = if (configuration.isScreenRound) {
                                hypot(down.position.x - size.width / 2f, down.position.y - size.height / 2f) <= minOf(size.width, size.height) / 2f - 12f * density
                            } else {
                                down.position.x in 12f * density..(size.width - 12f * density) &&
                                    down.position.y in 12f * density..(size.height - 12f * density)
                            }
                            val enabled = glyphsAvailable && learned && !controlsVisible && manager?.isTouchExplorationEnabled != true
                            val reducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE, glyphsEnabled = enabled, wrist = true)
                            reducer.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, down.uptimeMillis, interior))
                            var now = down.uptimeMillis
                            try {
                                while (true) {
                                    val deadline = reducer.state.nextDeadlineMs
                                    val event = if (deadline != null && !controlsVisible) {
                                        withTimeoutOrNull((deadline - now).coerceAtLeast(1)) { awaitPointerEvent() }
                                    } else {
                                        awaitPointerEvent()
                                    }
                                    if (event == null) {
                                        reducer.dispatch(BlindInputEvent.Timeout(checkNotNull(deadline)))
                                        awaitingReleaseAfterReveal = true
                                        controlsVisible = true
                                        continue
                                    }
                                    val change = event.changes.singleOrNull() ?: break
                                    if (change.isConsumed || change.id != down.id) break
                                    now = change.uptimeMillis
                                    val x = (change.position.x - down.position.x) / density
                                    val y = (change.position.y - down.position.y) / density
                                    if (change.pressed) {
                                        reducer.dispatch(BlindInputEvent.PointerMove(0, x, y, now))
                                    } else {
                                        val action = reducer.dispatch(BlindInputEvent.PointerUp(0, x, y, now))
                                        if (action == BlindInputAction.NIGHT_BOOKMARK) {
                                            val tag = reducer.releasedTag
                                            if (tag == null) {
                                                currentTap()
                                            } else if (manager?.isTouchExplorationEnabled != true) {
                                                currentGlyph(tag)
                                            }
                                        }
                                        break
                                    }
                                }
                            } finally {
                                awaitingReleaseAfterReveal = false
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ).padding(horizontal = inset),
        contentAlignment = Alignment.Center,
    ) {
        if (ambient) return@Box
        Column(
            modifier =
            Modifier
                .testTag("wrist_content")
                .then(if (controlsVisible && (glyphsAvailable || pendingLabels.isNotEmpty() || pulseLabel.isNotEmpty())) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .fillMaxWidth()
                .onFocusChanged { controlsFocused = it.hasFocus }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touchingControls = true
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                            } while (event.changes.any { it.pressed })
                        } finally {
                            touchingControls = false
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (controlsVisible && pulseLabel.isNotEmpty()) {
                BasicText(
                    pulseLabel,
                    Modifier.clickable(enabled = !awaitingReleaseAfterReveal && !wakeGuardActive, onClick = onPulse).padding(10.dp),
                    style = TextStyle(color = AmberPrimary, fontSize = 14.sp, textAlign = TextAlign.Center),
                )
            }
            if (!linkAvailable) {
                BasicText(
                    text = stringResource(R.string.strict_offline_unavailable),
                    style =
                    TextStyle(
                        color = AmberPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier.testTag("wrist_strict_offline"),
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = stringResource(R.string.strict_offline_use_phone),
                    style = TextStyle(color = AmberAccent, fontSize = 14.sp, textAlign = TextAlign.Center),
                    modifier = Modifier.testTag("wrist_use_phone"),
                )
            } else {
                BasicText(
                    text = label ?: stringResource(R.string.tap_anywhere),
                    style =
                    TextStyle(
                        color = if (label == null) AmberAccent else AmberPrimary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier.testTag("wrist_label"),
                )
                if (capturePending) {
                    BasicText(
                        text = stringResource(R.string.capture_pending_local),
                        style = TextStyle(color = AmberPrimary, fontSize = 14.sp, textAlign = TextAlign.Center),
                        modifier = Modifier.testTag("wrist_capture_pending"),
                    )
                }
                if (controlsVisible) {
                    Spacer(Modifier.height(12.dp))
                    if (glyphsAvailable && !awaitingReleaseAfterReveal) {
                        val tag = PhenomenonTag.entries.getOrNull(practice)
                        val prompt = when {
                            learned -> "Turn off watch glyphs"
                            tag != null -> "Rehearse · ${tag.instruction} · ${tag.label}"
                            else -> "Enable watch glyphs"
                        }
                        BasicText(
                            prompt,
                            Modifier.clickable {
                                if (!learned && tag != null) {
                                    preview(tag)
                                    practice++
                                } else {
                                    learned = !learned
                                    prefs.edit().putBoolean("enabled", learned).apply()
                                    practice = 0
                                }
                            }.padding(8.dp),
                            style = TextStyle(color = AmberPrimary, fontSize = 14.sp, textAlign = TextAlign.Center),
                        )
                    }
                    pendingLabels.forEach {
                        BasicText("Pending · $it", style = TextStyle(color = AmberAccent, fontSize = 13.sp))
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                        Modifier
                            .heightIn(min = 48.dp)
                            .testTag("wrist_arm")
                            // Arming is a tap; switching the night's REM gate off takes a hold, so a brushed wrist cannot.
                            .combinedClickable(
                                enabled = !awaitingReleaseAfterReveal,
                                role = Role.Button,
                                onClick =
                                if (!heartRate) {
                                    onAllowHeartRate
                                } else if (armed) {
                                    ({})
                                } else {
                                    onArm
                                },
                                onLongClickLabel = stringResource(R.string.disarm_action),
                                onLongClick = if (heartRate && armed && !awaitingReleaseAfterReveal) onDisarm else null,
                            ).padding(8.dp),
                    ) {
                        BasicText(
                            text =
                            stringResource(
                                if (!heartRate) {
                                    R.string.allow_heart_rate
                                } else if (armed) {
                                    R.string.armed
                                } else {
                                    R.string.arm
                                },
                            ),
                            style = TextStyle(color = AmberPrimary, fontSize = 14.sp, textAlign = TextAlign.Center),
                        )
                    }
                    if (armed && heartRate && baselineLabel.isNotEmpty()) {
                        BasicText(
                            text = baselineLabel,
                            modifier = Modifier.clickable(enabled = !ambient && !awaitingReleaseAfterReveal, onClick = onBaseline).padding(8.dp),
                            style = TextStyle(color = AmberPrimary, fontSize = 13.sp, textAlign = TextAlign.Center),
                        )
                    }
                    BasicText(
                        text = stringResource(R.string.charge_tip),
                        style = TextStyle(color = AmberAccent, fontSize = 14.sp, textAlign = TextAlign.Center),
                    )
                }
            }
        }
    }
}
