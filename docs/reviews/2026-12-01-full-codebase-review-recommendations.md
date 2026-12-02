# Zen Codebase Review — Prioritized Recommendations

- **Date:** 2026-12-01
- **Reviewed Commit:** `27abea2` (`feat(history): delete sits and nights from history with undo`)
- **Scope:** All 12 Gradle modules (`:app`, `:core:{common,designsystem,database,datastore,audio,scheduling,testing,wrist}`, `:feature:{sequences,liminal}`, `:wear`)
- **Verified Baseline:** `./gradlew spotlessCheck lintDebug testDebugUnitTest` passes cleanly; `0` `!!` usages in Kotlin sources; `0` `INTERNET` / network permissions in `:app` and `:wear`.

## Impact Ordering Legend

| Tier | Priority | Items | Focus |
| :--- | :--- | :--- | :--- |
| **Tier 1** | Critical / Ship-Blocking | `#1`–`#8` | Data loss, foreground-service crashes, broken Undo loops, release/Wear pairing blockers |
| **Tier 2** | High Impact | `#9`–`#30` | Overnight reliability, eyes-closed / dark-room safety, core audio & scheduling integrity, Wear night robustness |
| **Tier 3** | Medium Impact | `#31`–`#52` | State races, deletion/Health Connect edge cases, TalkBack gaps, 200% font scaling, discoverability |
| **Tier 4** | Low Impact | `#53`–`#60` | Edge-case bounds, rounding/formatting consistency, UI/haptic polish, regression test coverage |
| **Batch 4** | Follow-ups | `#61`–`#67` | Minors deferred while fixing Batches 1–3, ordered by impact |

---

## Tier 1 — Critical / Ship-Blocking (`#1`–`#8`)

### 1. History swipe-to-delete + Undo infinite re-delete loop
- **Impact / Area:** Critical — Data Integrity / Core UI (`:core:designsystem`, `:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `44ec479`
- **Files:**
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/DeletableRow.kt:62-66`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/history/HistoryScreen.kt:135-139`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/history/NightHistoryScreen.kt:130-139`
- **Problem:** `rememberSwipeToDismissBoxState()` uses `rememberSaveable`. Inside a keyed `LazyColumn(items(..., key = { it.id }))`, `LazySaveableStateHolder` saves `SwipeToDismissBoxValue.EndToStart` under `record.id` when the row leaves composition. Tapping **Undo** restores the row with the same `id`, restores `settledValue = EndToStart`, and Material3's `SwipeToDismissBox` `LaunchedEffect(state.settledValue)` immediately fires `onDismiss` → `onDelete(id)` again in an infinite loop.
- **Recommendation:** Instantiate `SwipeToDismissBoxState` with plain `remember(positionalThreshold)` initialized to `SwipeToDismissBoxValue.Settled` instead of `rememberSaveable`, and add a stateful Compose test that removes a swiped item, taps Undo, and asserts the item stays visible.

### 2. `SessionService.ringOut()` and `LiminalService.finish()` kill newly started practices' foreground service + cold `ACTION_END` failure
- **Impact / Area:** Critical — Foreground Service Lifecycle (`:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `ac679e6`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionService.kt:80-105`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/LiminalService.kt:50-102`
- **Problem:** When a sit or night finishes, `ringingOut = true` / `finishing = true` ignores a newly started practice (such as tapping **Repeat** on Summary during the 25 s `gong_temple × 3` decay), and then runs `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()`, stripping the new practice of foreground-service protection and posting the old completion notification mid-session. Separately, in `LiminalService`, tapping **End night** from the notification after process death fails because `onCreate()`'s `observeNight()` sees `night == null` and calls `stopSelf()`, while `onStartCommand()` calls `controller.end()` before `controller.restoreIfNeeded()`.
- **Recommendation:** Track an explicit finish/ring-out coroutine job and cancel it immediately whenever a new active session or night starts (never ignoring active state because `ringingOut`/`finishing` was true), and await `controller.restoreIfNeeded()` before inspecting `night == null` or dispatching `ACTION_END`.

### 3. Backup rules omit Room SQLite WAL/SHM files (`zen.db-wal` / `zen.db-shm`)
- **Impact / Area:** Critical — Data Durability / Backup & Device Transfer (`:app`, `:core:database`)
- **Status:** ✅ Done in `c879912`
- **Files:**
  - `app/src/main/res/xml/data_extraction_rules.xml:4-10`
  - `core/database/src/main/kotlin/dev/zen/core/database/DatabaseModule.kt:22-29`
- **Problem:** Room uses Write-Ahead Logging (WAL) by default on API 34+, but `<include domain="database" path="zen.db" />` excludes `zen.db-wal` and `zen.db-shm`. Uncheckpointed sequences, logs, acoustic profiles, and dream journals can be silently lost during backup or device-to-device transfer.
- **Recommendation:** Update both cloud backup and device-transfer rules in `data_extraction_rules.xml` from `path="zen.db"` to `path="."` so the main DB and its `-wal`/`-shm` sidecar files are backed up together atomically.

### 4. `:wear` missing release signing and R8 config — breaks Wearable Data Layer in release builds
- **Impact / Area:** Critical — Release Packaging / Watch Companion (`:wear`, `:app`)
- **Status:** ✅ Done in `8afb7a1`
- **Files:**
  - `wear/build.gradle.kts:6-22`
  - `app/build.gradle.kts:15-61`
- **Problem:** Wearable Data Layer pairing requires matching `applicationId` and signing certificate across phone and watch APKs. `:wear` defines neither `signingConfigs` nor `buildTypes { release }`, so `:wear:assembleRelease` produces an unsigned APK and `:wear:installDebug` cannot pair with a release-signed `:app`.
- **Recommendation:** Mirror `:app`'s `zen.release.*` signing configuration and release `isMinifyEnabled`/`isShrinkResources` + ProGuard rules setup in `wear/build.gradle.kts`, and verify `:wear:assembleRelease` alongside `:app:assembleRelease`.

### 5. `WristNightService` crashes with `ForegroundServiceDidNotStartInTimeException` when `enterForeground()` fails
- **Impact / Area:** Critical — Wear Crash (`:wear`)
- **Status:** ✅ Done in `5d1796b`
- **Files:**
  - `wear/src/main/kotlin/dev/zen/wear/WristNightService.kt:57-62, 129-149`
- **Problem:** `WristNightService` is started with `startForegroundService()`, yet when `enterForeground()` catches a `SecurityException` (for missing or revoked body-sensor/HR permission), it calls `stopSelf()` without ever invoking `startForeground()`, triggering a platform `ForegroundServiceDidNotStartInTimeException` crash.
- **Recommendation:** Check required permissions before calling `startForegroundService()`, and inside `WristNightService.onStartCommand()` ensure `startForeground()` is always called with a safe fallback notification type before `stopSelf()` if starting health monitoring fails.

### 6. Watch Ghost Taps silenced in Wear OS Bedtime Mode / DND (missing `VibrationAttributes.USAGE_ALARM`), breaking `WRIST_ONLY` with no audio fallback
- **Impact / Area:** Critical — Overnight Cue Delivery (`:wear`, `:feature:liminal`)
- **Status:** ✅ Done in `afa19f8`
- **Files:**
  - `wear/src/main/kotlin/dev/zen/wear/WristRuntime.kt:62-76`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/LiminalControllerImpl.kt:324-334`
- **Problem:** Unlike phone `HapticCuePlayer` (which uses `VibrationAttributes.USAGE_ALARM`), `WristVibes.play()` calls `motor.vibrate(effect)` with no `VibrationAttributes` (`USAGE_UNKNOWN`). Wear OS Bedtime Mode and DND suppress background `USAGE_UNKNOWN` vibrations, while `MessageClient.sendMessage()` still returns `true`, preventing `WRIST_ONLY` from falling back to bedside audio.
- **Recommendation:** Pass `VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build()` in `WristVibes.play()` (matching phone behavior) and surface clear Bedtime/DND permission/exception guidance in watch setup.

### 7. Editor Undo does not update Sequence Name or Stage Name text fields (and re-corrupts on next keystroke)
- **Impact / Area:** Critical — Data Loss / Sequence Editor (`:feature:sequences`)
- **Status:** ✅ Done in `b869c74`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/SequenceEditorScreen.kt:341-353, 381-409`
- **Problem:** `EditorHeader` and `StageRow` store local `var name by rememberSaveable { mutableStateOf(...) }` without resynchronizing when `uiState.name` or `stage.name` reverts via `undo()`. Tapping Undo updates Room underneath, but the text fields display stale text and typing a single character overwrites the undone name back with stale text.
- **Recommendation:** Resynchronize local text state whenever the external model/undo state changes (e.g., via `LaunchedEffect` keyed on state/undo revision or state-hoisted `TextFieldState`) and add a Compose test asserting that text fields visually update after Undo and preserve the undone text on subsequent edits.

### 8. Mutual exclusion bypass on cold start and quick restart
- **Impact / Area:** Critical — Practice Coordination & State Integrity (`:core:datastore`, `:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `0393b2c`
- **Files:**
  - `core/datastore/src/main/kotlin/dev/zen/core/datastore/ActivePracticeCoordinatorImpl.kt:28-65`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionControllerImpl.kt:201`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/LiminalControllerImpl.kt:228`
- **Problem:** Both controllers discard `coordinator.tryAcquire()`'s boolean return value inside `restoreIfNeeded()`. Furthermore, `ActivePracticeCoordinatorImpl` initializes asynchronously from `NONE`, and on quick Repeat a delayed `null` DataStore emission from the prior sit's `clear()` can reset `activePractice` back to `NONE` mid-session.
- **Recommendation:** Enforce `tryAcquire()`'s boolean result during restoration, synchronize/hydrate initial state deterministically before accepting acquisitions, and guard `clear()` / DataStore emissions with ownership tokens so stale clears cannot revoke a newer active practice.

---

## Tier 2 — High Impact: Overnight, Eyes-Closed & Core Reliability (`#9`–`#30`)

### 9. `PranicWavePlayerImpl` plays over incoming calls, leaks a 5-hour WakeLock on `AudioTrack` error, and drifts haptic pulses
- **Impact / Area:** High — Audio Reliability & Battery Safety (`:core:audio`)
- **Status:** ✅ Done in `054e6b5`
- **Files:**
  - `core/audio/src/main/kotlin/dev/zen/core/audio/PranicWavePlayer.kt:121-189`
- **Problem:** `isInCall()` is checked only once at playback start, audio focus uses `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` with no focus-change listener for up-to-4 h sessions, `AudioTrack` errors can exit `stream()` without releasing the 5-hour WakeLock or clearing `_isPlaying`, and `pulseHaptics()` accumulates `delay()` drift relative to the audio stream over long sits.
- **Recommendation:** Register an `OnAudioFocusChangeListener` (pause/stop cleanly on call or transient focus loss), wrap WakeLock acquisition and `_isPlaying` cleanup in `try/finally`, and anchor haptic pulse scheduling to `positionMs()` rather than cumulative `delay()` calls.

### 10. `AlarmClockSchedulerImpl` & `WakeLockScheduler` reliability gaps
- **Impact / Area:** High — Alarm Delivery & Timing (`:core:scheduling`)
- **Status:** ✅ Done in `d979178`
- **Files:**
  - `core/scheduling/src/main/kotlin/dev/zen/core/scheduling/AlarmClockSchedulerImpl.kt:31-75`
  - `core/scheduling/src/main/kotlin/dev/zen/core/scheduling/WakeLockScheduler.kt:37-45`
- **Problem:** `pending` is stored only in RAM (cancelling after process death leaves ghost system alarms/status-bar icons), `arm()` executes outside `synchronized(pending)` (racing with `cancel()`), already-fired alarms remain in `pending` before `TimeChangeReceiver.rescheduleAll()`, `setAlarmClock()` does not catch `SecurityException`, and `WakeLockScheduler` releases its WakeLock immediately after async `sendBroadcast()` before `onReceive()` runs.
- **Recommendation:** Synchronize `arm()` with `cancel()`, evict fired alarms promptly, handle `SecurityException` gracefully, reconstruct/clear persisted alarm tokens across process restarts, and transfer/hold the WakeLock until the receiver begins executing.

### 11. 2-finger voice memo start/stop coroutine races, premature haptic feedback, unmuted cues during recording, and TalkBack recorder leak
- **Impact / Area:** High — Voice Recall Reliability (`:feature:liminal`)
- **Status:** ✅ Done in `193da94`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/night/NightViewModel.kt:74-90`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/LiminalControllerImpl.kt:133-137`
- **Problem:** `startMemo()` and `stopMemo()` dispatch unordered coroutines on multi-threaded `Dispatchers.Default`; on a quick touch, `stopMemo()` can execute first (observing `memo == null`), leaving the mic recording for the full 3-minute ceiling or orphaning `memoCeiling`. Additionally, `milestoneTick()` plays before `recorder.start(file)` succeeds, active/incoming Ghost Chimes are not stopped/suppressed during recording, and TalkBack-initiated memos bypass `NightTouchTracker` and never stop on exit or `NIGHT_END`.
- **Recommendation:** Serialize memo start/stop/ceiling transitions through a single actor/mutex, fire the listening haptic only after `recorder.start()` succeeds, mute/suppress Ghost Chimes while recording, and stop any active recorder on `NightScreen` disposal and `NIGHT_END`.

### 12. Bookmarking near a gated window breaks stillness gating for the rest of the night
- **Impact / Area:** High — Overnight REM/Stillness Logic (`:feature:liminal`)
- **Status:** ✅ Done in `be2de8a`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/domain/LiminalTimeline.kt:310-323`
- **Problem:** When a tap arrives at or right after a gated window start before `onAlarm`, `bookmark()` filters out `pulseIndex == 0` but never clears `stillnessSampling = false` or calls `withStillnessSample()`, leaving the accelerometer registered and breaking stillness gating for all subsequent windows.
- **Recommendation:** Ensure the partitioned bookmark path resets `stillnessSampling = false` and invokes `withStillnessSample()` so subsequent windows re-arm accelerometer gating cleanly.

### 13. `ZeroPhotonVeil` drops mid-hold on `HoldToConfirmButton` in Count stages
- **Impact / Area:** High — Eyes-Closed Ergonomics (`:feature:sequences`)
- **Status:** ✅ Done in `f6d7072`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/session/SessionScreen.kt:117-135`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/session/SessionScreenModel.kt:113`
- **Problem:** In Count stages, `ZeroPhotonVeil` re-engages after a 2-second inactivity timeout, while `HoldToConfirmButton` needs 1.5 s plus finger travel and never pauses the veil timer on `onHoldStart` — causing the screen to black out just before confirmation.
- **Recommendation:** Pause/reset the `ZeroPhotonVeil` inactivity timer while `HoldToConfirmButton` (or any interactive touch/hold) is active and resume the countdown only after release or cancellation.

### 14. Missing `BackHandler` on `SessionScreen` and `NightScreen`
- **Impact / Area:** High — Dark-Room / Eyes-Closed Safety (`:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `f477d95`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/session/SessionScreen.kt`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/night/NightScreen.kt`
- **Problem:** Neither active screen intercepts system Back / edge-swipe gestures. An accidental edge swipe in the dark pops back to bright configuration/home screens while the practice or overnight night continues running in the background.
- **Recommendation:** Add `BackHandler(enabled = true)` on both `SessionRouteScreen` and `NightRouteScreen` (either consuming Back safely behind Zero-Photon / hold-to-end discipline or requiring an explicit confirmation step) so accidental edge swipes cannot blind the user mid-practice.

### 15. `SwipeToDismissBox` on Voice Memos traps horizontal rewind scrubs and permanently deletes `.m4a` files with no Undo
- **Impact / Area:** High — Irreversible Data Loss / Usability (`:feature:liminal`)
- **Status:** ✅ Done in `8365948`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/summary/NightSummaryScreen.kt:413-478`
- **Problem:** Each `VoiceMemoRow` wraps a horizontal seek `Slider` inside a `SwipeToDismissBox` and deletes the recorded `.m4a` dream memo immediately on dismiss with zero confirmation or Undo recovery. Scrubbing near the left/right edges can accidentally trigger permanent audio loss.
- **Recommendation:** Remove swipe-to-dismiss from rows containing horizontal sliders in favor of an explicit Delete icon/menu with confirmation or staged `PendingDeletion` + Undo before unlinking `.m4a` files.

### 16. 2 Hz overnight CPU polling for 7+ hours on `NightViewModel` while `KeepScreenOnEffect` prevents Doze
- **Impact / Area:** High — Battery Drain & Overnight Thermal Safety (`:feature:liminal`)
- **Status:** ✅ Done in `b001220`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/night/NightViewModel.kt:45-55`
- **Problem:** `NightViewModel` runs a continuous 500 ms `ticker` flow for the entire night while `KeepScreenOnEffect` keeps the device awake, generating ~50,000 unnecessary wakeups per night even though `nowElapsed` is only rendered during the 3-minute `CONDITIONING` phase.
- **Recommendation:** Gate the 500 ms `ticker` so it runs strictly during `NightPhase.CONDITIONING` and stops completely once conditioning ends.

### 17. Voice memo playback lacks `ON_STOP` pause, audio focus, off-main `MediaPlayer.prepare()`, and `IllegalStateException` guards
- **Impact / Area:** High — Audio Lifecycle & Main-Thread Safety (`:feature:liminal`)
- **Status:** ✅ Done in `e95088a`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/summary/NightSummaryScreen.kt:84-109`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/data/VoiceMemoPlayer.kt:50-96`
- **Problem:** Dream audio keeps playing after pressing Home or locking the screen, lacks audio focus handling (playing over calls/media), calls blocking `MediaPlayer.prepare()` on the main thread, and leaves `seekTo`/`start` unguarded against `IllegalStateException`.
- **Recommendation:** Pause/stop playback on `Lifecycle.Event.ON_STOP`, acquire/listen to `AudioFocusRequest`, prepare asynchronously (`prepareAsync` or `ioDispatcher`), and guard state transitions (`try/catch IllegalStateException`).

### 18. Wear OS `WRIST_ONLY` buzzes on nightstand charger without bedside audio fallback
- **Impact / Area:** High — Overnight Cue Delivery (`:wear`)
- **Status:** ✅ Done in `c862cd8`
- **Files:**
  - `wear/src/main/kotlin/dev/zen/wear/WristListenerService.kt:15`
- **Problem:** `GHOST_TAP` handling on the watch does not check `isCharging` before vibrating and acknowledging delivery. When the watch sits on a nightstand charger, it buzzes silently on the puck instead of triggering `WRIST_ONLY`'s bedside audio fallback on the phone.
- **Recommendation:** Check battery/charging state (`isCharging`) on `GHOST_TAP`; when charging (or unworn), report failure/decline so the phone falls back to gentle bedside audio as intended.

### 19. Silent disarm of `WristNightService` on watch process kill (RAM-only `armed` + `START_NOT_STICKY`)
- **Impact / Area:** High — Watch Reliability (`:wear`)
- **Status:** ✅ Done in `e987263`
- **Files:**
  - `wear/src/main/kotlin/dev/zen/wear/WristNightService.kt:53-69`
- **Problem:** `armed` lives only in RAM with `START_NOT_STICKY`. If Wear OS reclaims the process during the 5-hour silence gate, subsequent `QUERY_STATE` calls fail background FGS start and silently degrade to `UNKNOWN`.
- **Recommendation:** Persist armed state (and target disarm deadline) on disk (e.g., DataStore/SharedPreferences), restore it on service restart/query, and handle cold `QUERY_STATE` safely without requiring a disallowed background FGS launch.

### 20. Wear HR classifier ignores `HeartRateAccuracy.sensorStatus` and checks movement before `MIN_HR_SAMPLES`
- **Impact / Area:** High — REM Gate Accuracy (`:wear`, `:core:wrist`)
- **Status:** ✅ Done in `387da96`
- **Files:**
  - `wear/src/main/kotlin/dev/zen/wear/WristNightService.kt:166-168`
  - `core/wrist/src/main/kotlin/dev/zen/core/wrist/WristRemClassifier.kt:34-36`
- **Problem:** `WristNightService` ingests heart-rate samples regardless of `HeartRateAccuracy.sensorStatus` (off-wrist or unreliable readings inflate standard deviation and trigger false `FIRE_NOW` REM cues), and `WristRemClassifier` evaluates movement before checking `MIN_HR_SAMPLES` (bumping an unworn watch produces `DEFER` instead of `UNKNOWN`).
- **Recommendation:** Filter out `NO_CONTACT`/`UNRELIABLE` HR samples in `WristNightService` and enforce `hrSamples.size >= MIN_HR_SAMPLES` before movement classification in `WristRemClassifier`.

### 21. Cold-start watch taps drop as `IGNORED` and lack WakeLock
- **Impact / Area:** High — Watch Interaction Reliability (`:app`, `:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `9570523`
- **Files:**
  - `app/src/main/kotlin/dev/zen/app/wrist/ZenWristListenerService.kt:38-44`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/LiminalWristTapHandler.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SequenceWristTapHandler.kt`
- **Problem:** Neither `LiminalWristTapHandler` nor `SequenceWristTapHandler` invokes `restoreIfNeeded()` when the phone process was cold-started by a Wearable Data Layer message, so overnight bookmarks or mala taps are dropped as `IGNORED`. `ZenWristListenerService.onMessageReceived` also returns without holding a WakeLock across async processing.
- **Recommendation:** Call `controller.restoreIfNeeded()` inside both wrist tap handlers before dispatching taps, and hold a bounded `PARTIAL_WAKE_LOCK` in `ZenWristListenerService` until message handling completes.

### 22. Watch tap during `CONDITIONING` logs bogus bookmarks
- **Impact / Area:** High — Overnight Log Accuracy (`:feature:liminal`)
- **Status:** ✅ Done in `cab8204`; the watch's label for such a tap made truthful in `b84a4c0`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/domain/LiminalTimeline.kt:199-203`
- **Problem:** Unlike phone `NightViewModel`, `LiminalTimeline` does not reject `NightPhase.CONDITIONING` when receiving a wrist tap, recording accidental bookmarks during the pre-sleep conditioning phase.
- **Recommendation:** Reject/ignore bookmark taps while `phase == NightPhase.CONDITIONING` inside `LiminalTimeline` (matching phone tap behavior) and add a domain unit test.

### 23. Wear OS night ergonomics: missing Ongoing Activity / Ambient mode / `POST_NOTIFICATIONS`, single-tap disarm, unexpiring banners, bright launch theme, fixed padding
- **Impact / Area:** High — Watch Dark-Room UX & Wear Compliance (`:wear`)
- **Status:** ✅ Done in `005a75b` and `6e1dca3`
- **Files:**
  - `wear/src/main/kotlin/dev/zen/wear/WristActivity.kt:43-124`
- **Problem:** Watch UI lacks an Ongoing Activity / Ambient mode / `POST_NOTIFICATIONS` request (returning to the watch face well before 4 AM), uses an easily brushed single-tap disarm button and full-screen single-tap bookmark, never clears stale `lastTap`/`unreachable` messages, launches with `Theme.DeviceDefault` (risking a bright white flash), and uses fixed phone padding on round screens.
- **Recommendation:** Request `POST_NOTIFICATIONS` on Android 13+, bind an Ongoing Activity + Ambient support for active nights, require hold-to-disarm, expire stale status banners, switch the launch theme to pure black (`#000000`), and apply rotary/round-screen inset padding.

### 24. Last `OpenHorizon` stage's Bell Chip is a dead control
- **Impact / Area:** High — Feature Correctness (`:feature:sequences`)
- **Status:** ✅ Done in `52f168f`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/SequenceEditorUiState.kt:53-55`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/domain/SessionTimeline.kt:35, 318`
- **Problem:** `isFinalBellStage` returns `false` for `OpenHorizon` (e.g., *Paravastha* in the flagship *Kriya Sadhana* template), so tapping its Bell Chip edits `stages.last().endBell` while `SessionTimeline` unconditionally plays `finalBell` when completing the last stage—making the Bell Chip silently ineffective.
- **Recommendation:** Either treat any final stage (including `OpenHorizon`) as editing `finalBell` in `SequenceEditorUiState`, or clearly bind/hide the stage bell chip vs. the sequence `finalBell` control so editor UI matches playback behavior.

### 25. `StartDepthSheet` has no vertical scroll, pushing `Start` off-screen
- **Impact / Area:** High — Usability / Flow Blocker (`:feature:sequences`)
- **Status:** ✅ Done in `78e5552`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/start/StartDepthSheet.kt:80-135`
- **Problem:** `StartDepthSheet` lays out options in a non-scrolling `Column`. On compact screens, multi-stage Sadhana plans, or 200% font scale, the **Start** button is pushed below the viewport and becomes unreachable.
- **Recommendation:** Add `.verticalScroll(rememberScrollState())` (or keep **Start** pinned in a fixed sheet footer above a scrollable body).

### 26. Missing pre-start stream-volume-changed / muted warnings and live charging-on-bedding updates
- **Impact / Area:** High — Audio & Thermal Pre-Flight Safety (`:feature:liminal`, `:feature:sequences`)
- **Status:** ✅ Done in `7e27864` (night setup) and `cdb1624` (Sequences)
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/setup/NightSetupScreen.kt`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/setup/NightSetupViewModel.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/list/SequencesListScreen.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/start/StartDepthSheet.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/session/SessionScreen.kt`
- **Problem:** `NightSetupScreen` never warns when the selected profile's audio stream volume has been muted or changed since calibration (violating Plan 0002 §3.2) and does not dynamically update the charging-on-bedding warning when plugging/unplugging on that screen. In Sequences, only Settings and `BellSheet` show a muted-stream warning—not `SequencesListScreen`, `StartDepthSheet`, or `SessionScreen`.
- **Recommendation:** Surface calibrated-vs-current stream volume drift/mute warnings in `NightSetupScreen`, observe live charging broadcasts in `NightSetupViewModel`, and display muted-stream indicators in `SequencesListScreen` / `StartDepthSheet` / `SessionScreen`.

### 27. Stream-volume step bugs on Acoustic Profile & Calibration screens + hardware volume keys not targeting `STREAM_ALARM`
- **Impact / Area:** High — Calibration Accuracy (`:feature:liminal`)
- **Status:** ✅ Done in `7b52407`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/profile/AcousticProfileViewModel.kt:80-88`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/calibration/CalibrationViewModel.kt:85-88`
- **Problem:** `AcousticProfileViewModel` reads `AudioOutput.ALARM` before Room emits, comparing `MEDIA` profiles against the wrong stream on open. `CalibrationViewModel` returns early on initial `ON_RESUME` when `profile.value == null` (hiding `"Now: step X of Y"`), while physical volume buttons default to Ring/Media instead of `STREAM_ALARM` and do not refresh the displayed step live.
- **Recommendation:** Refresh stream step whenever Room emits the loaded profile in both ViewModels, set `volumeControlStream = AudioManager.STREAM_ALARM` (or the profile's target stream) during calibration, and listen for live volume changes (`VOLUME_CHANGED_ACTION` / content observer).

### 28. TalkBack *Delete* custom action attached to wrong semantics node in `DeletableRow`
- **Impact / Area:** High — Accessibility (`:core:designsystem`)
- **Status:** ✅ Done in `44ec479`
- **Files:**
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/DeletableRow.kt:80-98`
- **Problem:** `customActions = [Delete]` is placed on the outer unmerged `SwipeToDismissBox` rather than the inner row `Box`. On `NightHistoryScreen`, TalkBack focuses the child `combinedClickable` node and misses the *Delete* custom action (seeing only `OnLongClick("Delete")` which opens a menu). On `HistoryScreen`, neither container merges descendants, so TalkBack traverses individual `Text` leaves without any *Delete* action.
- **Recommendation:** Move `customActions` onto the inner row `Box`, merge descendants (`semantics(mergeDescendants = true)`) when `onClick == null`, and align `onLongClickLabel` with what long-press actually opens (e.g., row options vs. direct delete).

### 29. `BellPlayerImpl` native `MediaPlayer` leak on cancellation during `createVoice()` and mid-fade-in stop volume spike
- **Impact / Area:** High — Native Resource Leak & Audio Glitch (`:core:audio`)
- **Status:** ✅ Done in `c0c6673`
- **Files:**
  - `core/audio/src/main/kotlin/dev/zen/core/audio/BellPlayer.kt:134-152`
- **Problem:** Cancelling a bell coroutine during `withContext(ioDispatcher) { createVoice(...) }` leaks the newly prepared native `MediaPlayer`, and stopping during `fadeInMs` initializes the fade-out from full target `gain` rather than the current attenuated volume, causing an audible jump.
- **Recommendation:** Wrap `createVoice` creation/registration in non-cancellable or `try/finally` disposal cleanup when cancelled before handoff, and ramp fade-out from the current interpolated gain.

### 30. Stale R8 / ProGuard verification (last verified at M6)
- **Impact / Area:** High — Release Readiness (`:app`)
- **Status:** ✅ Audited in `72b34c7` (no keeps missing; both release builds pass; not yet run on hardware)
- **Files:**
  - `app/proguard-rules.pro:1-9`
- **Problem:** R8 rules were last verified at milestone M6—prior to Liminal, Wear Data Layer, Health Connect, Voice Recall, and Repeat stages. Serialization, reflection, Health Connect, or Wearable Data Layer classes may be stripped in release builds.
- **Recommendation:** Run `./gradlew :app:assembleRelease :wear:assembleRelease` after updating `:wear` signing/R8 config, audit keep rules for Kotlin serialization / Wearable / Health Connect, and run an end-to-end smoke test on hardware.

---

## Tier 3 — Medium Impact: State Races, UX Safety & Accessibility (`#31`–`#52`)

### 31. Opening Night B while Night A's delete is pending strands Night A's commit and replays the Undo snackbar on Back
- **Impact / Area:** Medium — Deletion State & Navigation (`:feature:liminal`)
- **Status:** ✅ Done in `44ec479`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/history/NightHistoryScreen.kt:81-87, 133`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/navigation/LiminalNavigation.kt:116-122`
- **Problem:** Tapping Night B while Night A's Undo snackbar is visible leaves `NightHistoryViewModel` alive on the back stack while cancelling `DeletedRecordSnackbar`'s `LaunchedEffect` before timeout. Night A remains uncommitted (and reappears if the app is killed while viewing Night B), and navigating Back replays the old Undo snackbar.
- **Recommendation:** Flush `viewModel.commitDelete()` inside `onOpenNight` before navigating forward to Night Summary.

### 32. `PendingDeletion` snackbar dismissal vs. second delete race can commit or undo the wrong row
- **Impact / Area:** Medium — Deletion Concurrency (`:core:common`, `:core:designsystem`)
- **Status:** ✅ Done in `44ec479`
- **Files:**
  - `core/common/src/main/kotlin/dev/zen/core/common/PendingDeletion.kt:39-46`
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/DeletableRow.kt:120-136`
- **Problem:** `commitPending()` and `undo()` take no record `id`. If Snackbar 1 times out and resumes with `SnackbarResult.Dismissed` in the same frame that `request(2)` runs (`request(2)` commits `1` and sets `pending = 2`), Snackbar 1's timeout callback commits row `2` immediately, silently dropping row `2`'s Undo window.
- **Recommendation:** Add ID-scoped `undo(id: Long)` / `commitPending(id: Long)` overloads that only mutate state when `pending == id` (keeping parameterless `commitPending()` for ViewModel `onCleared`), and pass `id` from `DeletedRecordSnackbar`.

### 33. Acoustic Profile deletes permanently on a single tap with no confirmation or Undo
- **Impact / Area:** Medium — Accidental Data Loss (`:feature:liminal`)
- **Status:** ✅ Done in `5e443c3`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/profile/AcousticProfileScreen.kt:242-246`
- **Problem:** Tapping delete on a calibrated room/device acoustic profile removes it immediately without confirmation or Undo, forcing full recalibration on an accidental tap.
- **Recommendation:** Add a confirmation dialog or `PendingDeletion`-backed Undo before deleting an acoustic profile.

### 34. `SequencesListScreen` delete/undo snackbar keyed on `String?` name instead of ID/token
- **Impact / Area:** Medium — Deletion / Undo UI (`:feature:sequences`)
- **Status:** ✅ Done in `98eb8c1`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/list/SequencesListScreen.kt:109-122`
- **Problem:** `LaunchedEffect(deletedName)` keys on the sequence display name string. Deleting two identically named sequences prevents the second snackbar from resetting/re-keying, and navigating back later can replay a stale snackbar.
- **Recommendation:** Key the snackbar effect on a unique deletion token/ID (matching `DeletedRecordSnackbar`) rather than `deletedName`.

### 35. Process death while editing a new sequence creates duplicates (`saved.id` not persisted to `SavedStateHandle`)
- **Impact / Area:** Medium — State Restoration (`:feature:sequences`)
- **Status:** ✅ Done in `5488f02`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/SequenceEditorViewModel.kt:305-324`
- **Problem:** After inserting a newly created sequence into Room, `saved.id` is never written back into `savedStateHandle[ARG_SEQUENCE_ID]`, so process death/recreation treats the editor as a brand-new blank sequence or inserts duplicates on subsequent saves.
- **Recommendation:** Write `savedStateHandle[ARG_SEQUENCE_ID] = saved.id` immediately after the first insert succeeds.

### 36. `NightSummaryViewModel.onTagToggled()` races with 500 ms `noteSaveJob`, overwriting tags
- **Impact / Area:** Medium — Journal Persistence (`:feature:liminal`)
- **Status:** ✅ Done in `a14ff12`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/summary/NightSummaryViewModel.kt:232-247`
- **Problem:** `onTagToggled()` does not cancel a queued `noteSaveJob`, so typing a dream note and toggling an outcome chip within 500 ms can overwrite the tag update.
- **Recommendation:** Cancel/flush pending `noteSaveJob` or persist notes and tags via separate fields / serialized single-writer state updates.

### 37. Health Connect `refreshHealth()` no-ops when `StateFlow` is already `GRANTED`
- **Impact / Area:** Medium — Health Connect Sync (`:feature:liminal`)
- **Status:** ✅ Done in `48ec177`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/summary/NightSummaryViewModel.kt:258-260`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/insights/InsightsViewModel.kt:102-104`
- **Problem:** Returning from Fitbit or another Health Connect writer triggers `refreshHealth()`, which assigns `GRANTED` to a `StateFlow` already holding `GRANTED`—so `StateFlow` equality suppression prevents re-querying newly synced sleep stages.
- **Recommendation:** Trigger the Health Connect sleep-stage fetch directly (or increment a refresh trigger) inside `refreshHealth()` whenever permission is `GRANTED`.

### 38. Sweet-spot adopt silently clamps `cueBoostDb` (`-1..+6 dB`) while claiming unclamped dB was saved
- **Impact / Area:** Medium — UI Truthfulness (`:feature:liminal`)
- **Status:** ✅ Done in `b93237b`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/summary/NightSummaryScreen.kt:361-367`
- **Problem:** Adopting a recommended sweet-spot boost silently clamps `cueBoostDb` to `[-1, +6] dB` while the confirmation copy reports the unclamped dB value as saved.
- **Recommendation:** Compute and display the clamped `cueBoostDb` value (and note when capped to `−1..+6 dB`) consistently in both the CTA and confirmation text.

### 39. `syncWave()` races with stage-end bell haptics / Jyoti swell on shared vibrator
- **Impact / Area:** Medium — Haptic Cue Delivery (`:feature:sequences`)
- **Status:** ✅ Done in `a4e6734`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionControllerImpl.kt:143-146, 171-180`
- **Problem:** `ring(bell)` is invoked before `syncWave()`. Leaving a haptic wave stage calls `wavePlayer.stop()` → `haptics.cancel()` on the shared vibrator right after the stage-end bell starts, potentially cancelling the bell's vibration or Jyoti swell.
- **Recommendation:** Call `syncWave()` before `ring(bell)` on stage transitions so stopping the outgoing wave cannot cancel the transition bell's haptics.

### 40. `autoCountFromWave` + slightly early manual tap (or overdue alarm) double-counts a breath
- **Impact / Area:** Medium — Breath Counter Accuracy (`:feature:sequences`)
- **Status:** ✅ Done in `a7dec1b`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/domain/SessionTimeline.kt:243-252`
- **Problem:** In `autoCountFromWave` stages, a manual tap just before a wave cycle boundary (or during an overdue alarm) does not coalesce with or suppress the imminent `WAVE_CYCLE` bead increment, counting one breath twice.
- **Recommendation:** Track the last manual tap / cycle index or add a short refractory window around wave cycle completion so manual + auto-wave increments cannot double-count the same cycle.

### 41. `SessionControllerImpl.onAlarm()` reads `waveHaptics` from pre-transition stage
- **Impact / Area:** Medium — Stage Transition State (`:feature:sequences`)
- **Status:** ✅ Done in `a4e6734`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionControllerImpl.kt:161`
- **Problem:** `onAlarm()` inspects `waveHaptics` before calling `advanceDueTransitions()`, mis-gating bead ticks when recovering across stage boundaries after Doze.
- **Recommendation:** Advance due transitions first and evaluate `waveHaptics` against the post-transition active stage.

### 42. Editor Undo grouping mismatches (`moveStage`, `setStageSpec`, `StageSpecSheet`)
- **Impact / Area:** Medium — Editor Undo Ergonomics (`:feature:sequences`)
- **Status:** ✅ Done in `cdfb357`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/SequenceEditorViewModel.kt:126, 136`
- **Problem:** `moveStage()` passes `group = null` (so dragging one stage across 5 slots creates 5 separate Undo entries), whereas `setStageSpec()` shares one group across different edits in a sheet (coalescing unrelated actions like edit + delete within 1 s). Additionally, `StageSpecSheet`'s Undo button taps global history and can silently undo changes to other stages behind the sheet.
- **Recommendation:** Group drag reorder gestures cleanly by drag ID/gesture, scope `setStageSpec` coalescing per property/field rather than entire sheet actions, and disable or scope Undo while editing an individual stage sheet.

### 43. `HoldToConfirmButton` can still confirm if disabled mid-hold
- **Impact / Area:** Medium — Safety Control Guard (`:core:designsystem`)
- **Status:** ✅ Done in `3427758`
- **Files:**
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/HoldToConfirmButton.kt:104-127`
- **Problem:** `holdJob` is launched on `rememberCoroutineScope()` without `try/finally` around `waitForUpOrCancellation()`, allowing a hold to still fire confirmation if `enabled` flips to `false` mid-gesture.
- **Recommendation:** Wrap hold tracking in `try/finally` to reset progress cleanly and re-verify `enabled` before invoking `onConfirm`.

### 44. Window effects clobber across screen transitions & don't re-hide system bars on `ON_RESUME`
- **Impact / Area:** Medium — Dark-Room Window Hygiene (`:core:designsystem`)
- **Status:** ✅ Done in `e4764d4`
- **Files:**
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/WindowEffects.kt:21-52`
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/ZeroPhotonVeil.kt:84-113`
- **Problem:** `onDispose` unconditionally resets `keepScreenOn`, immersive system bars, and window brightness, racing with an incoming screen's `SideEffect`/`LaunchedEffect` during navigation transitions. `ImmersiveModeEffect` also does not re-hide system bars when returning on `Lifecycle.Event.ON_RESUME`.
- **Recommendation:** Reference-count or centralize active window overrides (screen-on, brightness, immersive bars) so an outgoing screen cannot reset an incoming screen's desired flags, and re-apply immersive bars on `ON_RESUME`.

### 45. `MainActivity.pendingStart` lost on rotation during `POST_NOTIFICATIONS` prompt
- **Impact / Area:** Medium — First-Run Start Flow (`:app`)
- **Status:** ✅ Done in `2cedb97`
- **Files:**
  - `app/src/main/kotlin/dev/zen/app/MainActivity.kt:67-73`
- **Problem:** `pendingStart` is kept in an ordinary unsaved `Activity` field while the system `POST_NOTIFICATIONS` dialog is visible; rotating the device drops the queued start action.
- **Recommendation:** Persist `pendingStart` in `SavedStateHandle` or `onSaveInstanceState` / `rememberSaveable`.

### 46. Unordered `QUERY_STATE` / `STOP_SAMPLING` sends & uptime-based `delay(12h)` disarm on watch
- **Impact / Area:** Medium — Wear Communication & Timeout (`:feature:liminal`, `:wear`)
- **Status:** ✅ Done in `e71b94d`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/PixelWatchRemGate.kt:31-68`
  - `wear/src/main/kotlin/dev/zen/wear/WristNightService.kt:84-87`
- **Problem:** `PixelWatchRemGate` launches `QUERY_STATE` and `STOP_SAMPLING` messages without serialization, allowing out-of-order delivery across slow Bluetooth hops. On the watch, `WristNightService` enforces its 12-hour safety auto-disarm with `delay(12h)` (`uptimeMillis`), which pauses during Doze and stays armed well beyond 12 wall-clock hours.
- **Recommendation:** Serialize `PixelWatchRemGate` commands through a sequential queue/mutex, and back the 12-hour disarm deadline with `AlarmManager` or wall-clock `elapsedRealtime` checks rather than `delay()`.

### 47. Wrist taps also vibrate the phone on the mattress/nightstand
- **Impact / Area:** Medium — Sleep Hygiene (`:feature:liminal`, `:feature:sequences`)
- **Status:** ✅ Done in `71f73c9`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/LiminalWristTapHandler.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SequenceWristTapHandler.kt`
- **Problem:** Watch taps delegate directly to `controller.tap()` / `recordCountTap()`, triggering phone-side haptics that buzz the phone on the nightstand or mattress alongside the watch feedback.
- **Recommendation:** Support a cue/feedback origin parameter (`fromWatch = true` or `triggerPhoneHaptic = false`) so wrist-initiated taps vibrate only on the watch.

### 48. `ZeroPhotonVeil` does not hide underlying controls from TalkBack
- **Impact / Area:** Medium — Accessibility (`:core:designsystem`)
- **Status:** ✅ Done in `3fa82f8`
- **Files:**
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/ZeroPhotonVeil.kt:53-79`
- **Problem:** When the veil is engaged, TalkBack can still traverse and activate invisible Pause/Skip/End buttons underneath the overlay.
- **Recommendation:** Mark underlying content `invisibleToUser()` / `hideFromAccessibility()` (or exclude it from semantics traversal) whenever the veil is active, exposing only the wake surface to TalkBack.

### 49. TalkBack & control defects in `SettingsSwitchRow`, volume slider, and `DurationPicker`
- **Impact / Area:** Medium — Accessibility (`:app`, `:core:designsystem`)
- **Status:** ✅ Done in `f27b62d`
- **Files:**
  - `app/src/main/kotlin/dev/zen/app/ui/settings/SettingsScreen.kt:476-515`
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/DurationPicker.kt:73-96`
- **Problem:** `SettingsSwitchRow` does not merge row/switch semantics or make the entire row `toggleable`, and the bell volume `Slider` lacks `contentDescription`/`stateDescription`. In `DurationPicker`, step buttons disable prematurely near bounds (e.g., `-5 s` disabled at `12 s` when minimum is `10 s`, preventing clamping down to `10 s`) and lack polite live-region announcements.
- **Recommendation:** Make `SettingsSwitchRow` a single merged `Modifier.toggleable` target, add semantic labels/state descriptions to the volume slider, allow `DurationPicker` step buttons whenever `current != min`/`max` (clamping to the bound), and attach `liveRegion = LiveRegionMode.Polite` to the readout.

### 50. 200% font-scale layout crushes
- **Impact / Area:** Medium — Dynamic Type / Accessibility (`:feature:sequences`)
- **Status:** ✅ Done in `f1f8936`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/EditorSheets.kt:444-465`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/SequenceEditorScreen.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/start/StartDepthSheet.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/summary/SessionSummaryScreen.kt`
- **Problem:** At 200% font scaling, `DepthCountRow`, 3-option `SingleChoiceSegmentedButtonRow`s (in `PranicWaveEditor` and `StartDepthSheet`), `SequenceEditorScreen`'s `TopAppBar`, and `SessionSummaryScreen`'s `timerHero` (which uses plain `Text` instead of `FittedReadout`) clip, wrap awkwardly, or collide.
- **Recommendation:** Switch `timerHero` to `FittedReadout`, allow wrapping/FlowRow/vertical fallback at large font scales in segmented rows and `DepthCountRow`, and test all sequence screens under `fontScale = 2.0f`.

### 51. Settings scope clarity & feature discoverability gaps
- **Impact / Area:** Medium — Information Architecture & UX Clarity (`:app`, `:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `bcc7fc0` (Settings scope, Dim After), `c548f30` (return banner) and `fe37f19` (Insights card, watch pointer); Start-vs-depth kept as designed
- **Files:**
  - `app/src/main/kotlin/dev/zen/app/ui/settings/SettingsScreen.kt`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/setup/NightSetupScreen.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/list/SequencesListScreen.kt`
- **Problem:** `SettingsScreen` does not clarify that *Keep Screen On* is ignored by Liminal (always on) and *Audio Output / Bell Volume* apply only to Sequences; *Dim After* stays enabled even when the veil is off; `defaultStageBell` and `defaultFinalBell` exist in DataStore with no Settings UI. Meanwhile, Pixel Watch setup is buried at the bottom of Liminal *Plan tonight* (hidden from Sequences-only users), Insights is unreachable from Home or Sequences, tapping `Start` behaves inconsistently between List (starts *Daily* immediately) and Editor (opens `StartDepthSheet`), and `SequencesListScreen` lacks an active-session return banner.
- **Recommendation:** Label feature scope explicitly in Settings, disable *Dim After* when Veil is off, either expose or remove `defaultStageBell`/`defaultFinalBell`, add discoverable entry points for Watch setup and Insights, harmonize Start-vs-Depth behavior, and show a return banner when a session is active.

### 52. `DeletableRow` swipe background (`errorContainer`) always drawn at rest
- **Impact / Area:** Medium — Visual Polish (`:core:designsystem`)
- **Status:** ✅ Done in `44ec479`
- **Files:**
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/DeletableRow.kt:67-79`
- **Problem:** `backgroundContent` unconditionally paints `errorContainer` and the delete icon behind every card even when `swipe.dismissDirection == SwipeToDismissBoxValue.Settled`, causing a subtle 1 px red corner halo on dark surfaces and red flashes during `animateItem()` transitions.
- **Recommendation:** Render the `errorContainer` fill and delete icon only when `swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart`.

---

## Tier 4 — Low Impact: Edge-Case Hardening, Polish & Test Coverage (`#53`–`#60`)

### 53. `RoundsExpander` unbounded expansion cap (allows 48k+ stages serialized to DataStore)
- **Impact / Area:** Low — Input Bounds / Performance (`:feature:sequences`)
- **Status:** ✅ Done in `8cfffff` (enforced in the editor; not at sit start)
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/domain/Rounds.kt`
- **Problem:** Combining maximum bounds across nested rounds and stages permits `RoundsExpander` to emit 48,000+ flattened runtime stages serialized into DataStore.
- **Recommendation:** Enforce an explicit maximum expanded-stage cap (and surface validation in the editor) well below binder/DataStore bloat thresholds.

### 54. Live Summary (`floor`) vs. History (`roundToInt`) 1-second duration discrepancy
- **Impact / Area:** Low — Display Consistency (`:feature:sequences`)
- **Status:** ✅ Done in `72bdbc1`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/summary/SessionSummaryScreen.kt`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/history/HistoryScreen.kt`
- **Problem:** Session Summary and History round fractional sit durations differently (`floor` vs. `roundToInt`), causing a 1-second difference for the exact same completed sit.
- **Recommendation:** Share a single duration-rounding helper across Summary and History displays.

### 55. `SequenceMappers.kt` omits `.sanitized()` on loaded `StageSpec.Count`
- **Impact / Area:** Low — Defensive Mapping (`:feature:sequences`)
- **Status:** ✅ Done in `e010179`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/data/SequenceMappers.kt`
- **Problem:** Unlike editor mutations, mapping stored entities to `StageSpec.Count` does not pass through `.sanitized()`, allowing malformed legacy or imported counts through unnormalized.
- **Recommendation:** Apply `.sanitized()` consistently when hydrating `StageSpec.Count` in `SequenceMappers.kt`.

### 56. `SessionNotifications.postCompletion` lacks untitled fallback and fires on manual `ENDED_EARLY`
- **Impact / Area:** Low — Notification Hygiene (`:feature:sequences`)
- **Status:** ✅ Done in `667044f`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionNotifications.kt`
- **Problem:** Completion notifications can display an empty sequence title instead of an untitled fallback, and fire even when the user manually ended the sit early (`ENDED_EARLY`).
- **Recommendation:** Fall back to `R.string.session_untitled` on blank names and skip completion notifications when `endedEarly == true`.

### 57. Rotating during `BellSheet` preview leaks audio playback
- **Impact / Area:** Low — Audio Cleanup (`:feature:sequences`)
- **Status:** ✅ Done in `2abf080`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/EditorSheets.kt`
- **Problem:** Rotating the device while a bell preview is playing inside `BellSheet` disposes/recreates the UI without stopping the active bell preview.
- **Recommendation:** Stop preview playback cleanly in `DisposableEffect` or bind preview playback lifecycle to the owning ViewModel / explicit stop call.

### 58. Repeat stage (`RoundsSpecEditor`) UX friction
- **Impact / Area:** Low — Editor Usability (`:feature:sequences`)
- **Status:** ✅ Done in `2adeeb5`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/domain/Rounds.kt:20-21`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/editor/EditorSheets.kt`
- **Problem:** `RoundsRules.STEP_PRESETS` and `REST_PRESETS` are defined in domain rules but never rendered in the editor; 5 s stepper snapping prevents configuring 2–4 s steps and makes multi-minute steps tedious; `stepBell` has no preview button.
- **Recommendation:** Render `STEP_PRESETS` / `REST_PRESETS` chips, support finer/adaptive step increments, and add a bell preview button for `stepBell`.

### 59. Minor `DeletableRow` consistency polish
- **Impact / Area:** Low — Interaction & Test Hygiene (`:core:designsystem`, `:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `44ec479`
- **Files:**
  - `core/designsystem/src/main/kotlin/dev/zen/core/designsystem/component/DeletableRow.kt:96`
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/ui/history/HistoryScreen.kt:136`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/history/NightHistoryScreen.kt:135`
- **Problem:** `detectTapGestures(onLongPress = ...)` on Sit History (`onClick == null`) does not trigger `HapticFeedbackType.LongPress` (unlike `combinedClickable` on Night History), and `NightHistoryScreen` passes `testTag` via `contentModifier` while `HistoryScreen` puts it inside `HistoryRow`'s `Card`.
- **Recommendation:** Invoke `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.LongPress)` in `onLongPress`, and pass row `testTag` consistently via `contentModifier`.

### 60. Targeted regression & integration test blind spots
- **Impact / Area:** Low — Verification Coverage (All Modules)
- **Status:** ✅ Sub-items 1–3 done in `44ec479`; 4 in `ac679e6`; 5 in `b869c74`; 6 in `9570523`. Every Batch 3 fix carries its own regression tests (see each item's commit)
- **Files:**
  - `core/designsystem/src/test/kotlin/...`
  - `feature/sequences/src/test/kotlin/dev/zen/feature/sequences/ui/summary/SummaryAndHistoryScreenTest.kt`
  - `feature/liminal/src/test/kotlin/dev/zen/feature/liminal/ui/NightScreensTest.kt`
- **Problem:** Unit and Compose tests currently miss several high-risk flows verified only against static snapshots:
  1. Stateful `DeletableRow` + ViewModel Compose test verifying swipe left → disappears → tap Undo → reappears and stays visible.
  2. Direct TalkBack custom-action (`Delete`) semantics check on the focused row node in `HistoryScreen` and `NightHistoryScreen`.
  3. ViewModel consecutive-delete test + Room DAO `SessionHistoryRepositoryImpl.delete(id)` integration test.
  4. Service restart during `SessionService.ringOut()` / `LiminalService.finish()` and cold-start `ACTION_END`.
  5. Sequence Editor Undo test asserting `EditorHeader` and `StageRow` text fields actually revert visually.
  6. Cold-start watch tap restoration test (`LiminalWristTapHandler` / `SequenceWristTapHandler`).
- **Recommendation:** Add these targeted regression tests alongside each corresponding batch of fixes.

---

## Batch 4 — Follow-ups Deferred From Batches 1–3 (`#61`–`#67`)

Found while fixing Batches 1–3 and set aside as minor. Ordered by impact.

### 61. A Start in a fresh process, before the restore initializer runs, overwrites the saved practice
- **Impact / Area:** Medium — Data Loss (`:feature:sequences`, `:feature:liminal`)
- **Status:** ✅ Done in `93065bd`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionControllerImpl.kt`
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/session/LiminalControllerImpl.kt`
- **Problem:** The coordinator hydrates the saved practice's claim from disk, so a `start()` of the same type before `restoreIfNeeded()` passes `tryAcquire`, sees no session in memory and commits a new one over the snapshot. The saved sit or night is never logged, and a night's orphan-memo sweep deletes its voice memos.
- **Recommendation:** Restore before starting, as `onAlarm` already does.

### 62. The next stage's vibrating wave can replace the transition bell's *Jyoti-safe* swell
- **Impact / Area:** Low — Eyes-Closed Haptics (`:feature:sequences`)
- **Status:** ✅ Done in `6ce0f9d`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionControllerImpl.kt`
- **Problem:** Since `#39`, the outgoing wave is stopped before the bell rings, but `syncWave()` also starts the incoming stage's vibrating wave there, so its first pulse can cancel the bell's swell on the shared vibrator.
- **Recommendation:** Hold the incoming wave's haptics until the bell's swell has played.

### 63. A sequence saved over the 1,000-stage cap still plays in full
- **Impact / Area:** Low — Input Bounds / Performance (`:feature:sequences`)
- **Status:** ✅ Done in `4b09867`
- **Files:**
  - `feature/sequences/src/main/kotlin/dev/zen/feature/sequences/session/SessionControllerImpl.kt`
- **Problem:** `#53` stops the editor from growing a sit past `SequenceRules.PLAYED_STAGES_MAX`, but a sequence saved before then is unrolled in full at Start and its whole plan is re-encoded into the snapshot on every commit.
- **Recommendation:** Refuse or truncate an over-cap plan at Start, and say so.

### 64. A practice that starts and finishes during the previous one's wind-down skips its own
- **Impact / Area:** Low — Theoretical Service Lifecycle (`:core:common`)
- **Status:** ✅ Done in `efc7200`
- **Files:**
  - `core/common/src/main/kotlin/dev/zen/core/common/PracticeServiceLifecycle.kt`
- **Problem:** While a finished practice winds down, a second finished practice is ignored. If one started and finished between two collections, its closing sound is cut short when the first wind-down stops the service.
- **Recommendation:** Restart the wind-down for a different finished practice.

### 65. The phone's 15 s wrist-message wake-lock ceiling is untested
- **Impact / Area:** Low — Test Coverage (`:app`)
- **Status:** ✅ Done in `15e5a14` (the helper's ceiling; the service's 15 s constant itself is not driven by a test)
- **Files:**
  - `app/src/main/kotlin/dev/zen/app/wrist/ZenWristListenerService.kt`
- **Problem:** Nothing checks that a wrist message's handling holds its wake lock for at most `HANDLING_MAX_MS`.
- **Recommendation:** Cover the ceiling with a test.

### 66. Conditioning taps are guarded twice
- **Impact / Area:** Low — Cleanup (`:feature:liminal`)
- **Status:** ✅ Done in `7d95feb`
- **Files:**
  - `feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/night/NightViewModel.kt`
- **Problem:** `NightViewModel.tap()` drops a tap during conditioning, which `LiminalTimeline.tap` already refuses since `#22`.
- **Recommendation:** Keep the one guard in the timeline.

### 67. Redundant `@param:` target warning in `StreamVolumes.kt`
- **Impact / Area:** Low — Build Hygiene (`:core:audio`)
- **Status:** ✅ Done in `d9d7665`
- **Files:**
  - `core/audio/src/main/kotlin/dev/zen/core/audio/StreamVolumes.kt`
- **Problem:** The compiler warns that a `@param:` use-site target is redundant.
- **Recommendation:** Drop it.

Kept deferred, by ruling: an `AlarmManager` wake for the watch's disarm deadline (`#46`), a Hilt test harness to drive `MainActivity` (`#45`), and phone/watch version skew.

---

## Suggested Execution Batches

1. **Batch 1 — Critical Correctness & Data Safety (`#1`–`#8`, `#28`, `#31`, `#32`, `#52`, `#59`, plus core test additions from `#60`):**
   - `DeletableRow` state/TalkBack/background/haptic fixes + `PendingDeletion` ID scoping + `NightHistoryScreen` commit-before-open
   - `SessionService` & `LiminalService` finish/ring-out cancellation & cold `ACTION_END`
   - `SequenceEditorScreen` Undo text-field sync
   - `data_extraction_rules.xml` WAL backup fix
   - `ActivePracticeCoordinatorImpl` + `restoreIfNeeded` race fixes
   - `:wear` release signing/R8, `WristVibes` `USAGE_ALARM`, and `WristNightService` FGS crash guard
2. **Batch 2 — Overnight & Eyes-Closed Reliability (`#9`–`#23`, `#29`):**
   - `ZeroPhotonVeil` hold pause/TalkBack hiding + `BackHandler` on Session & Night screens
   - `NightViewModel` conditioning-only ticker + serialized memo start/stop + haptic-after-start
   - `LiminalTimeline.bookmark()` stillness fix + reject `CONDITIONING` taps
   - `VoiceMemoRow` scrub/delete safety + `ON_STOP` / audio focus
   - `PranicWavePlayer`, `BellPlayer`, `AlarmClockSchedulerImpl`, and `WakeLockScheduler` hardening
   - Wear charger check, `HeartRateAccuracy` filtering, persisted arming, cold watch-tap restore, and night ergonomics
3. **Batch 3 — UX, Calibration, Discoverability, Accessibility & Release Verification (`#24`–`#27`, `#30`, `#33`–`#58`, remaining `#60`):**
   - `StartDepthSheet` scroll, last `OpenHorizon` bell chip rule, editor ID/Undo grouping, `SequencesListScreen` ID-keyed snackbar
   - Pre-bed stream-volume & live charging warnings, Acoustic Profile & Calibration live `STREAM_ALARM` step sync, profile delete confirmation
   - `NightSummary` tag/note race, sweet-spot clamp accuracy, Health Connect `ON_RESUME` refresh
   - Settings scope clarity, 200% font scaling, `DurationPicker` / `SettingsSwitchRow` / `HoldToConfirmButton` / `WindowEffects` fixes, Wear polish, and full `:app:assembleRelease` + `:wear:assembleRelease` R8 verification
4. **Batch 4 — Follow-ups (`#61`–`#67`):** the minors deferred while fixing Batches 1–3.
