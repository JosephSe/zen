package dev.zen.wear

import android.Manifest
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.ambient.AmbientLifecycleObserver
import dev.zen.core.wrist.WristProtocol
import kotlinx.coroutines.launch

/**
 * The `#000000` wrist screen (plan 0003 §5.3): a tap anywhere is an OBE bookmark during a Liminal
 * night or a Kriya bead during a Count stage; the phone decides which and the watch ticks back.
 */
class WristActivity : ComponentActivity() {
    private var ambient by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // In ambient (low-power) mode the screen stays up for the night; it draws nothing, to spare burn-in.
        lifecycle.addObserver(
            AmbientLifecycleObserver(
                this,
                object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                    override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                        ambient = true
                    }

                    override fun onExitAmbient() {
                        ambient = false
                    }
                },
            ),
        )
        setContent {
            val notice by WristRuntime.notice.collectAsStateWithLifecycle()
            val armed by WristRuntime.armed.collectAsStateWithLifecycle()
            var heartRate by remember { mutableStateOf(WristNightService.heartRateAllowed(this)) }
            LifecycleResumeEffect(Unit) {
                heartRate = WristNightService.heartRateAllowed(this@WristActivity)
                WristNightService.restoreIfArmed(this@WristActivity)
                onPauseOrDispose {}
            }
            val askHeartRate = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { heartRate = it }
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
            WristScreen(
                label = status,
                heartRate = heartRate,
                armed = armed,
                ambient = ambient,
                onTap = {
                    val link = WristRuntime.link(this)
                    lifecycleScope.launch { if (!link.send(WristProtocol.TAP)) WristRuntime.onPhoneUnreachable() }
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

/** Dim amber (590 nm) on black: readable in the dark without waking anyone. */
private val Amber = Color(0xFF8A5A00)
private val AmberFaint = Color(0xFF4A3000)

/** Wear Material's side margin on a round face, as a share of its width: a flat margin clips at the corners. */
private const val ROUND_INSET_FRACTION = 0.146f
private val SquareInset = 24.dp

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
) {
    val configuration = LocalConfiguration.current
    val inset = if (configuration.isScreenRound) (configuration.screenWidthDp * ROUND_INSET_FRACTION).dp else SquareInset
    Box(
        modifier =
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("wrist_tap_area")
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onTap)
            .padding(horizontal = inset),
        contentAlignment = Alignment.Center,
    ) {
        if (ambient) return@Box
        Column(
            modifier = Modifier.testTag("wrist_content").fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BasicText(
                text = label ?: stringResource(R.string.tap_anywhere),
                style = TextStyle(color = if (label == null) AmberFaint else Amber, fontSize = 14.sp, textAlign = TextAlign.Center),
                modifier = Modifier.testTag("wrist_label"),
            )
            Spacer(Modifier.height(16.dp))
            BasicText(
                text = stringResource(
                    if (!heartRate) {
                        R.string.allow_heart_rate
                    } else if (armed) {
                        R.string.armed
                    } else {
                        R.string.arm
                    },
                ),
                style = TextStyle(color = Amber, fontSize = 13.sp, textAlign = TextAlign.Center),
                modifier =
                Modifier
                    .testTag("wrist_arm")
                    // Arming is a tap; switching the night's REM gate off takes a hold, so a brushed wrist cannot.
                    .combinedClickable(
                        role = Role.Button,
                        onClick = if (!heartRate) {
                            onAllowHeartRate
                        } else if (armed) {
                            ({})
                        } else {
                            onArm
                        },
                        onLongClickLabel = stringResource(R.string.disarm_action),
                        onLongClick = if (heartRate && armed) onDisarm else null,
                    ).padding(8.dp),
            )
            BasicText(
                text = stringResource(R.string.charge_tip),
                style = TextStyle(color = AmberFaint, fontSize = 10.sp, textAlign = TextAlign.Center),
            )
        }
    }
}
