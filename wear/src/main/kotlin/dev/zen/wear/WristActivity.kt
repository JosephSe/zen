package dev.zen.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.zen.core.wrist.WristProtocol
import kotlinx.coroutines.launch

/**
 * The `#000000` wrist screen (plan 0003 §5.3): a tap anywhere is an OBE bookmark during a Liminal
 * night or a Kriya bead during a Count stage; the phone decides which and the watch ticks back.
 */
class WristActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val lastTap by WristRuntime.lastTap.collectAsStateWithLifecycle()
            val armed by WristRuntime.armed.collectAsStateWithLifecycle()
            var heartRate by remember { mutableStateOf(WristNightService.heartRateAllowed(this)) }
            var unreachable by remember { mutableStateOf(false) }
            LifecycleResumeEffect(Unit) {
                heartRate = WristNightService.heartRateAllowed(this@WristActivity)
                WristNightService.restoreIfArmed(this@WristActivity)
                onPauseOrDispose {}
            }
            val askHeartRate = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { heartRate = it }
            WristScreen(
                label = if (unreachable) stringResource(R.string.phone_unreachable) else WristFeedback.label(lastTap),
                heartRate = heartRate,
                armed = armed,
                onTap = {
                    val link = WristRuntime.link(this)
                    lifecycleScope.launch { unreachable = !link.send(WristProtocol.TAP) }
                },
                onAllowHeartRate = { askHeartRate.launch(WristNightService.heartRatePermission) },
                onArm = { WristNightService.arm(this, on = !armed) },
            )
        }
    }
}

/** Dim amber (590 nm) on black: readable in the dark without waking anyone. */
private val Amber = Color(0xFF8A5A00)
private val AmberFaint = Color(0xFF4A3000)

@Composable
fun WristScreen(
    label: String?,
    heartRate: Boolean,
    armed: Boolean,
    onTap: () -> Unit,
    onAllowHeartRate: () -> Unit,
    onArm: () -> Unit,
) {
    Box(
        modifier =
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BasicText(
                text = label ?: stringResource(R.string.tap_anywhere),
                style = TextStyle(color = if (label == null) AmberFaint else Amber, fontSize = 14.sp, textAlign = TextAlign.Center),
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
                    .clickable(role = Role.Button, onClick = if (heartRate) onArm else onAllowHeartRate)
                    .padding(8.dp),
            )
            BasicText(
                text = stringResource(R.string.charge_tip),
                style = TextStyle(color = AmberFaint, fontSize = 10.sp, textAlign = TextAlign.Center),
            )
        }
    }
}
