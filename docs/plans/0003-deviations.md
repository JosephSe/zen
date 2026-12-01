# Plan 0003 Deviations Log

This document records adjustments made relative to `docs/plans/0003-kriya-pacer-and-mastery.md` during implementation.

## K1 — Organic Pranic Wave Pacer

1. **Wave Math Lives in `core/common`:**
   - The pure `PranicWaveMath` and its inputs (`PranicWaveTiming`, `WavePhase`, `WavePosition`) live in `core/common`. Both the PCM synth (`core/audio`) and `SessionTimeline` (`feature/sequences`) need them, and `core/audio` cannot depend on a feature module.
   - The domain `PranicWaveConfig` / `WaveModality` (§1.2) stay in `feature/sequences`. They map to the shared types with `toTiming()` and `toCue()`, the same way `Bell` maps to `BellCue`.
   - Cycle `k` scales by `min(maxScaleFactor, 1 + (k / 6) * pct / 100)` (integer `k / 6`). Each phase is rounded to whole milliseconds per cycle. Zero-length holds are skipped. `cycleStartMs` / `positionAt` step over whole blocks of six identical cycles.

2. **Room v3 Shape:**
   - `stages` gains nine columns through an embedded `PranicWaveColumns` (`wave_` prefix): `wave_enabled`, `wave_inhale_ms`, `wave_crown_hold_ms`, `wave_exhale_ms`, `wave_root_hold_ms`, `wave_lengthening_pct`, `wave_max_scale`, `wave_modality` and `wave_auto_count`. All are `NOT NULL` with defaults, so `MIGRATION_2_3` is nine `ALTER TABLE … ADD COLUMN` statements and existing stages keep the wave off.
   - In the domain, the wave is a nullable `wave` on `StageSpec.Timed` / `StageSpec.Count` (`null` = off). `autoCountFromWave` sits on `StageSpec.Count`, not in `PranicWaveConfig`, because it only means something there.
   - `autoCountFromWave` is dropped whenever the wave is off (in `sanitized()`, in `withWave(null)` and on load). Switching kind between Timed and Count carries the wave across, and auto-count always starts off again.
   - Ranges are enforced by clamping (`PranicWaveConfig.sanitized()`, applied on save and on load) plus an `isValid` check, the same pattern as the other stage rules. `maxScaleFactor` is also kept at `≥ 1.0`.

3. **Synth Voicing (`PcmWaveSynth`):**
   - The fundamental is 70 % and the fifth (×1.5) 30 %. Both use phase-continuous oscillators: frequency changes only alter their increment. The glide is cosine-eased, `144 → 216 Hz` on the inhale and `216 → 144 Hz` on the exhale. Holds rest at the pitch the glide reached, with exactly zero amplitude.
   - Each glide fades in and out with a raised cosine over `min(1.2 s, 20 %)` of its length, so every phase edge sits at zero amplitude. Every (re)start also ramps in over 30 ms, so resuming mid-glide never clicks.
   - Peak level is 0.35 of full scale times `BellGain.of(settings)`. The wave follows the app's bell volume, output stream (Alarm/Media) and bedside attenuation, and there is no separate wave volume.

4. **`AudioTrack` Player Details:**
   - The track is `MODE_STREAM` with `PERFORMANCE_MODE_POWER_SAVING`, a buffer of about 250 ms and 20 ms blocking writes. It runs on a dedicated `zen-pranic-wave` thread at `THREAD_PRIORITY_AUDIO`, with one thread per uninterrupted stretch of playback.
   - Pause and stop call `pause()` + `flush()` from the calling thread, which returns the blocked write at once. The writer thread then releases the track. The cut relies on the platform mixer's pause ramp.
   - Like a bell, the tone holds `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` while it plays and is skipped during a call. Wave haptics keep pacing during a call.
   - A partial wake lock (5 h cap) is held only while the wave plays, so haptic timing and the writer thread survive the screen turning off.
   - JVM tests drive the player through a `WaveSink` / `WaveSinkFactory` seam.

5. **Haptic Sync:**
   - A new `HapticCuePlayer.breathWave(durationMs, rising)` plays a soft 100 ms-step swell: amplitude `8 → 72` over the inhale, mirrored over the exhale, and nothing on the holds.
   - The player schedules the swells with a coroutine on `@ApplicationScope`, using the same `PranicWaveMath` as the tone. A wave resumed mid-glide swells only for the part of the glide that is left.

6. **Session Integration:**
   - Pause, Skip and End halt the wave before the timeline transition is even computed, the same way bells are stopped. A separate `waveMutex` serializes wave control. The controller `Mutex` never touches the player, and player calls only signal its thread.
   - After every committed transition (start, alarm, tap, resume, skip, end, restore), `syncWave()` makes the player match the session. The current stage's wave plays, it is halted while paused, and it is silent elsewhere.
   - On resume, stage change and restore, the wave restarts at the exact active stage time (`start(cue, settings, offsetMs)`) rather than using the player's own `resume()`. The tone and `autoCountFromWave` therefore can never drift apart. The player still implements and tests `pause()` / `resume()` for direct use.

7. **`autoCountFromWave` Uses Exact Alarms:**
   - Each completed cycle is a new `BoundaryKind.WAVE_CYCLE` boundary at `stage anchor + cycleEndMs(waveCyclesCounted)`. `RuntimeCursor.InStage.waveCyclesCounted` records progress.
   - Auto beads therefore use the same idempotent `transitionSeq` alarm path as stage ends. Doze catch-up counts every overdue cycle. Restore never advances, and the overdue alarm then counts the bead exactly once.
   - Manual taps still count without shifting the wave schedule. An auto bead also sets the refractory anchor, so a habitual tap for the same breath within `minIntervalMs` is ignored.
   - Auto beads tick (bead/milestone) only for a tone-only wave. With `HAPTIC`/`BOTH`, the wave's own swell owns the actuator.
   - **Skip with an overdue bead:** the breath that had already finished is counted, and the skip still leaves the stage. The older rule that "a boundary that was already due is the skip" is kept for prep, stage-end and horizon boundaries.

8. **Runtime Codec Compatibility:**
   - `StageDto.wave`, `StageDto.autoCountFromWave` and `RuntimeDto.waveCyclesCounted` are optional with defaults. The snapshot version stays `1`, and a test decodes a snapshot written before K1.

9. **Editor Controls:**
   - The Spec sheet shows a *Pranic Wave pacer* section for Timed and Count stages. It has a switch and three presets: *Gentle 6·1·6·1* (1 %), *Kriya 10·2·10·1* (2 %, the plan default) and *Deep 15·3·15·2* (2 %). A preset keeps the modality. There are also sliders:
     - Breaths and holds in 0.5 s steps.
     - Slowing in 0.5 % steps.
     - Maximum slowing from 1.00× to 1.30× in 0.05 steps.
   - It also has a Tone / Vibration / Both choice. Count stages add a *Count beads from the wave* switch.
   - Sliders announce their label and formatted value through `contentDescription` / `stateDescription`.
   - The editor remembers a switched-off wave's settings for the rest of the editing session, so switching it back on restores them. This memory is not persisted.
   - A stage with a wave shows `· Wave` on its spec chip.
   - The editor's shared `SwitchRow` is now toggleable as a whole row (`Role.Switch`). This also changes the existing start-bell, vibrate, ears-sealed and horizon-whisper switches: the touch target is larger and TalkBack reads each as one node.

10. **Not in K1:**
    - The eyes-closed session screen does not show the current wave phase.
    - The editor has no wave audition button.
    - No built-in template ships with a wave enabled.

## K2 — Sadhana Depth Dial & Ascending Stage Bowls

1. **Room v4, Not v3:**
   - K1 already took v3, and the test device runs it, so K2 ships `MIGRATION_3_4` and `schemas/…/4.json`. K3's `audio_memo_path` column will need v5.
   - `stages` gains `short_count` and `deep_count` as nullable `INTEGER`s. `NULL` means "use the default target", so existing stages need no backfill.
   - `sequences` gains `harmonic_progression INTEGER NOT NULL DEFAULT 0`, so existing sequences keep their bells.
   - `MigrationTestHelper` covers 3→4 (stages and waves kept, defaults `NULL`/`0`) and the full 1→4 chain.

2. **Scaling Rules (`SadhanaScaler`):**
   - The plan gives the 3-minute threshold only for `SHORT`. It applies to Timed stages at both `SHORT` and `DEEP`, so short ritual stages (e.g. the 2 min Invocation) keep their saved length at every depth.
   - OpenHorizon minimums are always scaled.
   - Count stages under 12 breaths (e.g. Maha Mudra × 3) never change.
   - Both depths round to the nearest 30 s, half up (`5:00 × 0.65 = 3:15 → 3:30`).
   - `SHORT` never goes below 1 min, and that floor never lengthens a stage saved shorter than 1 min.
   - `DEEP` is capped at the 4 h stage maximum, and deep counts at 216.
   - Overrides are clamped to their own side of the saved target: `shortCount ∈ [1, target]` and `deepCount ∈ [target, 216]`. Milestone ticks are clamped to the new target.
   - Prep, waves, names and bells are never scaled.

3. **Per-Stage Overrides:**
   - `StageSpec.Count` gains nullable `shortCount` and `deepCount`. They are sanitized on save and load.
   - Changing a stage's target in the editor clamps them to their side of the target.
   - The Count spec sheet shows a *Sadhana depth* section, but only for targets of 12 or more. It has a Short stepper and a Deep stepper showing the effective value, each with an *Auto* chip that resets it to the default.

4. **Start Path Stays Non-Destructive:**
   - `SessionController.start(id, depth = DAILY)` calls `toSessionPlan(depth)`, which runs `SadhanaScaler.scale` and then `HarmonicProgression.apply` on an in-memory copy. Starting never writes to Room.
   - `SessionPlan.depth` is snapshotted with the plan. The runtime codec gains `PlanDto.depth` (default `"DAILY"`, and an unknown value decodes as Daily) and `StageDto.shortCount` / `deepCount`. The snapshot version stays `1`, and a test decodes a snapshot written before K1 and K2.
   - Restore keeps the scaled plan.

5. **Start Sheet UX:**
   - The card's ▶ is the one-tap bypass: it always starts at Daily.
   - Each card has a new tune icon (*Choose depth and start …*) that opens the Start sheet. The editor's Start button always opens the sheet.
   - The sheet has:
     - A `Short · Daily · Deep` segmented dial, starting at Daily each time.
     - The resulting total and a one-line rule.
     - The stages that depth changes, e.g. `10:00 → 6:30` or `24 → 12`, announced as a polite live region.
     - A full-width Start button.
   - Summary *Repeat* restarts at the depth of the sit that just finished. After process death the summary comes from `session_log`, which does not store the depth, so Repeat falls back to Daily.

6. **Pitched Bowls:**
   - `bellsynth.py` gains `ladder_bowl()`, the `bowl_soft` voice (same partial ratios, slightly softer upper modes, 14 s) retuned to `bowl_c3` 130.8 Hz, `bowl_eb3` 155.6 Hz, `bowl_g3` 196.0 Hz and `bowl_bb3` 233.1 Hz. They use fixed seeds and the same loudness normalization as the other bells.
   - A new `--only ID…` flag renders a subset of the bells. Re-running the full script reproduced every existing `.ogg` byte for byte.
   - The bowls are also in `BellCatalog.sounds`, so they can be picked for any bell as *Ladder bowl C / E♭ / G / B♭*. `BellCatalog.harmonicLadder` lists them lowest first.

7. **Harmonic Ladder Mapping:**
   - The bell that opens stage `n` plays `harmonicLadder[min(n, 3)]`: the start bell opens stage 1, and each stage's end bell opens the next.
   - From the fourth stage on, the ladder holds at B♭ rather than wrapping, so the pitch never falls mid-sit. The 6-stage Kriya template plays C · E♭ · G · B♭ · B♭ · B♭.
   - Only the sound is replaced. Strikes, vibration and the ears-sealed swell stay as configured, and a silent start stays silent.
   - The closing bell, the last stage's own bell and the horizon whisper are unchanged.
   - The editor's bell chips still show the saved sounds. The switch's hint explains the override.

8. **Not in K2:**
   - The session and summary screens do not show the depth.
   - `session_log` and History do not record it.
   - The Start sheet does not remember the last depth.
   - The editor cannot audition the whole ladder.
