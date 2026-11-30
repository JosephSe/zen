# Plan 0001 Deviations Log

This document records unavoidable toolchain, API, and library adjustments made relative to `docs/plans/0001-meditation-interval-timer.md` during implementation.

## M0 — Repository Scaffolding & Build Logic

1. **Gradle Wrapper Version (`9.4.1` instead of `9.2.1`):**
   - `0001` §11 / `PROJECT.md` referenced Gradle `9.2.1` ("latest stable").
   - AGP `9.2.1` enforces a minimum Gradle version of `9.4.1` (`com.android.internal.version-check`).
   - **Adjustment:** Generated and committed the Gradle `9.4.1` (`-bin`) wrapper running on Corretto JDK `21.0.5`.

2. **API 36 `compileSdk` / `targetSdk` with API-36-Compatible AndroidX Versions:**
   - Installed `platforms;android-36` and `build-tools;36.0.0` via `sdkmanager` (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 34`).
   - Latest AndroidX releases (`compose-bom:2026.11.01`, `core-ktx:1.19.1`, `activity-compose:1.13.0`, `lifecycle:2.11.1`, `navigation-compose:2.10.2`, `hilt-navigation-compose:1.4.0`) declare `minCompileSdk` of `37`/`37.1` in AAR metadata.
   - **Adjustment:** Pinned the latest stable API-36-compatible AndroidX versions in `gradle/libs.versions.toml`: `composeBom = "2026.06.01"`, `coreKtx = "1.18.0"`, `activityCompose = "1.12.4"`, `lifecycle = "2.10.0"`, `navigationCompose = "2.9.8"`, `hiltNavigationCompose = "1.3.0"`.

3. **Gradle 9 `failOnNoDiscoveredTests` on Hilt Library Modules:**
   - In Gradle `9.4.1`, `Test` tasks fail if test-source directories exist (including Hilt `kspTest`-generated sources) without any `@Test` methods.
   - **Adjustment:** Configured `failOnNoDiscoveredTests.set(false)` on `Test` tasks in `AndroidLibraryConventionPlugin` so stub/non-test library modules pass `testDebugUnitTest`, while `:app` and test-containing modules still execute all JUnit 4 tests strictly.

4. **Spotless / ktlint `@Composable` Function Naming:**
   - Added `.editorconfig` and Spotless `editorConfigOverride` with `ktlint_function_naming_ignore_when_annotated_with = Composable` so PascalCase Compose functions pass `spotlessApply` / `spotlessCheck`.

## M1 — Core Modules & App Shell

1. **`590 nm` Night Amber Hex Normalization (`B = 0`, `G <= 0x5A`):**
   - `0001` §4.1 (`#C85A17` primary, `#6E320D` secondary) and `0002` §6 (`#8A3B0E`) included non-zero blue channel bytes (`0x17`, `0x0D`, `0x0E`) alongside the rule *"zero blue and zero green channel values: `B = 0`, `G <= 0x5A`"*.
   - **Adjustment:** Normalized `NightAmberColorScheme` and `NightAmberZenColors` to strict `B = 0, G <= 0x5A` values (`#C85A00` primary, `#6E3200` secondary, `#8A3B00` tertiary/veil content) on `#000000` background/surface, verified in `ZenThemeTest`.

2. **Placement of `ThemeMode`, `AudioOutput`, and `ActivePracticeCoordinator` in `:core:common`:**
   - `0001` §4.1 / §8.1 references `ThemeMode` in `:core:designsystem` (`ZenTheme`) and `:core:datastore` (`ZenSettings`), while `:core:datastore` and `:core:audio` must depend on `:core:common` without depending on Compose (`:core:designsystem`).
   - **Adjustment:** Placed `ThemeMode`, `AudioOutput`, and `ActivePracticeCoordinator` / `ActivePracticeType` in `:core:common` (which remains free of Compose dependencies) and re-exported `:core:common` via `api(projects.core.common)` in `:core:designsystem`, `:core:datastore`, `:core:audio`, and `:core:testing`.

3. **Android 14+ `data_extraction_rules.xml` Parent `<include>` for Lint Compatibility:**
   - `0001` §8.1 specifies backing up `zen.db` and `zen_settings.preferences_pb` while excluding `active_session.preferences_pb` and `active_liminal.preferences_pb`.
   - **Adjustment:** Enabled `android:allowBackup="true"` with `android:dataExtractionRules="@xml/data_extraction_rules"` in `app/src/main/AndroidManifest.xml`, using `<include domain="database" path="zen.db" />` and `<include domain="file" path="datastore" />` paired with explicit `<exclude domain="file" path="datastore/active_session.preferences_pb" />` and `<exclude domain="file" path="datastore/active_liminal.preferences_pb" />` in both `<cloud-backup>` and `<device-transfer>` so Android Lint's `DataExtractionRules` check passes cleanly.

4. **Room Stage Position Swap Pre-Shift (`-(id + 1)`):**
   - `stages` defines a unique index on `(sequence_id, position)` (`0001` §5.2). Reordering existing stages directly via `@Upsert` can trigger a transient `UNIQUE constraint failed` SQLite error.
   - **Adjustment:** Inside `@Transaction SequenceDao.saveSequenceWithStages`, retained stages are shifted to unique negative positions `-(id + 1)` prior to `@Upsert`ing the normalized `0..n-1` positions, preserving all existing `Stage.id`s without constraint errors.

5. **Shared `@Embedded BellColumns` Omitting SQLite `DEFAULT` on `final_bell_strikes` & `bell_strikes`:**
   - `0001` §5.2 specifies `final_bell_strikes INTEGER NOT NULL DEFAULT 3` on `sequences` and `bell_strikes INTEGER NOT NULL DEFAULT 1` on `stages`, while sharing `BellColumns` across `SequenceEntity.startBell`, `SequenceEntity.finalBell`, `StageEntity.horizonBell`, and `StageEntity.bell`.
   - **Adjustment:** `@Embedded BellColumns` intentionally omits a SQLite column `DEFAULT` on `strikes` (`1.json` keeps `final_bell_strikes` and `bell_strikes` without `defaultValue`), because all Room inserts provide the explicit Kotlin `BellColumns.strikes` value (`SequenceEntity.finalBell` defaults to `BellColumns(sound = "gong_temple", strikes = 3)` in Kotlin, and `BellColumns.strikes` defaults to `1`).

## M2 — Sequences Data, Templates & Editor

1. **Stage Delete Button Instead of Swipe-to-Delete:**
   - Each stage row has an explicit delete icon button, disabled when it is the only stage (sequences hold `1..50` stages). A swipe gesture conflicted with drag-to-reorder and is less discoverable at night.

2. **Drag-to-Reorder via `sh.calvin.reorderable:reorderable:3.1.0`:**
   - Compose Foundation has no built-in `LazyColumn` drag-reorder. The small, widely used `reorderable` library supplies `ReorderableItem` / `draggableHandle()`. Each row also exposes TalkBack "Move up" / "Move down" custom actions.
   - Reordering the **sequence list** itself (`SequenceDao.updateSortOrder` exists) is not exposed in the UI yet; the list is ordered by creation (`sort_order`). Deferred until there is a real need.

3. **Start Button Is a Placeholder Until M4/M5:**
   - Editor *Start* persists the buffer immediately (even an untouched draft) and emits `pendingStart`; the list *Start* passes the ID straight through. `MainActivity` currently shows a "session player arrives in the next update" toast. The session engine/player wires into `sequencesGraph(onStartSession = …)`.

4. **Bell Preview Deferred to M3; Minimal `BellCatalog` Added Early:**
   - The Bell sheet lists sounds from a new `core/audio` `BellCatalog` (IDs + display names only, no playback) and shows a "preview arrives with the audio engine" note. M3 adds the synthesized assets and `BellPlayer`, reusing these IDs.

5. **`AppInitializer` Multibinding for First-Launch Seeding:**
   - Added `core/common` `AppInitializer` (`@IntoSet`), run by `ZenApplication` on `@ApplicationScope` with failures logged. `TemplateSeeder` inserts the four templates in one Room transaction (`SequenceDao.saveAllSequencesWithStages`) only when `templatesSeeded == false` **and** the table is empty, and always sets the flag, so templates the user deleted (or a restored backup) never trigger reseeding.

6. **Undo Delete Loses `session_log` Links:**
   - Deleting a sequence sets `session_log.sequence_id` to `NULL` (FK `ON DELETE SET NULL`, M1). Undo re-inserts the snapshot with its **original** sequence and stage IDs, but previously linked log rows stay unlinked (their denormalized name snapshot is unaffected). Acceptable for a short Undo snackbar window.

7. **Editor Autosave Details (`0001` §4.4):**
   - The editor buffer is keyed by a per-editor `uiKey` so stages keep identity before Room assigns IDs; after each save only assigned IDs are merged back, so edits typed during a slow write are never overwritten.
   - Saves run under `NonCancellable` + a `Mutex` so a draft is never inserted twice; `onCleared` flushes edits still inside the 500 ms window on the `@ApplicationScope`.
   - A new sequence stays an in-memory draft (nothing written) until the first edit or *Start*.

## M3 — Synthesized Audio & Haptics

1. **Ogg/Opus Instead of Ogg/Vorbis for `res/raw/` Bells:**
   - `0001` §7.2 prefers `.ogg` via `ffmpeg`/`oggenc`. The available `ffmpeg` build has no `libvorbis` (only the experimental native Vorbis encoder) and `oggenc` is not installed.
   - **Adjustment:** `bellsynth.py` encodes Opus (96 kb/s, 48 kHz-native) in an Ogg container with the `.ogg` extension, which Android's Ogg extractor plays natively on API 21+. It falls back to 16-bit `.wav` when `ffmpeg`/`libopus` is missing, and still deletes every `<id>.*` first. Output is bit-exact reproducible. `numpy` is installed in a throwaway venv (see `core/audio/SOUNDS.md`).

2. **`BellCue` / `BellPlaybackSettings` in `core/audio` + `ZenSettings.toBellPlayback()` in `core/datastore`:**
   - The plan's `BellPlayer.play(bell, settings)` takes the feature-level `Bell` and `ZenSettings`, but `core/audio` must not depend on `feature/sequences`, and Plan 0002 Ghost Chimes need dB attenuation that `ZenSettings` does not hold.
   - **Adjustment:** `BellPlayer` takes a `BellCue` (sound, strikes, vibrate, earsSealed) and `BellPlaybackSettings` (volume %, output, vibrateWithBell, `attenuationDb`, `fadeInMs`). `feature/sequences` maps `Bell.toCue()`; `core/datastore` now `api`-depends on `core/audio` to provide `ZenSettings.toBellPlayback()`.

3. **One Bell Event at a Time; `launch()` Alongside `suspend play()`:**
   - A new bell event (or `stop()`) cancels the previous one with a 300 ms raised-cosine fade-out, then releases its players, focus and wake lock. `launch()` returns a `Job` on `@ApplicationScope` for fire-and-forget callers (receivers, previews); cancelling that job stops only its own event. `isPlaying` stays `true` through fade-outs so the M4 "ringing out" tail is accurate.
   - Each strike's player is released in its own completion/error callback; a 25 s cap guards a missing completion callback.

4. **Platform Seam `AudioBackend`:**
   - `AudioManager` / `PowerManager` / `MediaPlayer` sit behind `AudioBackend` (`AndroidAudioBackend`) so focus, wake-lock, strike spacing, in-call and fade behaviour are covered by JVM tests with virtual time.

5. **Haptic Details:**
   - On an `earsSealed` bell, strike 1 plays only the Jyoti swell (a `bellPulse` would replace it on the single actuator); later strikes still pulse. The swell starts together with strike 1 rather than delaying the bell, preserving boundary timing.
   - During a call the bell is skipped and a `bellPulse` (or the swell) stands in.
   - `holdRamp()` exists in `HapticCuePlayer` but is wired into the session's `HoldToConfirmButton` usage in M5 (`core/designsystem` must not depend on `core/audio`).

6. **Muted-Stream Detection by Polling:**
   - Android has no public callback for stream-volume changes. `BellPlayer.outputMuted(output)` re-checks `getStreamVolume` once a second while collected (only while the Settings screen or editor is visible). The warning shows in Settings and in the editor's Bell sheet; the Session Start bar warning arrives with the M5 session UI.

7. **Preview UX:**
   - Bell sheet: tapping a sound chip selects it and auditions one plain strike; the *Preview bell* / *Stop preview* button rings the bell as configured (strikes, vibrate, Jyoti swell). Closing the sheet or leaving the editor stops the preview. Previewing never edits or autosaves the sequence.
   - Settings: releasing the volume slider rings one soft-bowl strike at the new volume on the chosen stream.

## M4 — Shared Scheduling & Session Engine

1. **`ExactAlarmRequest.operationIntent` (Explicit Broadcast Supplied by the Feature):**
   - `0001` §6.1's request has no target, but `core/scheduling` cannot reference `feature/sequences`' `BellAlarmReceiver`.
   - **Adjustment:** The request carries an explicit `operationIntent`; the scheduler adds `EXTRA_TOKEN` / `EXTRA_SEQUENCE_NUMBER` and wraps it in a per-namespace `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT` broadcast `PendingIntent`. The feature talks to it through a small `SessionAlarms` seam so `SessionControllerImpl` is a JVM unit.

2. **`AlarmScheduler.rescheduleAll()`, `usingFallback`, and `WallClockEvents`:**
   - `TimeChangeReceiver` lives in `core/scheduling` and calls `rescheduleAll()` (re-converting each pending monotonic trigger to wall time), then emits on `WallClockEvents` so `SessionService` rebuilds its chronometer `when`. `usingFallback` exposes when `WakeLockScheduler` is standing in for exact alarms.

3. **`MissingPermission` Suppressed on `setAlarmClock`:**
   - Lint only recognizes `SCHEDULE_EXACT_ALARM`; the plan (§6.3) uses `USE_EXACT_ALARM`, which is granted at install for alarm/timer apps on API 33+. The call is guarded by `canScheduleExactAlarms()` (else the wake-lock fallback), and the suppression is scoped to that one private function with a comment.

4. **`SessionRuntime.outcome` and Skip Semantics:**
   - `SessionRuntime` gains `outcome` (set when `Finished`) so the controller logs the right result after natural completion.
   - **Skip:** time actually sat in the skipped stage counts as meditated, while the unplayed remainder does not. Skipping an `OpenHorizon` stage after its horizon counts as *completed*. Skipping the last stage finishes as `COMPLETED` (with `stages_skipped` recorded) and rings the final bell. A skip rings the skipped stage's end bell. If a boundary was already due, that natural transition is the skip (no double step).
   - **End:** `end()` first catches up overdue boundaries (so an `OpenHorizon` minimum that passed while asleep still yields `COMPLETED`). Time sat before an early end is kept in `meditated_seconds`.

5. **Restore Never Advances:**
   - `restoreIfNeeded()` rebuilds the runtime and re-arms the alarm for its next boundary, even one already in the past (it fires at once), but does not step the timeline itself. The overdue `onAlarm` then advances and rings the latest bell exactly once. A restore that advanced would change `transitionSeq` and make the pending alarm look stale.
   - `plannedEndWallMs` is set only while every remaining stage is `Timed`; once a `Count`/`OpenHorizon` stage lies ahead it is `null`, and the staleness rule becomes "12 h after the last snapshot". A `BOOT_COUNT` mismatch always logs `INTERRUPTED`.

6. **Controller-Owned Pause/Resume Haptics:**
   - `pause()` plays `milestoneTick()` (two ticks) and `resume()` plays `holdRamp()` (rising), so notification actions feel the same as the M5 buttons. Count taps play `beadTick()` / `milestoneTick()`. Stage-complete taps ring the transition bell.

7. **Notification Details:**
   - Updates re-post through `startForeground(...)`, which needs no `POST_NOTIFICATIONS` check. The completion notification checks the permission and honours `showCompletionNotification`.
   - Actions are *Pause/Resume* and *End*. *Skip* is supported by the service (`ACTION_SKIP`) but left off the notification, because skipping is a hold-to-confirm gesture in the M5 player.
   - The small icon is the platform `ic_lock_idle_alarm` until the M6 vector icon exists.
   - The notification model (`SessionNotificationModel`) is pure Kotlin, so the §6.4 chronometer rules are unit-tested.

8. **Starting a Sit Before the M5 Player Exists:**
   - *Start* now asks for `POST_NOTIFICATIONS` once (the sit starts whether or not it is granted), starts the session through `SessionController`, and shows a toast. The sit runs with the screen off and is controlled from the notification until the eyes-closed session screen lands in M5.

9. **Background Reliability in Settings:**
   - `BackgroundReliabilityChecker` is an interface (`AndroidBackgroundReliabilityChecker`) so the Settings ViewModel stays JVM-testable. Settings shows exact-alarm, battery-optimization and notification status, re-checked on every resume, with a *Fix* deep link for each.


## M5 — Eyes-Closed Session UI, Summary & History

1. **Session Route Carries No Arguments:**
   - `SessionRoute` and `SessionSummaryRoute` are argument-free `data object`s. There is only ever one sit, and `SessionController` owns it, so the screen reads it from the controller instead of a nav argument. *Start* still runs in `MainActivity` (it owns the notification-permission prompt). On `STARTED` it navigates to the session screen. On `BUSY` it shows a toast and returns to the running sit if it is ours.
   - On entry, `SessionViewModel` calls `restoreIfNeeded()`, so a session screen restored after process death waits for the snapshot before deciding there is no sit and leaving.

2. **Volume Down via `onKeyDown`/`onKeyUp` + `SessionKeyRouter`:**
   - Lint marks `ComponentActivity.dispatchKeyEvent` as `RestrictedApi`, so `MainActivity` intercepts in `onKeyDown`/`onKeyUp` instead.
   - A singleton `SessionKeyRouter` forwards Volume Down to the session screen. The screen attaches while it is composed and claims the key only while a `Count` stage is running and not paused.
   - Only `repeatCount == 0` counts a breath. Auto-repeats and the matching key-up of a claimed press are swallowed, so they neither count nor change volume. In every other state the key falls through to normal volume control.

3. **Count-Stage Veil Gestures:**
   - In a `Count` stage the veil falls after 2 s and stays down while you count. A tap on the veil counts a breath without lifting it, because lighting the screen on every breath would defeat the veil. A long press brings the controls back.
   - In `Timed` and `OpenHorizon` stages any tap lifts the veil, which falls again after `dimAfterSeconds` (minimum 2 s).
   - A stage change under the veil keeps it down. Pausing (for example from the notification) lifts it so the paused state is visible. `ZeroPhotonVeil` gains an optional `onLongPress`.

4. **No Separate "Pitch-Black Veil" Setting:**
   - `ZenSettings` has only `zeroPhotonVeil` (on/off), so the veil always shows a dim numeral (`veilContent` colour, brightness 0.01). The pitch-black option (hide numerals entirely) is left for a later settings pass. `ZeroPhotonVeil(pitchBlack = …)` already supports it.

5. **Summary Source:**
   - Summary reads the finished runtime the controller keeps until `dismissFinished()`, which gives exact meditated ms, breaths and stage counts. If that is gone (process death after the end), it falls back to the newest `session_log` row.
   - Summary and History share one `SessionRecord` domain model. *Repeat* is hidden when the sequence was deleted (`sequence_id` is `NULL`). Both *Done* and Back dismiss the finished session.

6. **Notification Deep Link:**
   - The notification content intent and the `AlarmClockInfo` show-intent both carry `EXTRA_OPEN_SESSION`. `MainActivity` handles it in `onCreate` (fresh launch only) and in `onNewIntent`, and opens the session screen with `launchSingleTop`. Tapping a completion notification opens the session screen, which forwards straight to Summary, or back out if the sit was already dismissed.

7. **Outer Ring = Known Durations Only:**
   - The thin sequence ring covers `Timed` durations plus `OpenHorizon` minimums, the same `plannedMs` the log uses. `Count` stages add nothing, and a Count-only sequence shows no outer ring. Prep is excluded.

8. **Real-Device Timing ADR Pending:**
   - `docs/adr/0001-session-timing.md` records the timing invariants. Its real-device findings section is still empty because no Pixel was connected during M5, so the §10 manual checklist is still to be run on hardware.


## M6 — Polish, Accessibility & Signed Release

1. **TalkBack Confirms Hold Buttons by Double-Tap-and-Hold:**
   - `HoldToConfirmButton` exposes a semantic **long-click** action labelled with the button text. TalkBack's double-tap-and-hold runs it, and confirms at once instead of replaying the 1.5 s ramp.
   - Plain double-tap still does nothing, so a single accidental gesture cannot skip or end a sit.
   - The state description changes once per hold ("Hold 1.5 seconds to confirm" → "Holding"), not once per frame, so TalkBack does not chatter mid-sit. Its strings are now resources in `core/designsystem`, as are the `DurationPicker` stepper labels ("Increase minutes").

2. **Live Announcements Limited to Stage Transitions:**
   - Only the stage label ("Stage 2 · 2 of 3") is a polite live region. The countdown and the Mala count are not, because a voice reading every second or breath aloud would break the sit.
   - The session canvas and the veil describe their gestures ("Tap anywhere or press Volume Down per breath", "Show controls", "Screen dimmed"). `ZeroPhotonVeil` gains `onTapLabel`/`onLongPressLabel`.
   - `TimerRing` stays decorative (no progress semantics) for the same no-chatter reason. Its readout text carries the information.

3. **200% Font Scale on the Session Screen:**
   - The ring is no longer a fixed 280 dp. It takes the height left over (up to 280 dp, kept square), so the 1.5 s controls always stay on screen at 200% text on a 360×640 dp phone.
   - Ring numerals use `BasicText` `TextAutoSize.StepBased`. They follow the user's font scale until they reach the ring's inner width, then step down rather than wrap or spill.
   - Every other screen already scrolls.
   - Covered by `SessionScreenAccessibilityTest`, which runs Robolectric `NATIVE` graphics for real text measurement. That test fails against the M5 layout.

4. **Launcher Icon:**
   - Pure-vector adaptive icon: an ochre ensō brush circle, open at the upper right, around a pale five-pointed Kutastha star, on Calm-Dark charcoal.
   - It includes a `<monochrome>` layer for Android 13+ themed icons, in `mipmap-anydpi/` (no `-v26` qualifier needed at `minSdk 34`), plus `roundIcon`. This clears the `MissingApplicationIcon` lint warning.

5. **Signing Falls Back to the Debug Key:**
   - Signing reads `zen.release.*` from the git-ignored `local.properties` (documented in the root `README.md`).
   - If those properties are missing, `assembleRelease` warns and signs with the debug key instead of producing an unsigned APK. The R8 build can then be sideloaded over a debug install without losing data.

6. **No Custom R8 Rules Needed:**
   - `assembleRelease` passes with an empty `proguard-rules.pro`. `mapping.txt` confirms the library consumer rules keep the `@Serializable` route/codec serializers (`$$serializer`, `$cachedSerializer`), Room `_Impl` and Hilt components. The file now documents why.
   - The R8 APK installed on the Pixel and its process started cleanly (no crashes in logcat). The phone was locked, so the full multi-stage release sit from the M6 acceptance criteria is still to be run by hand, together with the §10 checklist.

