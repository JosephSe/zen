# Plan 0002 Deviations Log

This document records adjustments made relative to `docs/plans/0002-liminal-obe-rem.md` during implementation.

## L1 — Liminal Totems, Room v2 & Pillow dB Calibration

1. **Totems Live Beside the Bells, Not Among Them:**
   - `BellCatalog.totems` holds the three totems; `BellCatalog.sounds` (the sequence bell picker) is unchanged, so a totem can never be chosen as a stage bell. `resolve`, `isKnown` and `displayName` cover both lists, and `resolveTotem` falls back to `totem_theta_shimmer`.
   - `bellsynth.py` renders totems with dedicated strike-free renderers and the same loudness normalization as the bells (first-2 s RMS −16 dBFS, peaks ≤ −1 dBFS). Every calibrated dB is therefore relative to that normalized asset on the chosen system stream step. Regenerating left the five existing bells bit-identical.
   - `totem_crystal_drop` reads "528 Hz + 792 Hz pair (600 ms apart)" as a 528 Hz glass voice answered by a 792 Hz voice 600 ms later (each with a faint octave).

2. **Default Profile Seeded Twice Over:**
   - `MIGRATION_1_2` seeds "Next to Pillow (Quiet)" for upgrading installs. Fresh installs start at v2 and skip migrations, so a `RoomDatabase.Callback.onCreate` (`ZenMigrations.SeedCallback`) inserts the same row.
   - `liminal_sessions` gets a `started_at DESC` index and `liminal_events` a `session_id` index (Room warns on an unindexed foreign key).
   - Robolectric's `MigrationTestHelper` needs the exported schemas as unit-test assets. AGP 9's Kotlin DSL rejects `sourceSets["test"].assets`, so `core/database` adds `schemas/` through `androidComponents.onVariants { hostTests…assets.addStaticSourceDirectory }`.

3. **Calibration Ladder Details:**
   - Pulses play at `volumePct = 100` with `attenuationDb = level`, so the gain is exactly `10^(dB/20)` (−54 dB ≈ 0.2 %). The totem's own swell is the fade-in.
   - Totems last 4–5.5 s but pulses come every 2.8 s, so each new pulse fades out the one before (`BellPlayer` rings one event at a time, with a 300 ms fade).
   - **Reaction grace:** a tap in the first 700 ms of a pulse is credited to the previous pulse. That pulse is still inside its fade-in, so the listener was reacting to the one before.
   - Taps during the 3 s lead-in are ignored. Going to the background (`ON_STOP`) or pressing Back mid-ladder stops it and returns to the instructions.
   - If nobody taps through −6 dB, the screen suggests raising the system volume one step and offers *Try again* or *Use −6 dB*.
   - The screen is always `#000000` + Night Amber (`ZenTheme(NIGHT_AMBER)`). It dims to 0.01 brightness and keeps the screen on only while the ladder runs, so the instructions stay readable.

4. **`StreamVolumes` in `core/audio`:**
   - A small `StreamVolumes` seam (`AndroidStreamVolumes`, `FakeStreamVolumes`) reads the current/max system stream step.
   - The step is recorded when the calibration is *saved*. The profile editor warns in amber when the stream later sits at a different step (re-checked on every resume).

5. **Profiles Save as You Edit:**
   - Unlike the sequence editor's buffered autosave, a profile is small: each change (totem, output, boost on slider release) is written straight away, and the name is saved after a 500 ms typing pause (flushed on exit).
   - *New profile* inserts a row with default levels, then opens it, so *Calibrate* always has a saved profile to write to.
   - At least one profile always remains: *Delete* is hidden on the last one.
   - Picking a totem auditions it at the Ghost Chime level (floor + boost); *Test next to pillow* replays it.
   - Choosing which profile a night uses belongs to the L3 setup hub.

6. **Scaffold Scope:**
   - `LiminalMode`, `PlacementMode`, `AcousticProfile` and `LiminalConfig` (§4.1) exist now; nothing consumes `LiminalConfig` until `LiminalTimeline` in L2.
   - The Liminal home shows the profiles and a "Night sessions arrive in the next update" note.

## L2 — Pure `LiminalTimeline` & Overnight Ghost Chime Engine

1. **Where the Schedule Is Anchored:**
   - The silence gate (and `wbtbWakeAt`) counts from **lights-out**: the end of the 3-min conditioning, or the start when conditioning is off. It never counts from the moment the night was started.
   - `PASSIVE_TLR` windows start at `gate + i × span / count`. With the defaults that is 4 h 45, 5 h 25 and 6 h 05 after lights-out, so the first cue lands exactly on the gate.
   - Every cue level is clamped to `−54..0` dB.

2. **How a Night Ends:**
   - A night completes by itself **30 min after its last planned cue** (the "afterglow"), so a bookmark made just after the last Ghost Chime still counts.
   - *End night* before every Ghost Chime has been played, missed or withheld logs `CANCELLED`; after that it logs `COMPLETED`.
   - A reboot, or a snapshot older than its planned end plus 1 h, logs `INTERRUPTED` at the time of the last save. An open-ended WBTB night uses its last save plus 14 h.

3. **WBTB Details:**
   - The wake bowl plays `bowl_soft` at 0 s, +22.5 s and +45 s, at floor +10, +13 and +16 dB.
   - If nobody taps within 60 s of the first attempt, the rebound windows are scheduled from the first wake attempt as if the sleeper never woke, so nothing rings repeatedly.
   - A tap acknowledges the wake and starts the bridge. The nod is `chime_wood` at floor +4 dB, played when the bridge ends, and the rebound windows count from the nod.
   - While the wake is ringing, a tap acknowledges it and is never logged as a bookmark.
   - The totem is reserved for conditioning and Ghost Chimes, so its association stays tied to lucidity.

4. **Bookmarks:**
   - A bookmark withholds the unplayed pulses of any window that has already begun (its pulse 0 is due). A bookmark between windows withholds nothing.
   - Withheld pulses and cues that were too late to play are counted in the runtime (`pulsesCancelled`, `cuesMissed`). They are not stored as events, because `liminal_events` has no kind for them.
   - A bookmark gives a bead tick; acknowledging the wake gives a milestone tick and stops the bowl. Cues never vibrate.

5. **Overdue Recovery:** Each alarm steps through everything that is due, with phase changes first when they share an instant with a cue. At most one cue rings: the latest one that is still no more than 60 s late. The others count as missed, so a late alarm or a restore never plays a burst.

6. **Engine Plumbing:**
   - `BootCountProvider` moved from `:feature:sequences` to `:core:common` so both engines share it.
   - `ActiveLiminalDataStore` (`active_liminal.preferences_pb`) lives in `:core:datastore`, and `ActivePracticeCoordinator` now treats a persisted night the same way as a persisted sit.
   - `LiminalService` posts a silent, low-importance notification on the `liminal_active` channel. It shows the phase, the time of the next cue and an *End night* action. There is no completion notification, because the morning summary arrives in L3.
   - The alarm's show intent carries `EXTRA_OPEN_NIGHT`; `MainActivity` starts acting on it once the night screen exists (L3).

7. **Not in L2:**
   - Nothing in the UI can start a night yet; that comes with the L3 setup hub.
   - `GHOST_CUE_DEFERRED` exists, but nothing emits it until the L4 stillness gate.


## L3 — Bedtime Totem Conditioning, 590 nm Night Screen & Morning Recall

1. **One Night Route, Two Faces:**
   - `NightRoute` hosts both the 3-min conditioning screen (`ui/conditioning`) and the night screen (`ui/night`). It switches on `NightPhase`, so lights-out moves to the black screen by itself with no navigation.
   - Conditioning is not a tap target: a bookmark before lights-out would mean nothing. It shows a countdown ring, "Totem n of 4", the "am I dreaming?" intention and the End night hold.
   - Both faces are always `ZenTheme(NIGHT_AMBER)` on `#000000` at 0.01 brightness, immersive, with the screen kept on so a blind tap always lands. The single status line moves a few pixels each minute so nothing burns into the OLED overnight.
   - During the night the status line reads "Sleep well · tap anywhere to bookmark" rather than naming the cue phase, so the screen never hints that a chime is due.

2. **No Bright Screen at Dawn:**
   - The sequences session jumps to its summary when it ends. A night completes by itself 30 min after its last cue, possibly while the user still sleeps, so jumping to a bright summary would light the bedroom.
   - A finished night stays black and dim, stops keeping the screen awake, and offers a *Morning summary* button. That button is not the whole surface, so a sleepy tap cannot open it.

3. **Setup Hub:**
   - The hub offers presets only: `PASSIVE_TLR` and `WBTB_CANWILD` with the `LiminalConfig` defaults, a placement, a profile and a conditioning switch. Timing values are not editable.
   - It shows the clock times tonight's plan implies if started now (lights-out and each window's first pulse, or the wake bowl). These come from `LiminalTimeline.start` itself.
   - It defaults to the mode, placement and profile of the most recent night, matching the profile by name. Nothing new is stored.
   - The charging warning (§1.2) uses a `PowerStatus` seam (`BatteryManager.isCharging`, re-read on resume) and only applies to the mattress placement. Below 50 % battery off the charger it adds a low-battery note.
   - *Start night* asks once for `POST_NOTIFICATIONS` (the notification carries End night), then starts whatever the answer. If a sit is running it shows an inline message. If this app's own night is already running, it returns to that night.

4. **Morning Summary Reads Room:**
   - `NightSummaryRoute(sessionId = 0)` means "the night that just ended". The controller publishes the finished night before logging it, so the summary waits for the row whose `started_at` equals the run's start rather than briefly showing an older night. Without a finished night it shows the newest row; History opens a row by ID.
   - DAO additions only (`observeSession`, `observeSessionStartedAt`, `updateJournal`): there is no schema change.
   - Lights-out is not stored. It is derived as start + 3 min when conditioning ran (any pulse logged, or `conditioning_completed`), otherwise the start.
   - Withheld ladder pulses (`pulsesCancelled`) are not stored (L2 §4), so the summary cannot show them.

5. **Sweet Spot & Adopting a Level:**
   - For each bookmark the latest `GHOST_CUE_FIRED` at most 10 min before it is a sweet spot. Several bookmarks after the same chime give one spot, credited to the first bookmark.
   - *Use −xx dB as the default* sets the profile's `cueBoostDb` to `level − whisperFloorDb` (clamped to −1..+6 dB and snapped to 0.5 dB), keeping the calibrated floor. The level of a later ladder pulse (+1.5/+3 dB) therefore becomes pulse 1's level.
   - `liminal_sessions` stores `profile_name`, not a profile ID, so the profile is matched by name. If no profile has that name, the button is hidden.

6. **Outcome Chips:** The five plan chips plus `HEARD_AWAKE` from the §4.2 tag list: Vibrations, OBE exit, Lucid dream, Heard it awake, Slept through, Woke too fully. Tags save at once. The journal note saves after a 500 ms pause and is flushed on exit, matching the profile editor.

7. **Plumbing:**
   - `ImmersiveModeEffect` and `KeepScreenOnEffect` moved from private copies in the session and calibration screens to `core/designsystem` (`WindowEffects.kt`).
   - `MainActivity` routes `EXTRA_OPEN_NIGHT` and the Home banner's `LIMINAL` practice to `NightRoute` (`navigateToNight`). A stale intent with no night pops straight back.
   - Liminal home replaces the "coming soon" note with *Plan tonight* (or *Return to tonight's night* while one runs) and *Night history*.

## L4 — Mattress Accelerometer Stillness Gate

1. **The Timeline Owns When the Sensor Listens:**
   - A new `STILLNESS_SAMPLE` boundary sits 6 min before the next gated window, on mattress nights only. At most one is pending at a time; passing it sets `NightRuntime.stillnessSampling`, and the window's first pulse (played, deferred or missed) clears it.
   - The controller registers or unregisters the sensor on every commit to match that flag. The sensor is therefore off through the whole silence gate, and a restore after process death simply starts listening again (with only the readings since the restore).
   - The flag and boundary are in the snapshot (`NightRuntimeCodec` field with a default, so older payloads still decode).

2. **What Is Gated, and How a Deferral Reshapes the Night:**
   - Only the first pulse of each Ghost Chime window asks the gate. Once a window opens, its +1.5/+3 dB ladder plays without asking again.
   - A deferral turns that pulse into a `GHOST_CUE_DEFERRED` event (planned time, level, window, pulse 0) instead of `GHOST_CUE_FIRED`, and plays nothing. That window **and every later window** slide 10 min (anchored to the planned time), so windows never overlap or swap order. The night's end moves out when the last ladder would otherwise run into it.
   - After 3 deferrals a window opens regardless. The listening run before each deferred retry is 4 min (the new time minus 6 min).
   - Placement picks the gate: `MATTRESS_PILLOW` → `MattressAccelerometerGate`, `NIGHTSTAND` → `NightstandPassthroughGate` (always `FireNow`, no sensor).
   - Only the mattress placement samples. `WBTB_CANWILD` samples before its rebound windows only; the wake bowl itself is never gated.

3. **Detector:**
   - `StillnessDetector` (pure) low-passes gravity (τ = 1 s) and treats `|a − g|` above 0.35 m/s² as gross movement. Rolling over both jolts and tips the phone; a still phone's noise and breathing sway peak well under 0.1 m/s² on the synthetic traces.
   - A gap of more than 5 s between readings re-seeds gravity rather than reporting a jump.
   - The gate defers on any movement in the last 5 min. With no accelerometer, or no readings, it fires on time.
   - The sensitivity is a constructor value on the detector, not a user setting: the setup hub stays presets-only (L3 §3).

4. **Sensor Plumbing:**
   - `AndroidAccelerometerSource` registers `TYPE_ACCELEROMETER` at `SENSOR_DELAY_NORMAL` and holds a partial wake lock (8 min timeout as a backstop) only while listening. Sample times come from `SensorEvent.timestamp` (elapsedRealtime base).
   - The gate is an app-scoped singleton driven by `LiminalController` rather than code inside `LiminalService`. The service's foreground notification still keeps the process alive. `WAKE_LOCK` is declared in `:feature:liminal`; it was already merged from `:core:scheduling` and `:core:audio`.
   - `evaluateBeforeCue()` unregisters the listener before it returns its decision. It runs inside the controller's short mutex, which is cheap because it only reads the detector.

5. **Charging Warning:** It already shipped with the L3 setup hub (§3). L4 adds a line to the mattress placement card saying that a due chime waits 10 min while you are tossing and turning.

6. **Tests:** The L2 controller engine tests now run on the nightstand, so their alarm-by-alarm steps are unchanged. The mattress flow has its own tests.
   - Synthetic traces (`AccelTraces`): 5 Hz still with noise and breathing sway, and a 60° roll-over with decaying jolts.
   - Covered by tests: on-time firing with immediate unregistration, the 10-min deferral with a logged `GHOST_CUE_DEFERRED` that reaches Room, the 3-deferral cap, a deferral that pushes the night's end out, WBTB rebound sampling, and restore and end while the sensor is listening.
