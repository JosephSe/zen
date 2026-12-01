# Plan 0001: Zen App Foundation & Kriya / Meditation Sadhana Timer

| | |
|---|---|
| **Status** | **Approved — Ready for implementation** |
| **Date** | 2026-11-30 |
| **Audience** | An AI coding agent implementing milestones sequentially (`M0` → `M6`) |
| **Scope** | (A) Multi-feature Android 14+ app foundation + shared scheduling/audio cores. (B) Feature 1 (`feature/sequences`): eyes-closed Meditation & Kriya Yoga Sadhana sequencer (`Timed`, `Zero-Look Mala Count`, and `Open Paravastha` stages) |

---

## 0. Instructions for the Implementing Agent

- **All architectural and product decisions in this plan are finalized.** Execute milestones **M0 through M6** strictly in order (§12). See [`docs/plans/README.md`](README.md) for the master milestone checklist.
- Do **not** start a milestone until the previous milestone's acceptance criteria and automated checks pass (`./gradlew spotlessApply testDebugUnitTest lintDebug`).
- Commit after each milestone (or logical sub-task) using Conventional Commits (§13), and check off completed milestones in [`docs/plans/README.md`](README.md).
- If an external library or Android API differs slightly from this text, pick the closest idiomatic equivalent, document the deviation in `docs/plans/0001-deviations.md`, and keep going.

---

## 1. Product & UX Context

Zen is a **personal, offline-only, sideloaded Android app** (`minSdk = 34`, Android 14+) built around two deep contemplative practices:
1. **Initiated Kriya Yoga & Meditation Sadhana** (this plan, `feature/sequences`).
2. **Liminal Out-of-Body Experience (OBE) & REM Sleep Cueing** ([`0002-liminal-obe-rem.md`](0002-liminal-obe-rem.md), `feature/liminal`).

### 1.1 Design Philosophy: Zero-Photon, Zero-Cognition, Eyes-Closed First

Standard meditation timer apps assume the user only runs fixed clock countdowns and looks at the screen to tap buttons. Real Kriya Yoga sadhana breaks those assumptions:
- **Mixed stage mechanics:** Preliminary concentration (e.g., *Hong-Sau*) is **time-based**, *Maha Mudra* (3 reps) and *Kriya Pranayama* (14, 24, 36, 108 breaths) are **count-based** (each breath naturally slows as *prana* internalizes), and *Paravastha* (resting in stillness afterward) is **open-ended** ("sit at least 15 min, then stay in silence as long as stillness holds").
- **Plugged ears during *Jyoti Mudra*:** Thumbs physically seal the ears (tragus) and fingers close the eyes, making quiet room chimes hard to hear unless accompanied by a warm haptic swell felt through the lap or cushion.
- **Dark-adapted eyes:** Looking at confirmation dialogs or glowing gray backgrounds ruins *Pratyahara* (sensory withdrawal) and night vision.

### 1.2 Core Requirements (Must Have in Plan 0001)

- **R1. Sequence CRUD:** Create, edit, rename, duplicate, reorder, and delete sadhana/meditation sequences.
- **R2. Polymorphic Stages (1–50 ordered stages per sequence):** Each stage has an optional name, an end bell, a **Jyoti-Safe haptic swell** option (`earsSealed`), and one of three stage specs:
  - **`Timed`:** Fixed countdown (`5 s` to `4 h`, second precision).
  - **`Count` ("Zero-Look Mala"):** Target count (`1..216`, e.g., `3, 12, 14, 24, 36, 48, 72, 108`), milestone tick interval (default every `12`), and refractory guard (`500 ms..10 s`, default `3 s`). Advances via **touch-anywhere on the black screen** or **hardware Volume Down click**, auto-ringing the transition bell and advancing on the `N`th count without opening eyes.
  - **`OpenHorizon` (*Paravastha* Mode):** Optional minimum sit (`0 s` to `4 h`) + optional soft horizon whisper bell. Once the minimum duration is met, whispers once and counts **up** silently until the user bows out (logging the full duration as `COMPLETED`).
- **R3. Exact Background Timing:** Timed boundaries and horizon whispers **must fire on time with the screen off, phone locked, in Doze, and with the Activity swiped away** (target `±1 s`, never `> 3 s` late).
- **R4. Eyes-Closed Session Controls:**
  - Full-screen touch canvas (single tap = `+1` count in `Count` stages; wakes dim peek in `Timed`/`OpenHorizon` stages).
  - **1.5 s progressive haptic press-and-hold** for **Skip Stage** and **End / Bow Out** — **no visual confirmation dialogs** during an active sit.
  - Pause and Resume with distinct tactile feedback.
- **R5. Ongoing Notification:** Live system chronometer (countdown for `Timed` and pre-horizon `OpenHorizon`, count-up for post-horizon `OpenHorizon`, static `"14 / 24"` text for `Count`), with Pause/Resume and End actions.
- **R6. Gentle Synthesized Audio & Micro-Gain:** Offline-generated bowls, gongs, and chimes (`tools/bellsynth/bellsynth.py`) with independent perceptual volume (`0.1%–100%`), fade envelopes, 1–3 overlapping strikes, and muted-stream detection.
- **R7. Zero-Photon Visuals:** True `#000000` OLED pixel-off veil during active dimming, plus a **590 nm Deep Amber Night Mode** (manual or automatic between 21:00 and 07:00) emitting zero blue/green light.
- **R8. Preparation Countdown & Start Bell:** Optional `5 / 10 / 15 / 30 s` settle-in phase and optional start bell.
- **R9. Session History & Templates:** Record every completed or early-ended sit in `session_log`; seed calm meditation templates plus a customizable **Initiated Kriya Skeleton** on first launch.
- **R10. Strictly Offline:** Zero network libraries, zero analytics, **no `INTERNET` permission**.

---

## 2. Finalized Technical Stack

| Area | Decision | Notes |
|---|---|---|
| Language | Kotlin 2.x (latest stable matching AGP) | K2 compiler; no `!!` in production code |
| Min / Target / Compile SDK | **`minSdk = 34` (Android 14)**, `targetSdk` & `compileSdk` = latest stable installed (`≥ 35`, `36` preferred) | Target owner device: **Google Pixel 9 Pro XL** (Super Actua LTPO `1–120 Hz` OLED, flagship linear haptic actuator). Eliminates all pre-34 legacy branches |
| Build & AGP | Gradle Kotlin DSL, `gradle/libs.versions.toml`, convention plugins in `build-logic/` | **AGP 9.x Trap:** AGP 9+ includes **built-in Kotlin**; do **not** apply legacy `org.jetbrains.kotlin.android` on Android modules with AGP 9+. Use Hilt `≥ 2.59.2` and matching KSP2 |
| UI | Jetpack Compose + Material 3 | Single `MainActivity`, edge-to-edge |
| Architecture | MVVM + unidirectional data flow (`StateFlow` immutable `UiState`) | Session state lives in app-scoped `SessionController`, never inside a `ViewModel` |
| DI | Hilt + KSP | |
| Persistence | Room (`core/database`, single DB, `exportSchema = true`) + Preferences DataStore (`core/datastore`) | Separate DataStore files for backed-up user settings vs. non-backed-up active session snapshot |
| Navigation | Navigation Compose (`2.8+`) with type-safe `@Serializable` routes | Each feature exposes `NavGraphBuilder.<feature>Graph(...)` and `@IntoSet FeatureEntry` |
| Background Timing | **`core/scheduling`**: `AlarmManager.setAlarmClock` + `specialUse` Foreground Service | Shared by `feature/sequences` and future `feature/liminal` |
| Audio & Haptics | **`core/audio`**: `MediaPlayer` per strike (never reused mid-decay) + `Vibrator` waveform envelopes | Default `USAGE_ALARM`, optional `USAGE_MEDIA` |
| Testing | **JUnit 4** (`junit:junit`), `kotlinx-coroutines-test`, Turbine, Truth (or AssertK), Robolectric, Compose UI Test, Room in-memory | Standardize on **JUnit 4** across unit, Robolectric, and Compose tests to avoid JUnit 5/4 runner splits |
| Formatting & Lint | Spotless (ktlint) + Android Lint | Run `./gradlew spotlessApply testDebugUnitTest lintDebug` before every commit |
| Application ID | `dev.zen.app` | |

---

## 3. Multi-Feature Repository Layout

```text
Zen/
├── build-logic/                        # Included Gradle build for convention plugins
│   └── convention/src/main/kotlin/
│       ├── AndroidApplicationConventionPlugin.kt
│       ├── AndroidLibraryConventionPlugin.kt
│       ├── AndroidFeatureConventionPlugin.kt   # library + compose + hilt + navigation
│       ├── AndroidComposeConventionPlugin.kt
│       ├── AndroidHiltConventionPlugin.kt
│       └── AndroidRoomConventionPlugin.kt
├── gradle/libs.versions.toml
├── tools/
│   └── bellsynth/bellsynth.py          # Deterministic offline WAV/OGG generator (Python 3 + numpy)
├── app/                                # ZenApplication, MainActivity, ZenNavHost, Home hub, Settings
├── core/
│   ├── common/                         # Pure/non-UI utilities: Clock, dispatchers, @ApplicationScope, DurationFormatter
│   ├── designsystem/                   # ZenTheme (CalmDark, OledBlack, NightAmber590nm, Dynamic), FeatureEntry, shared UI
│   ├── database/                       # ZenDatabase, entities, DAOs, exported schemas/
│   ├── datastore/                      # SettingsRepository (backed up) + ActiveSessionDataStore (excluded from backup)
│   ├── audio/                          # BellCatalog, BellPlayer, HapticCuePlayer, res/raw/*, SOUNDS.md
│   ├── scheduling/                     # AlarmScheduler, AlarmClockSchedulerImpl, WakeLockScheduler, ReliabilityChecker
│   └── testing/                        # FakeClock, FakeAlarmScheduler, FakeBellPlayer, FakeHapticCuePlayer, MainDispatcherRule
├── feature/
│   └── sequences/                      # Single Gradle module (:feature:sequences), organized by package:
│       └── src/main/kotlin/dev/zen/feature/sequences/
│           ├── data/                   # SequenceRepositoryImpl, Room <-> Domain mappers, TemplateSeeder
│           ├── domain/                 # MeditationSequence, Stage, StageSpec, SessionTimeline (pure Kotlin!)
│           ├── session/                # SessionController, SessionService, BellAlarmReceiver, TimeChangeReceiver
│           └── ui/                     # list/, editor/, session/, summary/, history/
└── docs/
    ├── plans/
    └── adr/
```

> **Important Module Rule:** `data/`, `domain/`, `session/`, and `ui/` inside `feature/sequences` are **Kotlin packages inside one `:feature:sequences` Gradle module**, not separate Gradle modules. Feature modules **must never depend on each other**.

### 3.1 `FeatureEntry` Plug-in Contract (in `core/designsystem`)

Keep `core/common` free of Compose dependencies. Place `FeatureEntry` in `core/designsystem`:

```kotlin
package dev.zen.core.designsystem

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector

interface FeatureEntry {
    val id: String                 // e.g. "sequences", "liminal"
    @get:StringRes val titleRes: Int
    @get:StringRes val subtitleRes: Int
    val icon: ImageVector
    val startRoute: Any            // @Serializable route object
    val order: Int
}
```

---

## 4. UX & Interaction Specification

### 4.1 Visual Palettes & Night Hygiene

Support four `ThemeMode` choices in `ZenTheme`:
1. **`CALM_DARK` (Default daytime/evening):** Deep warm charcoal (`#0D0F0E`), muted sage/ochre accents, gentle contrast, slow `350 ms` cross-fades.
2. **`NIGHT_AMBER` (590 nm monochrome):** Pure `#000000` background with dim amber/red (`#C85A17` primary, `#6E320D` secondary, zero blue and zero green channel values: `B = 0`, `G ≤ 0x5A`). Add an **"Auto Night Amber (21:00–07:00)"** toggle in Settings (default **ON**).
3. **`SYSTEM`** and **`DYNAMIC`** (Material You).
- **Zero-Photon OLED Veil:** During an active session, after `dimAfterSeconds` (default `10 s` in `Timed`/`OpenHorizon`, immediate `2 s` in `Count` mode), fade the entire background to **true `#000000`** and dim only minimal floating numerals (or hide numerals completely if "Pitch-Black Veil" is toggled on), lowering `WindowManager.LayoutParams.screenBrightness` to `0.01f`. Touching the screen restores dim controls for `10 s`.
- **Typography:** Timer numerals always set `fontFeatureSettings = "tnum"` so digits never jitter horizontally. Minimum touch target `48 dp`.

### 4.2 Navigation Map

```text
Home (Feature Hub + Active Session Return Banner + Top-Bar Settings)
 └── Sequences List ──► Sequence Editor ──► (Stage Spec / Bell Picker Bottom Sheets)
        │                     │
        │                     └── Start ─┐
        └── ▶ Start ─────────────────────┴──► Session Screen ──► Summary Screen
                                                    ▲
        Ongoing Notification Tap ───────────────────┘
History (from Sequences List top bar)
Settings (from Home top bar, including Background Reliability Check)
```

### 4.3 Sequences List

- Cards display sequence title, computed duration summary (e.g., `"~35 min + Open"` or `"20 min"`), stage count, `StageStrip` proportional bar (using estimated durations for `Count` stages at `30 s/breath` and `minimumDuration` for `OpenHorizon`), and a prominent **▶ Start** button.
- Card tap opens the **Sequence Editor**. Overflow menu supports **Duplicate**, **Rename**, and **Delete** (with Undo snackbar).
- FAB: **New Sequence** — creates a new in-memory draft inside `SequenceEditorViewModel` with 1 default `5 min` stage; **persists to Room only once the user edits a field or taps Start** (so tapping FAB → Back never litters the list with untitled drafts).

### 4.4 Sequence Editor

- **ViewModel-Owned Buffer (Critical Compose Rule):** Load the sequence from Room **once** on entry into a ViewModel `MutableStateFlow<EditorState>`. Debounce writes (`500 ms`) *out* to Room without re-collecting Room updates back over the active editor buffer (preventing `TextField` cursor resets, lost focus, or interrupted drag gestures).
- **Stage Rows (Drag-Reorderable `LazyColumn` keyed by stable `Stage.uiKey`):**
  - Each row shows index, editable stage name (placeholder `"Stage N"`), **Spec Chip** (`5:00` / `24 breaths` / `15:00 + Open`), **Bell Chip**, and a subtle **Mudra/Haptic icon** if `earsSealed = true`.
  - **Spec Sheet (tap Spec Chip):** Segmented selector for **`Timed`** (H/M/S wheel + quick chips `1, 3, 5, 10, 15, 20, 30 min`), **`Count (Mala)`** (count stepper/presets `3, 12, 14, 24, 36, 48, 72, 108`, milestone tick interval, refractory seconds), or **`Open (Paravastha)`** (minimum sit picker + horizon whisper toggle).
  - **Bell Sheet (tap Bell Chip):** Sound list with `▶` preview, strike count (`1..3`), `vibrate` toggle, and **`earsSealed` ("Jyoti-Safe Haptic Swell — feel transition with ears closed")** toggle.
  - **Last Stage Bell Rule:** On the final stage row, if the stage is `Timed` or `Count`, tapping its Bell Chip edits `sequence.finalBell` directly (kept synced with the sequence-level Final Bell row), leaving the underlying `stage.endBell` intact as `defaultStageBell` in case another stage is later added after it.
  - **Delete Protection:** Disable swipe-to-delete when `stages.size == 1` (a sequence always has `1..50` stages).
- **Sequence Settings Section (Collapsible):**
  - Preparation countdown: `Off / 5 s / 10 s / 15 s / 30 s`.
  - Start bell: `On/Off` + sound/vibrate.
  - Final bell: sound + strikes (default `gong_temple × 3`).

### 4.5 Eyes-Closed Session Screen

- Immersive mode (system bars hidden via `WindowInsetsControllerCompat`, transient swipe reveal).
- **Center Ring & Readout:**
  - `Preparing`: countdown + `"Settle in…"`.
  - `Timed`: inner ring = stage progress, thin outer ring = known sequence progress; remaining `mm:ss` (`h:mm:ss` if `≥ 1 h`).
  - `Count` (*Zero-Look Mala*): ring fills `currentCount / targetCount`; center displays `"14 / 24"` in calm dim type, plus subtle instruction `"Tap anywhere or press Volume Down per breath"`.
  - `OpenHorizon` (*Paravastha*): counts down to `minimumDuration`, then subtly shifts ring to a slow breathing glow and counts **up** (`+04:18 past 15:00 min`).
- **Hardware Key & Touch Handling:**
  - Intercept `KeyEvent.KEYCODE_VOLUME_DOWN` in `MainActivity` / `SessionScreen` **only while a `Count` stage is active and unpaused** (`ACTION_DOWN` with `repeatCount == 0`), routing it to `SessionController.recordCountTap()` so normal volume control works in all other states.
  - Tapping anywhere on the background canvas in a `Count` stage also calls `recordCountTap()`.
- **Popup-Free Tactile Controls:**
  - **Pause / Resume** button: single tap; plays a 2-tick pause haptic or rising resume haptic.
  - **Skip Stage** & **End / Bow Out**: implemented via **`HoldToConfirmButton` (`1.5 s` press-and-hold)** with a circular fill ring and progressive gentle haptic ramp, firing automatically at `100%` hold — **no confirmation alert dialogs**.

---

## 5. Domain, Schema & Pure `SessionTimeline`

### 5.1 Domain Models (`dev.zen.feature.sequences.domain`)

```kotlin
@JvmInline value class SequenceId(val value: Long)
@JvmInline value class StageId(val value: Long)

data class Bell(
    val soundId: String,              // key in BellCatalog, e.g. "bowl_soft"
    val strikes: Int = 1,             // 1..3
    val vibrate: Boolean = false,
    val earsSealed: Boolean = false,  // Jyoti-safe 2s sinusoidal haptic swell before/with bell
)

sealed interface StageSpec {
    data class Timed(val duration: Duration) : StageSpec
    data class Count(
        val targetCount: Int,
        val milestoneEvery: Int = 12,
        val minIntervalMs: Long = 3_000L,
    ) : StageSpec
    data class OpenHorizon(
        val minimumDuration: Duration,
        val horizonBell: Bell? = Bell(soundId = "bowl_soft", strikes = 1),
    ) : StageSpec
}

data class Stage(
    val id: StageId,
    val name: String,                 // blank -> UI displays "Stage N"
    val spec: StageSpec,
    val endBell: Bell,                // ignored on last stage when Timed/Count (uses finalBell)
)

data class MeditationSequence(
    val id: SequenceId,
    val name: String,
    val stages: List<Stage>,
    val prepDuration: Duration,
    val startBell: Bell?,
    val finalBell: Bell,
    val sortOrder: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
)
```

### 5.2 Room Schema (`ZenDatabase` v1 in `core/database`)

Use a shared `@Embedded` `BellColumns(sound: String, strikes: Int, vibrate: Boolean, earsSealed: Boolean)` for `final_bell_`, nullable `BellColumns?` for `start_bell_` and `horizon_bell_`, and `bell_` on `stages`:

- **`sequences` table:**
  - `id INTEGER PRIMARY KEY AUTOINCREMENT`
  - `name TEXT NOT NULL`
  - `prep_seconds INTEGER NOT NULL DEFAULT 0`
  - `start_bell_sound TEXT NULL`, `start_bell_strikes INTEGER NULL`, `start_bell_vibrate INTEGER NULL`, `start_bell_ears_sealed INTEGER NULL`
  - `final_bell_sound TEXT NOT NULL`, `final_bell_strikes INTEGER NOT NULL DEFAULT 3`, `final_bell_vibrate INTEGER NOT NULL DEFAULT 0`, `final_bell_ears_sealed INTEGER NOT NULL DEFAULT 0`
  - `sort_order INTEGER NOT NULL`
  - `created_at INTEGER NOT NULL`, `updated_at INTEGER NOT NULL`
- **`stages` table** (FK `sequence_id -> sequences.id ON DELETE CASCADE`, unique index `(sequence_id, position)`):
  - `id INTEGER PRIMARY KEY AUTOINCREMENT`
  - `sequence_id INTEGER NOT NULL`
  - `position INTEGER NOT NULL` (`0`-based)
  - `name TEXT NOT NULL DEFAULT ''`
  - `spec_type TEXT NOT NULL` (`TIMED | COUNT | OPEN_HORIZON`)
  - `duration_seconds INTEGER NOT NULL DEFAULT 0` (used by `TIMED` `>= 5` and `OPEN_HORIZON` `>= 0`)
  - `target_count INTEGER NOT NULL DEFAULT 0`, `milestone_every INTEGER NOT NULL DEFAULT 12`, `min_interval_ms INTEGER NOT NULL DEFAULT 3000`
  - `horizon_bell_sound TEXT NULL`, `horizon_bell_strikes INTEGER NULL`, `horizon_bell_vibrate INTEGER NULL`, `horizon_bell_ears_sealed INTEGER NULL`
  - `bell_sound TEXT NOT NULL`, `bell_strikes INTEGER NOT NULL DEFAULT 1`, `bell_vibrate INTEGER NOT NULL DEFAULT 0`, `bell_ears_sealed INTEGER NOT NULL DEFAULT 0`
- **`session_log` table** (FK `sequence_id -> sequences.id ON DELETE SET NULL`, index `started_at DESC`):
  - `id INTEGER PRIMARY KEY AUTOINCREMENT`
  - `sequence_id INTEGER NULL`
  - `sequence_name TEXT NOT NULL`
  - `started_at INTEGER NOT NULL`, `ended_at INTEGER NOT NULL` (epoch millis)
  - `planned_seconds INTEGER NOT NULL` (sum of known durations)
  - `meditated_seconds INTEGER NOT NULL` (**exact active stage time — excludes prep, pauses, and skipped portions**)
  - `stages_planned INTEGER NOT NULL`, `stages_completed INTEGER NOT NULL`, `stages_skipped INTEGER NOT NULL DEFAULT 0`
  - `total_breaths_counted INTEGER NOT NULL DEFAULT 0`
  - `outcome TEXT NOT NULL` (`COMPLETED | ENDED_EARLY | INTERRUPTED`)
  - `stages_json TEXT NOT NULL` (serialized snapshot of stage outcomes for future analytics)

**Upsert Stage Stability Rule:** In `@Transaction suspend fun saveSequenceWithStages(...)`, `DELETE FROM stages WHERE sequence_id = :seqId AND id NOT IN (:retainedNonZeroIds)` and `@Upsert` stages so existing non-zero `Stage.id` values never churn on autosave.

### 5.3 Pure `SessionTimeline` (`dev.zen.feature.sequences.domain`)

Zero Android imports; `100%` deterministic via passed `nowElapsed: Long` (`SystemClock.elapsedRealtime()`).

```kotlin
sealed interface RuntimeCursor {
    data object Preparing : RuntimeCursor
    data class InStage(
        val index: Int,
        val currentCount: Int = 0,
        val lastCountTapElapsed: Long? = null,
        val horizonReached: Boolean = false,
    ) : RuntimeCursor
    data object Finished : RuntimeCursor
}

data class SessionRuntime(
    val plan: SessionPlan,
    val cursor: RuntimeCursor,
    val startedWall: Long,
    val cursorStartedElapsed: Long,        // elapsedRealtime when current prep or stage started
    val pausedAtElapsed: Long? = null,
    val cursorPausedMs: Long = 0L,         // paused ms accumulated within current cursor phase
    val accumulatedMeditatedMs: Long = 0L, // exact meditated ms from prior stages (never includes prep/skips)
    val completedStages: Set<Int> = emptySet(),
    val skippedStages: Set<Int> = emptySet(),
    val totalBreathsCounted: Int = 0,
    val transitionSeq: Int = 0,            // monotonic counter -> alarm idempotency key!
)
```

Key `SessionTimeline` invariants:
1. **Exact `meditatedTime(rt, nowElapsed)`:** Equals `rt.accumulatedMeditatedMs + (if (rt.cursor is InStage) activeElapsedInCursor(rt, nowElapsed) else 0L)`. Skipping during `Preparing` transitions to `InStage(0)` with `accumulatedMeditatedMs = 0L` — never negative, never inflated by skipped stage time.
2. **Nullable `ScheduledBoundary.bell: Bell?`:** When `prep > 0` and `startBell == null`, `Preparing` **still produces a `ScheduledBoundary` with `bell = null`** at `prepEndElapsed` so the alarm wakes `SessionService` to transition into Stage 1 and re-anchor the notification chronometer.
3. **Overdue Multi-Stage Catch-Up:** `advanceDueTransitions(rt, nowElapsed)` steps forward through any consecutive elapsed `Preparing` / `Timed` stages (and flips `horizonReached = true` if an `OpenHorizon` minimum passed while asleep), incrementing `transitionSeq` per step and returning **only the latest non-null `Bell`** to play (no burst of queued bells).
4. **Count Taps (`recordTap(rt, nowElapsed)`):** Ignored while paused or if `lastCountTapElapsed != null && nowElapsed - lastCountTapElapsed < minIntervalMs`. Otherwise increments `currentCount` and `totalBreathsCounted`:
   - If `currentCount < targetCount`: returns tactile `TapFeedback.Milestone` (when `milestoneEvery > 0 && currentCount % milestoneEvery == 0`) or `TapFeedback.Bead`, keeping `InStage`.
   - If `currentCount == targetCount`: marks stage completed, accumulates active stage duration into `accumulatedMeditatedMs`, increments `transitionSeq`, and advances to `index + 1` (or `Finished`), returning the transition `Bell`.
5. **Ending an `OpenHorizon` Stage:** If `cursor is InStage` on the final stage with `StageSpec.OpenHorizon` and `horizonReached == true` (or `minimumDuration == ZERO`), user `end()` records outcome **`COMPLETED`** and plays `plan.finalBell`; otherwise `end()` records **`ENDED_EARLY`** without playing `finalBell`.

---

## 6. Background Execution, Alarms & Process Death

### 6.1 Shared `core/scheduling` Module

Extract exact alarm scheduling into `core/scheduling` so `feature/liminal` (Plan 0002) reuses it untouched:

```kotlin
data class ExactAlarmRequest(
    val namespace: String,        // "sequences" or "liminal"
    val token: String,            // session UUID
    val sequenceNumber: Int,      // transitionSeq -> idempotency
    val triggerAtElapsed: Long,
    val showActivityIntent: PendingIntent,
)

interface AlarmScheduler {
    fun schedule(request: ExactAlarmRequest)
    fun cancel(namespace: String)
}
```

- **`AlarmClockSchedulerImpl`:** Converts `triggerAtElapsed` to RTC (`System.currentTimeMillis() + (triggerAtElapsed - clock.elapsedRealtime())`) and calls `AlarmManager.setAlarmClock(AlarmClockInfo(triggerWall, showIntent), operationIntent)` with a per-namespace request code and `FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT`.
- **`WakeLockScheduler` Fallback:** Used only if `alarmManager.canScheduleExactAlarms()` returns `false` (e.g., revoked via `appops`). Holds a partial `WakeLock` and coroutine delay inside the foreground service while surfacing a warning banner.
- **Wall-Clock / Timezone Shift Receiver (`TimeChangeReceiver`):** Registered for `ACTION_TIME_CHANGED` and `ACTION_TIMEZONE_CHANGED`. Recomputes RTC `setAlarmClock` and notification `when` from monotonic `SessionRuntime` whenever the system clock shifts.

### 6.2 Critical Concurrency & ANR Prevention Rules (Do Not Violate)

1. **`BellAlarmReceiver` `< 200 ms` Rule:** `BroadcastReceiver.goAsync()` has a hard **10 s foreground broadcast ANR limit**, whereas 3 strikes of `gong_temple` take **~20 s**.
   - Inside `SessionControllerImpl`'s `Mutex` (`< 50 ms`): verify `token` and `sequenceNumber == rt.transitionSeq`, run `SessionTimeline.advanceDueTransitions()`, schedule the next alarm (or log session completion), persist snapshot, update notification, and return the `Bell?` to play.
   - **Outside the `Mutex`:** launch `BellPlayer.play(bell, settings)` **asynchronously** in `@ApplicationScope` (which acquires its own bounded `zen:bell` partial `WakeLock`), and **immediately call `pendingResult.finish()`** on `goAsync()`.
   - Calling `pause()` or `end()` calls `BellPlayer.stop()` immediately without waiting on audio completion.
2. **`SessionService` "Ringing Out" Tail on `SESSION_END`:** When the final stage finishes, do **not** call `stopSelf()` until `BellPlayer.isPlaying` flows back to `false` (with a hard `25 s` safety cap). This keeps the process at `FOREGROUND_SERVICE` priority (`specialUse`) so Android never freezes or reclaims the process mid-gong.
3. **Safe Restore (`Application.onCreate()`):** Calling `startForegroundService()` from a non-exempt background cold start (e.g., BackupAgent) throws `ForegroundServiceStartNotAllowedException`. In `restoreIfNeeded()`:
   - Check `Settings.Global.BOOT_COUNT` stored inside `ActiveSessionSnapshot`. If `currentBootCount != snapshot.bootCount` (device rebooted) or snapshot is `> 1 h` past planned completion, log `INTERRUPTED` and clear snapshot.
   - Otherwise restore memory state, re-arm `AlarmScheduler`, and wrap `context.startForegroundService(...)` in `try/catch (ForegroundServiceStartNotAllowedException)` (the service will attach cleanly when an Activity starts or the next exact alarm fires).

### 6.3 Manifest Permissions (`minSdk = 34`)

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
<uses-permission android:name="android.permission.USE_EXACT_ALARM" />
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.VIBRATE" />
<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />
```

Declare `<service android:name="...SessionService" android:foregroundServiceType="specialUse" android:exported="false">` with `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="meditation_and_kriya_interval_timer" />`.

### 6.4 Ongoing Notification Rules

- Channel `session_active`: `IMPORTANCE_LOW`, silent, `setShowBadge(false)`, `VISIBILITY_PUBLIC`, `FOREGROUND_SERVICE_IMMEDIATE`.
- Chronometer modes:
  - **Active `Preparing` / `Timed` / pre-horizon `OpenHorizon`:** `setUsesChronometer(true)`, `setChronometerCountDown(true)`, `setWhen(boundaryWallMs)`.
  - **Post-horizon `OpenHorizon` (*Paravastha*):** `setUsesChronometer(true)`, `setChronometerCountDown(false)`, `setWhen(stageStartWallMs)`.
  - **`Count` stage or Paused state:** **`setUsesChronometer(false)`**, `setShowWhen(false)` (Android's `Chronometer` cannot freeze in place when paused — render static formatted text `"Paused · 07:32 left"` or `"14 / 24 breaths"`).

---

## 7. Audio & Haptics (`core/audio`)

### 7.1 `BellPlayerImpl` & `HapticCuePlayerImpl`

- **One `MediaPlayer` per strike (never reuse mid-decay):** Strikes are spaced `2.5 s` apart while bowl/gong tails last `9–15 s`. Spawn 1 `MediaPlayer` per strike (max 3 concurrent) and release each in `OnCompletionListener` / `OnErrorListener`.
- **Single `AudioFocusRequest` per bell event:** Request `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` once before strike 1 and abandon focus only when the **last** active player completes (or `stop()` is called).
- **Micro-Step Perceptual / dB Volume + Envelope Support:** Because the phone may sit `10–25 cm` next to the pillow (where Pixel 9 Pro XL's `STREAM_ALARM` step `1/7` is still ~50 dB), support both standard perceptual UI `%` (`1f..100f` -> `(pct / 100f).pow(2)`) for daytime bells and **decibel attenuation (`attenuationDb: Float` in `-54f..0f` -> `10f.pow(attenuationDb / 20f)`)** for whisper-level bedside cues, plus software raised-cosine fade-in/fade-out coroutines (reused by Ghost Chimes in Plan 0002).
- **Muted System Stream Check:** Expose `fun isOutputStreamMuted(output: AudioOutput): Boolean` (`audioManager.getStreamVolume(stream) == 0`). Show an inline warning banner in Settings and on the Session Start bar if the selected system stream (`STREAM_ALARM` or `STREAM_MUSIC`) is at `0`.
- **In-Call Guard:** If `audioManager.mode != AudioManager.MODE_NORMAL && audioManager.mode != AudioManager.MODE_RINGTONE`, skip audio playback and emit a gentle vibration fallback.
- **Haptic Vocabulary (`VibrationAttributes.USAGE_ALARM`, tuned for Pixel 9 Pro XL linear actuator):**
  - Query `vibrator.areAllPrimitivesSupported(...)` and prefer `VibrationEffect.Composition` primitives where supported, with `VibrationEffect.createWaveform` fallback for emulators/other devices:
  - `beadTick()`: `VibrationEffect.startComposition().addPrimitive(PRIMITIVE_LOW_TICK, 0.55f).compose()` — feels like a subtle wooden *mala* bead click without an audible buzz.
  - `milestoneTick()`: two `PRIMITIVE_LOW_TICK` primitives spaced `70 ms` apart (`0.55f`, `0.80f`).
  - `holdRamp()`: `PRIMITIVE_SLOW_RISE` (`0.6f`) for `HoldToConfirmButton` eyes-closed feedback.
  - `bellPulse()`: gentle `250 ms` pulse when `bell.vibrate == true`.
  - `jyotiSwell()`: `2_000 ms` smooth sinusoidal `createWaveform` amplitude ramp (`20 -> 165 -> 25` across 20 × `100 ms` steps) played right as `bell.earsSealed == true` fires, easily felt through legs, cushion, or mattress while ears are plugged.

### 7.2 Offline Sound Synthesis (`tools/bellsynth/bellsynth.py`)

- Python 3 + `numpy` script generating deterministic `48 kHz` 16-bit mono assets into `core/audio/src/main/res/raw/`.
- **Clean-before-write rule:** Delete any existing `bowl_soft.*`, `bowl_bright.*`, `gong_temple.*`, `chime_wood.*`, `bell_tingsha.*` in `res/raw/` before writing (prefer `.ogg` via `ffmpeg`/`oggenc` if installed, else `.wav` — **never leave both extensions**, which breaks `aapt2` with duplicate resource errors).
- Document synthesis parameters and original-work CC0 status in `core/audio/SOUNDS.md`.

---

## 8. Settings, Backup Isolation & First-Launch Templates

### 8.1 `ZenSettings` (`core/datastore` -> `zen_settings.preferences_pb`)

```kotlin
data class ZenSettings(
    val bellVolumePct: Float = 80f,
    val audioOutput: AudioOutput = AudioOutput.ALARM,
    val vibrateWithBell: Boolean = false,
    val keepScreenOn: Boolean = true,
    val zeroPhotonVeil: Boolean = true,
    val dimAfterSeconds: Int = 10,
    val theme: ThemeMode = ThemeMode.CALM_DARK,
    val autoNightAmber: Boolean = true,           // 21:00..07:00 -> 590nm Night Amber
    val defaultStageBell: String = "bowl_soft",
    val defaultFinalBell: String = "gong_temple",
    val templatesSeeded: Boolean = false,
    val showCompletionNotification: Boolean = true,
)
```

- **Auto-Backup Rule (`data_extraction_rules.xml`):** Include `zen.db` and `zen_settings.preferences_pb`, and **explicitly exclude `active_session.preferences_pb`** so device-to-device restore never imports a stale in-flight session snapshot.

### 8.2 Seeded Templates (Created Once When `templatesSeeded == false`)

1. **Kriya Sadhana (Customizable Skeleton):**
   - Invocation (`Timed 2 min`) → Maha Mudra (`Count 3`, milestone off) → Concentration / Hong-Sau (`Timed 10 min`) → Kriya Pranayama (`Count 24`, milestone `12`, refractory `4 s`) → Jyoti Mudra (`Timed 5 min`, `earsSealed = true`) → Paravastha (`OpenHorizon` min `15 min`, soft `bowl_soft × 1` whisper).
2. **Quick Calm (10 min):** Arrive `2 min` → Breath `6 min` → Return `2 min`.
3. **Classic Sit (20 min):** Settle `5 min` → Focus `10 min` → Open Awareness `5 min` → Paravastha (`OpenHorizon` min `0`, optional linger or change to `Timed 5 min` — keep Classic Sit `5 + 10 + 5` `Timed` for predictability).
4. **Body Scan (25 min):** 5 stages × `5 min` (`bowl_soft × 1`, final `gong_temple × 3`).

---

## 9. Testing Requirements

1. **`SessionTimelineTest` (Pure JVM, ~100% branch coverage):**
   - `Preparing` with `startBell != null` and `startBell == null` (verifies `bell == null` boundary still generated when `prep > 0`).
   - Exact `meditatedTime` across: skipping mid-prep, skipping mid-stage, multiple pauses, `Count` stages, and `OpenHorizon` stages (both before and after `minimumDuration`).
   - Multi-stage overdue catch-up (e.g., clock jumps past 3 `Timed` stages -> plays only latest bell, accumulates all 3 durations).
   - `Count` stage tap refractory filtering, milestone ticks (`12`, `24`), and auto-advance on `targetCount`.
   - `OpenHorizon` `end()` outcome: `ENDED_EARLY` before `minimumDuration`, `COMPLETED` at/after `minimumDuration`.
2. **`SessionControllerImplTest` (JVM + Turbine + Fakes):**
   - Verifies `BellPlayer.play()` is invoked **asynchronously** without blocking `pause()`, `skip()`, or `end()` on the `Mutex`.
   - Duplicate/stale `sequenceNumber` or `token` ignored; `BOOT_COUNT` mismatch logs `INTERRUPTED`; `ForegroundServiceStartNotAllowedException` during background `restoreIfNeeded()` does not crash and still re-arms `AlarmScheduler`.
3. **Room DAO & Upsert Stability Tests (Robolectric):**
   - `start_bell_vibrate` and `ears_sealed` round-trip; `saveSequenceWithStages` preserves existing `StageId`s; `session_log` `ON DELETE SET NULL`.
4. **`SequenceEditorViewModelTest` (JVM + Turbine):**
   - Draft sequence not written until modified; 500 ms autosave does not overwrite active in-memory edits; single-stage delete blocked.
5. **Compose UI Tests:**
   - Editor stage spec switching (`Timed` ↔ `Count` ↔ `OpenHorizon`), Session `Count` tap progression, `HoldToConfirmButton` firing only on full `1.5 s` hold.

---

## 10. Manual Device QA Checklist (Android 14+ Phone)

- [x] `30 s Timed → 5× Count → 30 s OpenHorizon` test sequence: screen-off exact bell on Stage 1, blind screen taps + Volume-Down clicks advance Stage 2 with 6 ms ticks and auto-advance on tap 5, horizon whisper fires at 30 s in Stage 3 and switches notification to count-up.
  - *Pixel 9 Pro XL, 2026-12-01:* passed. The Pixel's vibrator HAL plays the tick as 36–47 ms, not 6 ms (see `0003-deviations.md`).
- [ ] `Jyoti-Safe` toggle (`earsSealed = true`) with phone resting on lap/cushion and ears plugged: 2 s haptic swell clearly felt before bell.
  - Needs a person: not yet checked.
- [ ] Force Doze (`adb shell dumpsys deviceidle force-idle`) & background process kill (`adb shell am kill dev.zen.app`): exact alarm wakes process, restores snapshot, plays bell without 10 s ANR (test with `gong_temple × 3` ~20 s!).
  - *Pixel 9 Pro XL, 2026-12-01:* bell and full `gong_temple × 3` played after a kill, with no ANR or crash (cold start 49 ms after the due time in light Doze; 0.9 s in a second run). Deep `IDLE` could not be held while the phone was on USB (it stopped at `QUICK_DOZE_DELAY`), so the deep-Doze case is still open.
- [x] `HoldToConfirmButton` for Skip & End works cleanly with eyes shut; releasing at `0.8 s` cancels cleanly.
  - *Pixel 9 Pro XL, 2026-12-01:* failed first: with the phone's animations at 0.5× a 0.8 s hold skipped the stage. Fixed (see `0003-deviations.md`). Now Skip released at 0.8 s and 1.2 s cancels, End released at 0.8 s cancels, and End held 1.7 s ends the sit.
- [ ] Zero-Photon `#000000` veil in a pitch-dark room emits zero visible glow on OLED; 590 nm Night Amber shows zero blue/green tint.
  - *Pixel 9 Pro XL, 2026-12-01:* screenshot of the veil is pure `#000000` apart from the dim numerals. Every Night Amber colour has a blue channel of 0. Still to judge by eye in a dark room.

---

## 11. Milestones & Sequential Build Order

Every milestone must pass `./gradlew spotlessApply testDebugUnitTest lintDebug` before committing.

### M0. Repository Scaffolding & Build Logic
1. Gradle wrapper (latest stable), `settings.gradle.kts` declaring `:app`, `:core:common`, `:core:designsystem`, `:core:database`, `:core:datastore`, `:core:audio`, `:core:scheduling`, `:core:testing`, `:feature:sequences`.
2. `gradle/libs.versions.toml` with pinned stable versions (`minSdk = 34`, AGP, Kotlin, Hilt `≥ 2.59.2`, KSP, Room, DataStore, Navigation Compose `2.8+`, Spotless, JUnit 4, Robolectric, Turbine, Truth).
3. `build-logic` convention plugins (respecting AGP built-in Kotlin rules) + Spotless + `lint.xml`.
4. Minimal `:app` launching an empty "Zen" screen.
- **Accept:** `./gradlew assembleDebug testDebugUnitTest lintDebug` succeeds cleanly.

### M1. Core Modules & App Shell
1. `core/common`: `Clock`, dispatchers, `@ApplicationScope`, `DurationFormatter`.
2. `core/designsystem`: `ZenTheme` (`CalmDark`, `NightAmber590nm`, `OledVeil`, `Dynamic`), `FeatureEntry`, `DurationPicker`, `TimerRing`, `StageStrip`, `HoldToConfirmButton`.
3. `core/datastore`: `SettingsRepository` (`zen_settings`) + `ActiveSessionDataStore` (`active_session`) + `data_extraction_rules.xml` backup exclusion.
4. `core/database`: `ZenDatabase` v1 (`sequences`, `stages`, `session_log`), exported schema JSON committed, Robolectric DAO tests.
5. `app`: `ZenApplication`, edge-to-edge `MainActivity`, `ZenNavHost`, Home Hub (`Set<FeatureEntry>`), and Settings screen.
- **Accept:** App launches to Home, Settings persist across restarts, Night Amber theme works, DAO tests pass.

### M2. Sequences Data, Templates & Editor (`feature/sequences`)
1. Domain models (`MeditationSequence`, `Stage`, `StageSpec`, `Bell`), Room mappers, `SequenceRepository` (stable `StageId` upsert), and `TemplateSeeder` (including **Kriya Sadhana** skeleton).
2. Sequences List screen + ViewModel (cards with `StageStrip`, duplicate, rename, delete + undo).
3. Sequence Editor screen + ViewModel (draft-until-edited, ViewModel-owned state buffer with 500 ms write-only autosave, drag reorder, `Timed`/`Count`/`OpenHorizon` spec sheet, Bell & `earsSealed` sheet).
4. Register `SequencesFeatureEntry` into Home Hub.
- **Accept:** Templates seed on first launch; creating/editing/reordering mixed Kriya sequences works without focus jumps; ViewModel & DAO tests pass.

### M3. Synthesized Audio & Haptics (`core/audio`)
1. `tools/bellsynth/bellsynth.py` + generated `res/raw/` assets (`bowl_soft`, `bowl_bright`, `gong_temple`, `chime_wood`, `bell_tingsha`) + `core/audio/SOUNDS.md`.
2. `BellCatalog`, `BellPlayerImpl` (1 `MediaPlayer` per strike, single `AudioFocusRequest` across strikes, `0.1%–100%` perceptual gain + fade coroutines, wake lock, in-call guard, muted-stream detector), and `HapticCuePlayerImpl` (`beadTick`, `milestoneTick`, `bellPulse`, `jyotiSwell`).
3. Wire Bell Picker live preview, Settings volume preview, and muted-stream warning banner.
- **Accept:** All 5 sounds preview cleanly; 3-strike `gong_temple` overlaps full 15 s decays without cutoff; haptic swells & muted-stream warning work.

### M4. Shared Scheduling & Session Engine (`core/scheduling` + `feature/sequences/session`)
1. **Test-first** `SessionTimeline` + exhaustive `SessionTimelineTest` (§9.1).
2. `core/scheduling`: `AlarmClockSchedulerImpl`, `WakeLockScheduler`, `BackgroundReliabilityChecker`, `TimeChangeReceiver`.
3. `SessionControllerImpl` (fast `Mutex`, async `BellPlayer` launch, idempotency via `transitionSeq`, `BOOT_COUNT` check, safe `restoreIfNeeded()`), `SessionService` (`specialUse` FGS + "ringing out" tail + chronometer/count notifications), and `BellAlarmReceiver` (`< 200 ms` `goAsync()`).
4. Runtime notification permission prompt + Settings "Check background reliability" deep-links.
- **Accept:** `SessionTimelineTest`, `SessionControllerImplTest`, and Robolectric `AlarmClockSchedulerTest` pass; background screen-off and `gong_temple × 3` boundaries complete with zero ANR.

### M5. Eyes-Closed Session UI, Summary & History
1. Immersive Session Screen: `Timed`, `Count` (full-screen touch + `KEYCODE_VOLUME_DOWN` capture), and `OpenHorizon` modes; `#000000` Zero-Photon OLED veil; `HoldToConfirmButton` for Skip & End/Bow Out.
2. Summary Screen (`COMPLETED` vs `ENDED_EARLY`, meditated time, breaths counted, Repeat / Done).
3. History Screen (`session_log` reverse-chronological list) + Home "Session in progress — return" banner + notification deep-link.
- **Accept:** Compose UI tests and §10 manual checklist pass.

### M6. Polish, Accessibility & Signed Release Build
1. TalkBack & `200%` font-scale pass (live polite announcements on stage transitions, content descriptions on custom canvas controls).
2. Adaptive vector launcher icon (minimalist *ensō* / *Kutastha* star-ring vector — zero external bitmap assets).
3. R8/ProGuard verification (`assembleRelease` with `@Serializable` routes + Room + Hilt rules) and `local.properties` release signing setup documented in `README.md`.
- **Accept:** `./gradlew assembleRelease testDebugUnitTest lintDebug` passes and signed APK runs a full multi-stage Kriya sit cleanly.

---

## 12. Commit & Code Conventions

- Conventional Commits: `chore(build): ...`, `feat(core-audio): ...`, `feat(sequences): ...`, `test(sequences): ...`, `docs: ...`.
- Pass time durations as `kotlin.time.Duration` or explicitly suffixed `Long` (`...Elapsed`, `...Wall`, `...Ms`).
- Document non-obvious background timing invariants in KDoc and record real-device findings in `docs/adr/0001-session-timing.md` after M5.
