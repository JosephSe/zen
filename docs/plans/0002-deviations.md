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
