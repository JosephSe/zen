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

