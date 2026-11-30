# Plan 0001: Zen app foundation and Meditation Interval Timer

| | |
|---|---|
| **Status** | Draft, waiting for review |
| **Date** | 2026-11-30 |
| **Audience** | An AI coding agent (implementer) and an AI or human reviewer |
| **Scope** | (A) Set up a multi-feature Android app. (B) Build the first feature: a sequenced meditation interval timer with gentle bells |

---

## 0. How to use this document

- **Reviewer:** check the decisions marked **[DECISION]** and the questions in §14. Raise any disagreement *before* implementation starts.
- **Implementer:** work through the milestones in §12 in order. Each milestone has acceptance criteria. Don't start a milestone until the previous one's criteria pass. Commit after each task, using the message format in §13.
- If the plan conflicts with reality (an API changed, a library is deprecated), choose the closest equivalent, record the deviation in `docs/plans/0001-deviations.md`, and continue.

---

## 1. Product context

Zen is a **personal Android app**. It will be sideloaded onto the owner's own phone and won't be published on the Play Store, at least at first. The owner plans to add **several more features later**, so this first piece of work has two jobs:

1. Lay down a foundation where new features plug in cleanly as self-contained modules.
2. Ship the first feature, the **Meditation Interval Timer** (working name: *Sequences*).

### 1.1 Feature summary

The user builds a **sequence** of timed **stages**, for example:

| # | Stage name | Duration |
|---|-----------------|---------|
| 1 | Settle / breath | 5 min |
| 2 | Body scan | 10 min |
| 3 | Open awareness | 15 min |

The user presses **Start**, closes their eyes, and puts the phone down. **When each stage ends, a gentle gong or singing-bowl sound plays**, so they know to move to the next stage without looking at the screen. A distinct closing bell marks the end of the whole sequence.

### 1.2 Core requirements (must have)

- R1. Create, edit, rename, duplicate, reorder, and delete sequences.
- R2. Each sequence holds 1–50 ordered stages. Each stage has a name (optional), a duration (5 s to 4 h, with second precision), and a bell.
- R3. Start a session from a sequence. Bells ring at **every stage boundary** and at the **end**.
- R4. **Bells must fire on time with the screen off, the phone locked, in Doze, and with the app swiped away.** This is the most important technical requirement. Target accuracy is ±1 s, and the bell must never be more than 3 s late.
- R5. Pause, resume, skip to the next stage, and end the session early.
- R6. An ongoing notification shows the current stage and the time left, with Pause/Resume and End actions.
- R7. Bells sound gentle: a soft attack and a long natural decay, never harsh. The user can set the bell volume separately from the system media volume.
- R8. Optional **start bell** and **preparation countdown** (for example, 10 s to get settled before stage 1 begins).
- R9. Everything works fully offline. No accounts, no network permission.

### 1.3 Should have (in this plan, but after the core)

- S1. Several bundled bell sounds (§7.2) with a preview button.
- S2. Strike count per bell (1–3 strikes, spaced about 2.5 s apart). For example, 1 strike between stages and 3 strikes at the end, so the user can tell which kind of bell it is without looking.
- S3. Optional short vibration with the bell, for silent environments.
- S4. **Session history log**: each completed or ended session is recorded. There is only a minimal list UI for now, but the data model prepares for a future stats or streaks feature.
- S5. Built-in template sequences, created on first launch.
- S6. A "keep screen on" option during a session, with a dimmed, low-brightness, mostly black UI.

### 1.4 Out of scope (later features or plans)

- Interval bells *inside* a stage (for example, a soft chime every 5 minutes). The data model leaves room for this; see §5.4.
- User-imported custom bell audio (SAF picker). The design leaves room for it.
- Guided voice instructions, background ambience, stats or streaks dashboards, home-screen widgets, Wear OS, cloud backup.

---

## 2. Technical decisions

| Area | Choice | Notes |
|---|---|---|
| Language | Kotlin (latest stable 2.x) | K2 compiler |
| UI | Jetpack Compose + Material 3 | Single activity |
| Min / target SDK | **minSdk 29 (Android 10)**, target and compile SDK = latest stable (≥ 36) | **[DECISION]** It's a personal app, so a high minSdk keeps the code simpler. See §14 Q1. |
| Architecture | MVVM + unidirectional data flow, `StateFlow` UI state | ViewModels expose an immutable `UiState` and take `Intent`/event calls |
| DI | Hilt | KSP |
| Persistence | Room (sequences, stages, session log) + Preferences DataStore (settings, active-session snapshot) | |
| Navigation | Navigation Compose with **type-safe `@Serializable` routes** | Each feature module exposes a `NavGraphBuilder.xxxGraph()` extension |
| Async | Coroutines + Flow | |
| Background timing | **Foreground service + exact alarms (`AlarmManager.setAlarmClock`)** | See §6, the core of the feature |
| Audio | `MediaPlayer` per bell strike, `AudioAttributes` usage configurable (default `USAGE_ALARM`) | See §7 |
| Build | Gradle Kotlin DSL, version catalog (`gradle/libs.versions.toml`), convention plugins in `build-logic/` | Pin exact versions in the catalog. Use the latest stable releases when scaffolding. |
| Testing | JUnit5 (or JUnit4 if Robolectric needs it), Turbine, Truth/AssertK, Robolectric, Compose UI test, Room in-memory | |
| Static analysis | Android Lint (warnings as errors on new code), ktlint or Spotless, detekt (optional) | |
| Package / applicationId | `dev.zen.app` | **[DECISION]** Placeholder. See §14 Q2. |

**Don't add:** network libraries, analytics, crash reporting SDKs, Firebase, or ads. There is no `INTERNET` permission.

---

## 3. Project structure (built for more features)

```
Zen/
├── build-logic/                  # Gradle convention plugins
│   └── convention/
│       └── src/main/kotlin/
│           ├── AndroidApplicationConventionPlugin.kt
│           ├── AndroidLibraryConventionPlugin.kt
│           ├── AndroidFeatureConventionPlugin.kt   # library + compose + hilt + core deps
│           ├── AndroidComposeConventionPlugin.kt
│           ├── AndroidHiltConventionPlugin.kt
│           └── AndroidRoomConventionPlugin.kt
├── gradle/libs.versions.toml
├── app/                          # Shell: MainActivity, NavHost, Home hub, DI entry, Application class
├── core/
│   ├── common/                   # Clock abstraction, dispatchers, Result types, duration formatting
│   ├── designsystem/             # Theme (calm palette, typography), shared components (DurationPicker, BigTimerRing, etc.)
│   ├── database/                 # Room DB, DAOs, entities, migrations (single DB shared by all features)
│   ├── datastore/                # Preferences DataStore wrappers
│   ├── audio/                    # BellPlayer, sound catalog, audio focus, vibration
│   └── testing/                  # Fakes (FakeClock, FakeAlarmScheduler, FakeBellPlayer), test rules
├── feature/
│   └── sequences/                # The meditation interval timer feature (this plan)
│       ├── data/                 # Repository impl, mappers
│       ├── domain/               # Models, SessionTimeline (pure Kotlin), use cases
│       ├── session/              # SessionService, AlarmScheduler, receivers, SessionController
│       └── ui/                   # list/, editor/, session/, summary/, history/
└── docs/
    ├── plans/
    └── adr/                      # Architecture decision records (optional, short)
```

### 3.1 Feature plug-in contract

To add a future feature, someone should only need to:

1. Create `feature/<name>` with the `zen.android.feature` convention plugin.
2. Expose a `FeatureEntry` (below) and a `NavGraphBuilder.<name>Graph(navController)` extension.
3. Register it in `app` with one line in a Hilt `@IntoSet` module, plus one line in the NavHost.

```kotlin
// core/common (or core/navigation if it grows)
interface FeatureEntry {
    val id: String                 // "sequences"
    val title: Int                 // @StringRes
    val description: Int           // @StringRes
    val icon: ImageVector
    val startRoute: Any            // @Serializable route object
    val order: Int
}
```

- `app` builds the **Home hub** (a grid or list of feature cards) from `Set<FeatureEntry>` injected by Hilt.
- Feature modules **must not depend on each other**. Shared needs go into `core/*`.
- One Room database lives in `core/database`. Each feature owns its entities and DAOs, which sit in their own package inside `core/database` (simplest), **or** **[DECISION]** in the feature module, with the DB assembled in `app`. **Choice: put them in `core/database`, grouped by package (`dev.zen.core.database.sequences`)**, because Room needs all entities at compile time in a single `@Database`, and splitting them across modules adds friction with little gain for a personal app.

---

## 4. UX specification

### 4.1 Visual language

- Calm and minimal, **dark-first** (people often meditate in dim light). Use a deep, warm near-black background, a muted accent (sage or ochre), and large light typography for the timer.
- Support dynamic color as a setting, but default to the custom calm palette.
- No bright flashes or busy animation. Transitions are slow fades (300–500 ms).
- Accessibility: every control has a content description. Minimum touch target is 48 dp. Text scales with the system font size. Timer text uses `fontFeatureSettings = "tnum"` so the digits don't jitter.

### 4.2 Screens and navigation

```
Home (feature hub)
 └── Sequences list ──► Sequence editor ──► (bell picker sheet)
        │                    │
        │                    └── Start ─┐
        └── Start (play icon) ──────────┴──► Session screen ──► Summary
                                                      ▲
        Ongoing notification tap ─────────────────────┘
Settings (from Home top bar)
History (from Sequences list overflow menu)
```

#### Home

- Top app bar: "Zen", with a settings icon.
- Cards built from `FeatureEntry`. Today there is one: **Meditation Sequences**.
- If a session is active, show a persistent "Session in progress – return" banner at the top.

#### Sequences list

- Each card shows the name, total duration ("30 min"), stage count, and a mini visual of the stages (proportional horizontal segments). The card has a large **▶ Start** button.
- Tap the card to open the editor. Long-press or use the overflow menu for Duplicate, Delete (with an undo snackbar), and Rename.
- FAB: **New sequence**.
- Empty state: a short explanation and a button that creates the templates.

#### Sequence editor

- Name field at the top.
- Summary row: total duration, number of stages.
- Reorderable list of stage rows (drag handle). Each row shows its index, name, duration chip, and bell chip.
  - Tap the duration chip to open the **DurationPicker** bottom sheet: hour, minute, and second wheels or steppers. Include quick chips: 1, 3, 5, 10, 15, 20, 30 min.
  - Tap the bell chip to open the **Bell picker** sheet: a list of bundled sounds with ▶ preview, a strike count stepper (1–3), and a vibration toggle.
  - Swipe to delete, with undo.
- "+ Add stage" at the bottom. A new stage copies the previous stage's duration and bell, and gets the default name "Stage N".
- Sequence-level settings section (collapsible):
  - Preparation countdown: Off / 5 / 10 / 15 / 30 s.
  - Start bell: on/off + sound.
  - Final bell: sound + strikes (default: same sound, 3 strikes).
- Changes autosave with a 500 ms debounce, so there is no Save button. Validation: at least 1 stage, and each duration ≥ 5 s. Invalid state disables Start and shows inline errors.
- Bottom bar: **Start session**.

#### Session screen

- Full-screen and immersive (system bars hidden, with a swipe to reveal them).
- Large circular progress ring for the **current stage**. A thin outer ring shows **overall** progress.
- In the center: remaining time for the stage (`mm:ss`, or `h:mm:ss` when ≥ 1 h). Below it, the stage name and "Stage 2 of 3".
- Smaller "Next: Open awareness · 15 min" line.
- Controls (large, low contrast): Pause/Resume, Skip stage (asks for confirmation if more than 10 s remain), End (asks for confirmation).
- Preparation phase: the ring counts down the prep time with the label "Settle in…".
- If "keep screen on" is enabled: `FLAG_KEEP_SCREEN_ON`, and after 15 s of no touch the UI dims to near-black, showing only a dim timer. Touch to restore.
- Rotation and configuration changes must not affect the session, because the state lives in the service or controller, not the ViewModel.
- The UI reads state only from `SessionController.state`. It never runs its own timer as a source of truth. It ticks a display clock (a 250 ms `LaunchedEffect` loop or `withFrameNanos`) and computes remaining time from the timeline (§5.3).

#### Summary

- "Session complete" (or "Session ended early"), total time meditated, and stages completed (✓ or partial).
- Buttons: Done (back to the list) and Repeat.
- A session is written to the history log at this point (it's actually written by the controller on completion; see §6.6).

#### History (minimal)

- A reverse-chronological list showing date and time, sequence name, actual duration, and completed or ended early. That's all; a stats feature comes later.

#### Settings

- Bell volume (0–100 %, as a slider with a preview button). It scales the player volume and doesn't change the system volume.
- Audio output: **Alarm stream (recommended, plays even when media is muted)** / Media stream.
- Vibrate with bell (global default).
- Keep screen on during sessions.
- Theme: Calm dark (default) / System / Dynamic color.
- "Check background reliability" row: shows whether exact alarms are allowed, notifications are allowed, and battery optimization is unrestricted. Tapping a failing check deep-links to the right system settings page (§6.7).

---

## 5. Domain and data model

### 5.1 Domain models (pure Kotlin, in `feature/sequences/domain`)

```kotlin
@JvmInline value class SequenceId(val value: Long)
@JvmInline value class StageId(val value: Long)

data class Bell(
    val soundId: String,          // key into BellCatalog, e.g. "bowl_soft"
    val strikes: Int = 1,         // 1..3
    val vibrate: Boolean = false,
)

data class Stage(
    val id: StageId,
    val name: String,             // may be blank → UI shows "Stage N"
    val duration: kotlin.time.Duration,
    val endBell: Bell,            // bell played when THIS stage ends (except the last stage, which uses the sequence finalBell)
)

data class MeditationSequence(
    val id: SequenceId,
    val name: String,
    val stages: List<Stage>,      // ordered
    val prepDuration: Duration,   // 0 = off
    val startBell: Bell?,         // null = no start bell
    val finalBell: Bell,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val totalDuration: Duration get() = stages.fold(Duration.ZERO) { acc, s -> acc + s.duration }
}
```

**[DECISION] Bell semantics:** a stage's `endBell` rings at the transition *out of* that stage. The final stage's own `endBell` is ignored, and `finalBell` rings instead. This lets the bell for "moving into stage 3" be chosen on stage 2. In the UI, the bell chip on each stage row is labeled "Bell at end". On the last stage row, the chip shows the final bell.

### 5.2 Room schema (`core/database`, package `...database.sequences`)

```
sequences
  id              INTEGER PK autoincrement
  name            TEXT NOT NULL
  prep_seconds    INTEGER NOT NULL DEFAULT 0
  start_bell_sound TEXT NULL
  start_bell_strikes INTEGER NOT NULL DEFAULT 1
  final_bell_sound TEXT NOT NULL
  final_bell_strikes INTEGER NOT NULL DEFAULT 3
  final_bell_vibrate INTEGER NOT NULL DEFAULT 0
  sort_order      INTEGER NOT NULL          -- list ordering
  created_at      INTEGER NOT NULL          -- epoch millis
  updated_at      INTEGER NOT NULL

stages
  id              INTEGER PK autoincrement
  sequence_id     INTEGER NOT NULL FK → sequences.id ON DELETE CASCADE, indexed
  position        INTEGER NOT NULL          -- 0-based, unique per sequence (index (sequence_id, position))
  name            TEXT NOT NULL DEFAULT ''
  duration_seconds INTEGER NOT NULL CHECK (duration_seconds >= 5)
  bell_sound      TEXT NOT NULL
  bell_strikes    INTEGER NOT NULL DEFAULT 1
  bell_vibrate    INTEGER NOT NULL DEFAULT 0

session_log
  id              INTEGER PK autoincrement
  sequence_id     INTEGER NULL FK → sequences.id ON DELETE SET NULL
  sequence_name   TEXT NOT NULL             -- snapshot, survives sequence deletion/rename
  started_at      INTEGER NOT NULL          -- epoch millis (wall clock, for display)
  ended_at        INTEGER NOT NULL
  planned_seconds INTEGER NOT NULL
  meditated_seconds INTEGER NOT NULL        -- excludes paused time and prep
  stages_planned  INTEGER NOT NULL
  stages_completed INTEGER NOT NULL
  outcome         TEXT NOT NULL             -- COMPLETED | ENDED_EARLY | INTERRUPTED
  stages_json     TEXT NOT NULL             -- snapshot of stage names+durations for future stats
```

- Start at `version = 1` and turn on `exportSchema = true`, with schemas committed under `core/database/schemas/`. Every later change needs a migration and a migration test.
- Reordering stages rewrites the `position` values in one transaction (`@Transaction` DAO method `replaceStages(sequenceId, stages)`). The simplest correct approach: delete all stages for the sequence and insert the list again, inside the transaction.
- DAOs return `Flow` for observation and `suspend` functions for writes.

### 5.3 `SessionTimeline`: the pure timing core

This is the most important class to get right and test thoroughly. It's pure Kotlin with no Android imports.

```kotlin
/** Immutable plan of a session, derived from a MeditationSequence at start time (snapshot!). */
data class SessionPlan(
    val sequenceId: SequenceId,
    val sequenceName: String,
    val prep: Duration,
    val startBell: Bell?,
    val stages: List<PlannedStage>,   // name, duration, bellAtEnd (last one = finalBell)
)

/** Mutable-by-copy runtime state. All times in elapsedRealtime millis (monotonic, survives sleep). */
data class SessionRuntime(
    val plan: SessionPlan,
    val startedElapsed: Long,         // elapsedRealtime when Start pressed
    val startedWall: Long,            // System.currentTimeMillis() for logging only
    val pausedAtElapsed: Long?,       // non-null while paused
    val totalPausedMs: Long,          // accumulated paused duration
    val skipOffsetMs: Long,           // accumulated time "jumped" via skip
    val firedBoundaries: Int,         // how many boundary bells have already played (idempotency)
)

sealed interface SessionPhase {
    data class Preparing(val remaining: Duration) : SessionPhase
    data class InStage(val index: Int, val elapsedInStage: Duration, val remainingInStage: Duration) : SessionPhase
    data object Finished : SessionPhase
}

object SessionTimeline {
    /** Effective session-clock position: (now - started - paused + skipOffset). */
    fun position(rt: SessionRuntime, nowElapsed: Long): Duration
    fun phaseAt(rt: SessionRuntime, nowElapsed: Long): SessionPhase
    /** Absolute elapsedRealtime of each future boundary (prep end, each stage end), given not paused. */
    fun upcomingBoundaries(rt: SessionRuntime, nowElapsed: Long): List<Boundary>
    fun pause(rt: SessionRuntime, nowElapsed: Long): SessionRuntime
    fun resume(rt: SessionRuntime, nowElapsed: Long): SessionRuntime
    fun skipToNextStage(rt: SessionRuntime, nowElapsed: Long): SessionRuntime
    fun meditatedTime(rt: SessionRuntime, nowElapsed: Long): Duration   // excludes prep & pauses
}

data class Boundary(val index: Int, val kind: Kind, val atElapsed: Long, val bell: Bell) {
    enum class Kind { PREP_END /* plays startBell */, STAGE_END, SESSION_END }
}
```

Rules:

- **Use `SystemClock.elapsedRealtime()` everywhere for timing**, through an injected `Clock` interface in `core/common` so tests can control it. Never use wall-clock time for timing, because the user might change the time zone mid-session, or NTP might adjust the clock.
- Boundary `i` gets a stable index. `firedBoundaries` makes bell playback **idempotent**: if an alarm and the in-service ticker both notice the same boundary, the bell plays only once.
- If the start bell is on and prep = 0, the start bell plays immediately when Start is pressed (boundary index 0, kind `PREP_END`, at `startedElapsed`).
- Skip: sets `skipOffsetMs` so that `position` jumps to the start of the next stage. **[DECISION]** Skipping plays the bell for that boundary, which gives consistent feedback. Skipping the last stage finishes the session and plays the final bell.
- Overdue boundaries: if the device wakes late (for example, after a process restart), more than one boundary might be overdue. Play **only the latest overdue bell**, not a burst of bells. Mark all of them as fired.

### 5.4 Room to grow

- Interval bells inside a stage → later, add `stages.interval_seconds` / `interval_bell_*` and extend `upcomingBoundaries` with `Kind.INTERVAL`. Don't build this now, but keep `Boundary.Kind` an enum so it can be extended.
- Custom sounds → `soundId` is a string key. Later, the `custom:<uri>` prefix will resolve through `BellCatalog`.

---

## 6. Background execution design (critical)

### 6.1 The problem

Phones aggressively sleep the CPU when the screen is off. Doze, App Standby, and OEM battery killers (Samsung, Xiaomi, OnePlus, and others) can delay or kill normal timers. `Handler.postDelayed` or coroutine `delay()` **can't be trusted** to fire on time when the screen is off, unless the app holds a wake lock for the whole session, which would waste battery over 30–60 minutes.

### 6.2 The solution: two layers

1. **Exact alarms as the source of truth for waking the CPU.** For the **next** boundary, schedule `AlarmManager.setAlarmClock(AlarmClockInfo(triggerAtWall, showIntent), operation)`.
   - `setAlarmClock` is the most reliable alarm type. It fires even in Doze, and the system treats it like a user-facing alarm clock. It takes **wall-clock time (RTC)**, so convert from the elapsed time: `triggerWall = System.currentTimeMillis() + (boundaryElapsed - SystemClock.elapsedRealtime())`, and recompute it whenever the session is rescheduled.
   - Schedule only **one** pending alarm at a time (the next boundary), with a fixed request code. Re-arm it after each fire, pause, resume, or skip. This keeps the logic simple and avoids stale alarms.
   - The `PendingIntent` targets `BellAlarmReceiver` (a manifest `BroadcastReceiver`, `exported=false`), with `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`. Extras: `sessionToken` (a UUID per session, so stale alarms from a previous session are ignored) and `boundaryIndex`.
   - The `showIntent` opens the Session screen. Side effect: the system status bar may show an alarm-clock icon while a session is active. That's acceptable and even useful; note it in the review questions.
2. **A foreground service while a session is active** (`SessionService`).
   - Keeps the process alive and in high priority, so the in-memory `SessionController` state survives.
   - Shows the ongoing notification (§6.5).
   - Runs a **light ticker** only while the UI is visible, or to keep the notification current. Because the notification uses the system chronometer, it needs no per-second updates (§6.5).
   - Foreground service type: **`specialUse`**, with `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="meditation_interval_timer"/>`. **[DECISION]** `mediaPlayback` isn't accurate, because nothing plays between bells. `specialUse` has no time limit on Android 14 or 15. The app isn't on the Play Store, so there's no policy review. (See §14 Q4.)
   - Must call `startForeground()` within 5 s of `startForegroundService()`. Call it at the very top of `onStartCommand`.

### 6.3 Boundary flow

```
User taps Start
  → SessionController.start(plan)
      → persist ActiveSessionSnapshot to DataStore
      → startForegroundService(SessionService)
      → AlarmScheduler.scheduleNext(runtime)        // exact alarm for boundary 0 (or prep end)
      → if startBell && prep == 0: BellPlayer.play(startBell)

Alarm fires (screen off, Doze)
  → BellAlarmReceiver.onReceive (goAsync(), acquire partial WakeLock 30s timeout)
      → SessionController.onBoundaryAlarm(token, index)
          → ignore if token mismatch / session not active / index < firedBoundaries
          → mark fired, BellPlayer.play(bell)  (wake lock held until playback completes, max ~30s)
          → if SESSION_END: finish() → log to session_log, stop service, cancel notification, post "complete" notification (optional, silent)
          → else: AlarmScheduler.scheduleNext(runtime), update notification (new chronometer base)
          → persist snapshot
```

- If the receiver fires and the **process was killed** (the controller is empty), the receiver restores the session from the DataStore snapshot, starts the service again, and then handles the boundary. Starting a foreground service from the background is allowed here, because apps that use exact alarms are exempt from the restriction when handling their own alarm. Verify this on the target API. If it's blocked, play the bell directly from the receiver within `goAsync()` (allowing about 10 s), and post a notification for the user to tap.
- **The in-app ticker never plays bells.** Only the alarm path plays them. If the UI ticker sees that a boundary has passed but no alarm has fired yet (more than 2 s late), it calls the same `onBoundaryAlarm` path as a fallback. Because playback is idempotent (`firedBoundaries`), the bell still plays only once.

### 6.4 Pause / Resume / Skip / End

| Action | Runtime change | Alarm | Notification |
|---|---|---|---|
| Pause | `pausedAtElapsed = now` | cancel | chronometer stops, shows "Paused · 07:32 left", action "Resume" |
| Resume | `totalPausedMs += now - pausedAt`, `pausedAt = null` | schedule next | chronometer countdown restarts |
| Skip | `skipOffsetMs += remainingInStage`, play that boundary bell, fired++ | reschedule | updated |
| End | — | cancel | removed. Log as `ENDED_EARLY`, stop service, navigate to Summary |

Every action persists the snapshot.

### 6.5 Notification

- Channel `session_active`: importance LOW (no sound of its own, and no heads-up), and `setShowBadge(false)`. The bell audio is played by the app, not by the notification.
- Channel `session_events`: importance DEFAULT, silent. Used for "Session complete" if the user isn't in the app. Optional; it can be turned off in Settings.
- Ongoing notification content: title = stage name ("Body scan"), text = "Stage 2 of 3 · Next: Open awareness". Use `setUsesChronometer(true)` + `setChronometerCountDown(true)` + `setWhen(stageEndWall)`, so the system renders a live countdown with no app updates. `setOngoing(true)`, `setOnlyAlertOnce(true)`, `setCategory(CATEGORY_ALARM)` or `CATEGORY_PROGRESS`, `setSilent(true)`, `setForegroundServiceBehavior(FOREGROUND_SERVICE_IMMEDIATE)`.
- Actions: Pause/Resume and End (`PendingIntent`s to a `SessionActionReceiver`, or to the service with actions).
- Content intent: opens `MainActivity` with a deep link to the Session route.
- Visible on the lock screen (`VISIBILITY_PUBLIC`).

### 6.6 Process death and restore

- `ActiveSessionSnapshot` (proto or JSON in DataStore) = serialized `SessionRuntime` + `sessionToken`.
- On app start (`Application.onCreate` → `SessionController.restoreIfNeeded()`):
  - If a snapshot exists and the session isn't finished → restore it into memory, ensure the service is running and the alarm is scheduled, then handle any overdue boundary using the "latest bell only" rule from §5.3.
  - If the snapshot is older than the session's planned end + 1 h → log it as `INTERRUPTED` and clear it.
- **Reboot:** `elapsedRealtime` resets, so the snapshot's timing is invalid. **[DECISION]** Don't resume sessions after a reboot. On `BOOT_COMPLETED`, or at the next app start (detected by comparing a stored `SystemClock.elapsedRealtime()` with the value at snapshot time, or by storing the boot count `Settings.Global.BOOT_COUNT`), log the session as `INTERRUPTED` and clear it. No boot receiver is needed if the app does this check lazily at start. Prefer the lazy check.

### 6.7 Permissions and reliability checks

Manifest:

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>        <!-- 33+ runtime -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE"/>
<uses-permission android:name="android.permission.USE_EXACT_ALARM"/>           <!-- 33+, auto-granted, alarm/timer apps -->
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" android:maxSdkVersion="32"/>
<uses-permission android:name="android.permission.WAKE_LOCK"/>
<uses-permission android:name="android.permission.VIBRATE"/>
<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"/> <!-- optional, personal app -->
```

- Before each session starts, run `canScheduleExactAlarms()` (API 31+). If it's false, show a dialog that links to `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`.
- On the first session start (or the first launch), request `POST_NOTIFICATIONS`. If it's denied, sessions still work, but the bells-in-background warning stays visible in Settings.
- Battery optimization: show the status in Settings → "Check background reliability". Offer `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. Also link to <https://dontkillmyapp.com> instructions for the phone's manufacturer (text only; no network needed).
- Behavior if exact alarms are unavailable: fall back to holding a partial wake lock in the service for the whole session, plus a coroutine scheduler, and show a warning. Implement this fallback behind the same `AlarmScheduler` interface (`WakeLockScheduler`).

### 6.8 Interfaces (for testability)

```kotlin
interface Clock { fun elapsedRealtime(): Long; fun currentTimeMillis(): Long }
interface AlarmScheduler { fun schedule(token: String, boundary: Boundary); fun cancel() }
interface BellPlayer { suspend fun play(bell: Bell, settings: AudioSettings); fun preview(soundId: String); fun stop() }
interface SessionStore { suspend fun save(s: ActiveSessionSnapshot?); suspend fun load(): ActiveSessionSnapshot? }
interface SessionController {
    val state: StateFlow<SessionUiModel?>     // null = no active session
    fun start(plan: SessionPlan); fun pause(); fun resume(); fun skip(); fun end()
    suspend fun onBoundaryAlarm(token: String, index: Int)
    suspend fun restoreIfNeeded()
}
```

`SessionControllerImpl` is a Hilt `@Singleton` with an app-scoped `CoroutineScope` (`@ApplicationScope`). It runs all mutations through a `Mutex`, so two triggers can never race.

---

## 7. Audio design

### 7.1 Playback

- `BellPlayerImpl` (`core/audio`):
  - Builds `AudioAttributes` with usage = `USAGE_ALARM` (default) or `USAGE_MEDIA` (setting), and content type = `CONTENT_TYPE_SONIFICATION`.
  - Requests **transient audio focus with ducking** (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`), and releases it when playback finishes.
  - For N strikes: start N `MediaPlayer` instances (or reuse 2) about 2.5 s apart, so the decays overlap naturally like a real bowl.
  - Volume: `player.setVolume(v, v)`, where `v` is the user's bell volume (perceptual curve: `v = (pct/100)^2`). **Never change the system stream volume.**
  - Wraps playback in a partial wake lock (tag `zen:bell`, with a timeout equal to the sound length + 2 s).
  - Releases players in `setOnCompletionListener` and on error. Preview stops any preview that's already playing.
  - Vibration: if `bell.vibrate` is set, use `VibrationEffect.createWaveform` with a gentle pattern (for example, 0/250 ms at low amplitude), with `VibrationAttributes.USAGE_ALARM` on 33+.
- **Ringer modes and Do Not Disturb:** with `USAGE_ALARM`, bells play even when the ringer is silent. In DND, alarms are usually allowed by default. Document this behavior in Settings: "Alarm stream plays even in silent mode. Use Media if you want the media volume rocker to control it." Don't request DND access.
- Calls: if a phone call is active (`AudioManager.getMode() == MODE_IN_CALL || MODE_IN_COMMUNICATION`), skip the bell audio and only vibrate. **[DECISION]**

### 7.2 Bundled sounds (license-clean)

**Don't download sounds from the internet.** Licensing is unclear, and the build must work offline. Instead, **synthesize the bells** with a small, committed script:

- `tools/bellsynth/bellsynth.py` (Python 3 + numpy; the only dependency) generates 48 kHz mono 16-bit WAV files, then encodes them to OGG Vorbis (`ffmpeg` or `oggenc`, if present; otherwise ship WAV) into `core/audio/src/main/res/raw/`.
- Synthesis method: **additive synthesis with inharmonic partials and exponential decay**, which approximates struck metal:
  - Singing bowl: fundamental f0 (for example, 220 Hz) with partial ratios of about `[1.0, 2.71, 5.15, 8.43]`. Each partial has its own decay (higher partials decay faster; T60 from about 12 s for the fundamental down to about 2 s for the top partial), a slight detune pair (±0.5–1.5 Hz) to create a slow beating "wah" shimmer, and a soft attack (5–15 ms raised-cosine) to avoid a click.
  - Temple gong: lower f0 (about 90 Hz), denser partials, a short noise burst through a band-pass filter for the mallet strike, and a longer tail.
  - Soft chime: higher f0 (about 880 Hz), short decay, for future interval bells.
  - Apply light normalization (−3 dBFS peak), add a 50 ms fade-out at the end, and trim to 8–15 s.
- Ship 4–5 sounds:

| soundId | Description | Length |
|---|---|---|
| `bowl_soft` (default stage bell) | Warm singing bowl, f0 ≈ 196 Hz | ~12 s |
| `bowl_bright` | Smaller bowl, f0 ≈ 392 Hz | ~9 s |
| `gong_temple` (default final bell) | Deep gong | ~15 s |
| `chime_wood` | Soft wooden or bamboo-like tone (short decay, harmonic partials) | ~3 s |
| `bell_tingsha` | High, pure tingsha-like pair | ~8 s |

- `BellCatalog` (`core/audio`) maps `soundId` → `@RawRes` + display name string resource + duration. An unknown id falls back to `bowl_soft`.
- **The reviewer or owner should listen to these and judge them.** If the synthesized sounds aren't pleasant enough, the owner can drop CC0 recordings (for example, from freesound.org filtered to CC0) into `res/raw` with the same names. Record the license in `core/audio/SOUNDS.md`. The plan doesn't depend on that happening.

---

## 8. Settings model (`core/datastore`)

```kotlin
data class ZenSettings(
    val bellVolumePct: Int = 80,
    val audioOutput: AudioOutput = AudioOutput.ALARM,   // ALARM | MEDIA
    val vibrateWithBell: Boolean = false,               // default for new stages
    val keepScreenOn: Boolean = true,
    val dimAfterSeconds: Int = 15,
    val theme: ThemeMode = ThemeMode.CALM_DARK,          // CALM_DARK | SYSTEM | DYNAMIC
    val defaultStageBell: String = "bowl_soft",
    val defaultFinalBell: String = "gong_temple",
    val templatesSeeded: Boolean = false,
    val showCompletionNotification: Boolean = true,
)
```

Expose it as `Flow<ZenSettings>` through a `SettingsRepository`. Keep these settings app-wide (in `core`), because future features may reuse the theme and audio settings.

---

## 9. Templates (seeded on first launch, only when `templatesSeeded == false`)

1. **Quick Calm** · 10 min: Arrive 2 min → Breath 6 min → Return 2 min
2. **Classic 20** · 20 min: Settle 5 → Focus 10 → Open awareness 5
3. **Deep Sit** · 45 min: Settle 5 → Breath 15 → Body scan 15 → Open 10
4. **Body Scan** · 25 min: Feet & legs 5 → Torso 5 → Arms & hands 5 → Neck & head 5 → Whole body 5

All templates: prep 10 s, start bell on (`bowl_soft`, 1 strike), stage bells `bowl_soft` × 1, final bell `gong_temple` × 3.

---

## 10. Testing strategy

### 10.1 Unit tests (JVM; required, run on every commit)

- `SessionTimelineTest` (**aim for 100 % branch coverage**):
  - Phase at t=0, mid-prep, prep end exactly, mid-stage, exact boundary (the boundary belongs to the *next* stage), after the end.
  - Pause/resume shifts boundaries by exactly the paused duration. Multiple pauses accumulate.
  - Skip during prep, during the middle stage, and during the last stage (→ Finished).
  - Prep = 0, with and without the start bell.
  - Single-stage sequence; 50-stage sequence; minimum durations (5 s).
  - Overdue boundaries: jumping the clock 3 boundaries ahead → `upcomingBoundaries` excludes the passed ones, and the controller plays only the latest.
  - `meditatedTime` excludes prep and pauses.
- `SessionControllerImplTest` with `FakeClock`, `FakeAlarmScheduler`, `FakeBellPlayer`, and `FakeSessionStore`:
  - Start schedules the correct first alarm. A boundary alarm plays the correct bell and schedules the next one.
  - A duplicate alarm for the same index → the bell plays once.
  - A stale token → ignored.
  - Pause cancels the alarm; resume reschedules it at the shifted time.
  - End → logs `ENDED_EARLY` with the correct meditated seconds.
  - Restore from snapshot after a simulated process death → the correct state, and the overdue boundary handled.
  - Reboot detection → logged as `INTERRUPTED`.
- ViewModel tests (Turbine): the editor's validation, debounced autosave, reorder, add stage (copies the previous one); the list's delete + undo.
- Duration formatting tests (`mm:ss`, `h:mm:ss`, total "1 h 5 min").

### 10.2 Integration tests

- Room DAO tests (in-memory, Robolectric, or instrumented): CRUD, cascade delete, the `replaceStages` transaction, `session_log` `SET NULL` on sequence delete.
- Migration test scaffolding (`MigrationTestHelper`) ready for v1→v2.
- `AlarmSchedulerImpl` with Robolectric `ShadowAlarmManager`: the correct type (alarm clock), trigger time, `PendingIntent` flags, and cancel.

### 10.3 UI tests (Compose)

- Editor: add three stages, set durations, reorder, verify the total.
- Session screen with a fake controller: renders prep, stage, and paused states; buttons call the controller.

### 10.4 Manual device QA checklist (run on a real phone and record the results in the PR or commit description)

Use a test sequence of 30 s → 30 s → 30 s.

- [ ] Screen on, app in foreground: three bells on time (±1 s), with the final bell distinct.
- [ ] Press power (screen off) right after Start: all bells on time.
- [ ] Swipe the app away from Recents mid-session: bells still ring, and the notification stays.
- [ ] Force Doze: `adb shell dumpsys deviceidle force-idle` mid-session → bells still ring on time.
- [ ] Kill the process: `adb shell am kill dev.zen.app` (while in the background) → the next bell still rings, and opening the app shows the correct remaining time.
- [ ] Pause for 20 s → resume → the bells shift by 20 s.
- [ ] Skip mid-stage → the bell plays and the next stage starts.
- [ ] Notification Pause/Resume/End actions work from the lock screen.
- [ ] Ringer on silent: bells play (Alarm stream). Switch to Media in Settings with media muted: bells are silent (expected).
- [ ] Music playing in another app: it ducks during the bell and restores afterward.
- [ ] Rotate during the session screen: no glitch.
- [ ] A 45-minute real sit with the screen off: the battery drop is reasonable (< 3 %), and every bell is on time.
- [ ] Reboot mid-session → the next launch shows the session as interrupted in History, with no stray bells.

---

## 11. Non-functional requirements

- **Battery:** no wake lock held between bells, except in the exact-alarm-unavailable fallback. No per-second notification updates.
- **Performance:** cold start < 1 s on a mid-range device. Session screen at 60 fps. Use `derivedStateOf` / `remember` so the timer ticks don't recompose the whole tree.
- **Privacy:** no network permission and no data leaves the device. Turn on `android:allowBackup` with `dataExtractionRules` that include the DB and DataStore, so a device-to-device transfer keeps the user's sequences. **[DECISION]** See §14 Q5.
- **Release build:** R8 on, a signed release APK built with a local keystore (the keystore isn't committed; document its creation in `README.md` and read the path and passwords from `local.properties` or environment variables).
- **Strings:** all user-facing text lives in `strings.xml` (English only for now, but ready for translation).

---

## 12. Milestones and tasks (implementation order)

Each task ends with: `./gradlew spotlessApply testDebugUnitTest lintDebug` passing (plus `connectedDebugAndroidTest` when a device or emulator is available), and a commit.

### M0. Repo and tooling

1. `.gitignore` (Android/Gradle/IDE/macOS), `.editorconfig`, `README.md` (what Zen is, how to build, how to install with `adb install`).
2. Gradle wrapper (latest stable), `settings.gradle.kts` with all modules, `gradle/libs.versions.toml`.
3. `build-logic` convention plugins (§3).
4. Spotless + ktlint, Android Lint config (`lint.xml`), and optionally detekt.
5. Optional: a GitHub Actions workflow (`.github/workflows/ci.yml`) that runs unit tests and lint on push. Include it only if a remote is added later; keep the file anyway, because it's harmless.

**Accept:** `./gradlew assembleDebug` succeeds on an empty app that shows "Zen".

### M1. App shell and core modules

1. `core/common`: `Clock`, `@ApplicationScope` + dispatchers qualifiers, `DurationFormatter`.
2. `core/designsystem`: `ZenTheme` (calm dark palette + typography), `ZenTopBar`, `DurationPicker`, `TimerRing` (Canvas, two rings), `StageStrip` (proportional segments).
3. `core/datastore`: `SettingsRepository` + `ZenSettings`.
4. `core/database`: an empty `ZenDatabase` v1 with the sequences/stages/session_log entities and DAOs (§5.2), exported schema.
5. `app`: `ZenApplication` (`@HiltAndroidApp`), `MainActivity` (edge-to-edge), `ZenNavHost`, the `FeatureEntry` contract, the Home hub screen, and the Settings screen (all fields from §8 except the reliability check).

**Accept:** the app launches to Home with no features listed, Settings persist across restarts, and DAO tests pass.

### M2. Sequences: data and editing (no timing yet)

1. Domain models, mappers, and `SequenceRepository` (observeAll, observe(id), create, update, duplicate, delete, reorder).
2. Template seeding (§9).
3. Sequences list screen + ViewModel.
4. Sequence editor screen + ViewModel (autosave, validation, reorder, duration sheet).
5. Register `SequencesFeatureEntry` on Home.

**Accept:** you can create and edit sequences, they persist, the templates appear on first launch, and the ViewModel and DAO tests pass.

### M3. Audio

1. `tools/bellsynth/bellsynth.py` + generated assets committed to `core/audio/res/raw`, plus `core/audio/SOUNDS.md` (how they were generated; license: original work).
2. `BellCatalog`, `BellPlayerImpl` (focus, attributes, strikes, volume, wake lock, vibration, in-call rule).
3. The bell picker sheet in the editor with preview, and a volume preview in Settings.

**Accept:** every sound previews correctly; strikes overlap naturally; volume slider works; audio from other apps ducks.

### M4. Session engine (the core)

1. `SessionTimeline` + exhaustive unit tests (§10.1). **Write the tests first.**
2. `SessionStore` (DataStore snapshot), `AlarmSchedulerImpl` (setAlarmClock) + `WakeLockScheduler` fallback.
3. `SessionControllerImpl` with mutex, idempotency, restore, and reboot detection, plus tests.
4. `SessionService` (specialUse FGS), notification channels, the ongoing notification with chronometer, and action receiver.
5. `BellAlarmReceiver` (goAsync + wake lock + restore path).
6. Manifest permissions + runtime permission flows (notifications, exact-alarm check).

**Accept:** all unit tests pass. Starting a session from a temporary debug button gives correct bells with the screen off, in Doze, and after a process kill (per the §10.4 items that apply).

### M5. Session UI

1. Session screen (rings, labels, controls, prep phase, dimming, keep-screen-on, immersive mode).
2. Summary screen, plus the `session_log` write on finish or end.
3. History screen.
4. Home "Session in progress" banner and deep link from the notification.
5. Settings → "Check background reliability" panel.

**Accept:** the full §10.4 manual checklist passes on the owner's phone. Compose UI tests pass.

### M6. Polish and release

1. Visual polish pass (spacing, motion, empty states, dark/light check, font scaling at 200 %).
2. Accessibility pass (TalkBack reads the stage and remaining time; content descriptions).
3. App icon (an adaptive vector, such as a simple ensō circle; no external assets).
4. Release build config (R8 rules, signing via `local.properties`), with `README` install instructions.
5. Update `README.md` with a feature list and "How to add a new feature module" (summarizing §3.1).

**Accept:** a signed release APK installs and passes a full 45-minute real-use session.

---

## 13. Conventions for the implementing agent

- **Commits:** small and focused, in Conventional Commits style: `feat(sequences): …`, `fix(audio): …`, `chore(build): …`, `test(session): …`, `docs: …`. One task ≈ one commit (or a few).
- **Don't** commit secrets, keystores, `local.properties`, or build outputs.
- Prefer composition and small files. Keep composables stateless where possible, with state hoisted to screen-level composables that take a `ViewModel`.
- No `!!` in production code. Use explicit error handling.
- Pass every time value as `kotlin.time.Duration` or an explicitly suffixed `Long` (`…Ms`, `…Elapsed`, `…Wall`).
- Write a KDoc comment on every public class in `domain` and `session`, explaining the *why* (especially the timing decisions).
- If a test is flaky because of timing, fix the design (inject `Clock`) instead of adding sleeps.
- After M4 and M5, add a short `docs/adr/0001-session-timing.md` that records the final alarm and service design and anything learned on a real device.

---

## 14. Open questions for the reviewer / owner

1. **minSdk 29 (Android 10)?** It simplifies the code. Which Android version is the owner's phone on? If it's 13+, minSdk 33 would remove the `SCHEDULE_EXACT_ALARM` branch completely.
2. **applicationId:** `dev.zen.app` is a placeholder. Any preference? It can't be changed after install without uninstalling, which loses data.
3. **Status-bar alarm icon:** `setAlarmClock` shows a system alarm icon during sessions. Is that acceptable? The alternative is `setExactAndAllowWhileIdle`, which has no icon but is rate-limited in Doze (about once per 9 min per app on some versions), and that's risky for short stages.
4. **FGS type** `specialUse` vs `mediaPlayback`. The owner sideloads, so either works. Use `specialUse` unless Play Store publishing is planned.
5. **Backup:** include sequences in Android auto-backup to Google Drive? The default is yes; it's free and private to the owner's account.
6. **Bell sounds:** are synthesized bells acceptable to start with, or does the owner want to supply recordings?
7. **Bell on Skip:** should skipping play the bell (current plan) or skip silently?
8. **During phone calls:** vibrate only (current plan), or play the bell anyway?
9. **Future features:** listing the next 2–3 planned features (even roughly) would help validate the module boundaries in §3. For example, if a future feature also needs timed audio, `SessionTimeline` and `AlarmScheduler` might belong in `core/` rather than `feature/sequences`.
