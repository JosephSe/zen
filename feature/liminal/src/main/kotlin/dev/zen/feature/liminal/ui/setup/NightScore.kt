package dev.zen.feature.liminal.ui.setup

import android.app.NotificationManager
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import java.util.Date

/** Same wall clock, conditioning and window spacing as the armed plan. */
fun projectNight(config: LiminalConfig, now: Long): NightPlanPreview {
    val runtime = LiminalTimeline.start(config, 0, now)
    val starts = runtime.pendingCues.filter {
        (it.kind == CueKind.GHOST || it.kind == CueKind.WAKE) && (it.pulseIndex ?: 0) == 0
    }
    return NightPlanPreview(
        runtime.wallTimeOf(runtime.sleepStartElapsed),
        starts.map { runtime.wallTimeOf(it.atElapsed) },
        runtime.outputs.cutoffWall,
    )
}

@Composable
fun NightScore(config: LiminalConfig, now: Long = System.currentTimeMillis(), onSlot: (Int) -> Unit = {}): Boolean {
    val context = LocalContext.current
    val format = remember(context) { DateFormat.getTimeFormat(context) }
    fun time(at: Long) = format.format(Date(at))
    val plan = remember(config, now) { projectNight(config, now) }
    val quiet = config.contract.captureOnly
    val wake = config.mode == LiminalMode.WBTB_CANWILD
    val audible = plan.cueWalls.filter { it < plan.cutoffWall }
    val filter = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
    val dnd = !quiet && filter != null && filter != NotificationManager.INTERRUPTION_FILTER_ALL
    val ink = MaterialTheme.colorScheme.primary
    val mono = ZenTheme.typographyTokens.labelMono
    Column(
        Modifier.widthIn(max = 420.dp).fillMaxWidth().testTag("setup_preview"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val label = when {
            quiet -> "No scheduled sounds"
            audible.isEmpty() -> "No window before cutoff"
            wake -> "Wake bowl · " + time(audible.first())
            else -> audible.joinToString("  ·  ") { time(it) }
        }
        Text(label, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, color = ink)
        val names = listOf("First", "Middle", "Last")
        val one = config.singleChimeSlot != null
        val slots: List<Pair<Int, Long?>> = if (one) {
            LiminalTimeline.chimeSlots(config, 0L, now).mapIndexed { index, at -> index to at?.let { now + it } }
        } else {
            plan.cueWalls.mapIndexed { index, at -> index to at }
        }
        Column(Modifier.fillMaxWidth().testTag("night_stave"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Arm", style = mono, color = ink)
            slots.forEach { (index, at) ->
                val enabled = one && at != null && at < plan.cutoffWall && !quiet
                val sounded = at != null && at < plan.cutoffWall && !quiet && (!one || config.singleChimeSlot == index)
                val chosen = !one || config.singleChimeSlot == index
                val label = if (at == null) "after cutoff" else time(at)
                Text(
                    "${if (sounded) "●" else "○"}  ${names.getOrElse(index) { "Slot" }}  $label",
                    style = mono,
                    color = if (at == null) ink.copy(alpha = 0.45f) else ink,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        .clickable(enabled = enabled) { onSlot(index) }
                        .semantics { selected = chosen && sounded }
                        .testTag("night_slot_$index"),
                )
            }
            Text("┴  Cutoff  ${time(plan.cutoffWall)}", style = mono, color = ink)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Now · " + time(now), style = mono, modifier = Modifier.weight(1f))
            Text("Cutoff · " + time(plan.cutoffWall), style = mono, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        val note = when {
            quiet -> "Tap the dark screen to save a bookmark."
            audible.isEmpty() -> "First planned sound window at " + time(plan.cueWalls.first()) + ". Move the cutoff later."
            audible.size < plan.cueWalls.size -> "Only ${audible.size} of ${plan.cueWalls.size} windows fit before cutoff."
            wake -> "Tap once when you wake. Return cues follow the awake period."
            else -> "Estimated chime times if you start now"
        }
        Text(note, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        if (dnd) {
            Text(
                "Do Not Disturb is on. Zen skips sounds while it’s active.",
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
    }
    return quiet || audible.isNotEmpty()
}
