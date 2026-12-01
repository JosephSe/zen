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
