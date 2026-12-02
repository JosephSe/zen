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

## K3 — Dark-Screen 2-Finger Voice Recall

1. **Room v5, Not v4:**
   - K1 and K2 took v3 and v4, so K3 ships `MIGRATION_4_5` (`ALTER TABLE liminal_events ADD COLUMN audio_memo_path TEXT`) and `schemas/…/5.json`.
   - `MigrationTestHelper` covers 4→5 (the bookmark is kept, the path is `NULL`) and the full 1→5 chain. A DAO test covers listing, unlinking and late linking of memo paths.
   - The column holds only the file name (`night_<startedWall>_<bookmarkWall>.m4a`) inside `filesDir/liminal_memos`, not a full path. `VoiceMemoStore` refuses any other name, so a stored value can never point outside that folder.

2. **File Naming:**
   - The plan names files `session_<id>_<epoch>.m4a`. A night only gets its `liminal_sessions` id when it is logged at the end, so the name uses the night's start wall time instead.

3. **Where the Setting Lives:**
   - There is no separate Liminal Settings screen, so *2-finger voice recall* is a switch on the night setup screen, below bedtime conditioning. It is remembered in `ZenSettings.liminalVoiceRecall` (default off).
   - `RECORD_AUDIO` is declared in `:feature:liminal` and requested only when the switch is turned on. If the request is refused, the switch stays off and a hint explains why.
   - If the permission is later revoked, the switch shows off with the same hint, and nights start without voice recall.
   - The choice is snapshotted into `LiminalConfig.voiceRecall`, which the runtime codec carries with a default of `false`. The snapshot version stays `1`, and a test decodes a payload written before K3.

4. **Gesture Rules (`NightTouchTracker`, pure and unit-tested):**
   - One finger is the blind tap whatever its length. It no longer goes through `clickable`, so a long press also bookmarks.
   - Two or more fingers held for 400 ms start the memo. Recording stops only when every finger has lifted, so lifting one finger by accident keeps recording.
   - Two fingers lifted before 400 ms do nothing at all (no bookmark), so a failed hold never double-bookmarks.
   - The hold does nothing during conditioning and while the WBTB wake bowl rings (a single tap acknowledges it).
   - TalkBack gets a *Record / Stop the voice memo* custom action on the night surface.

5. **Bookmark First, Memo Linked After:**
   - The hold bookmarks immediately, exactly like a tap, so it also withholds the rest of that chime's ladder.
   - The memo name is linked to that bookmark only when recording stops and produced a usable file (at least 0.5 s). Otherwise the file is deleted and the bookmark stays plain. If the microphone cannot start, the bookmark also stays plain.
   - Haptics reuse the existing vocabulary: `milestoneTick` (the soft double tick) means listening, and `beadTick` means the memo was kept.
   - `startVoiceMemo` / `stopVoiceMemo` hold a separate `memoMutex`, taken before and never inside the controller `Mutex`. `MediaRecorder` calls run on the IO dispatcher and never inside the controller lock.
   - *End night* finalizes a running memo first.
   - If the night ends by itself while recording, the memo is linked to the already logged row (`attachMemoPath`, matched by start and bookmark wall times).

6. **Recording Details:**
   - `MediaRecorder` records MPEG-4 / AAC at 64 kbps, 24 kHz mono, from `AudioSource.MIC`.
   - The 3-minute ceiling is a timer on the app scope (started by the night screen). The recorder's own `setMaxDuration` (3 min + 5 s) is a backstop.
   - Recording relies on the night screen being in the foreground (it keeps the screen on). The night service stays `specialUse`, without a `microphone` FGS type.

7. **Cleanup:**
   - Deleting a memo unlinks it (`audio_memo_path = NULL`) and deletes the file. Deleting a night through `NightHistoryRepository.deleteNight` deletes its memo files after the rows.
   - Before each new night, files that no logged bookmark links (for example, half-written after process death) are swept.
   - A memo whose file is missing (for example, after restoring a backup) reads as a plain bookmark.
   - The backup rules already include only the database and settings, so memo files are never backed up.

8. **Morning Summary:**
   - A *Voice memos* section lists each memo with its time, position / length, a play/pause button, a `Slider` scrubber and a delete button. Swiping a row left (Material3 `SwipeToDismissBox`) also deletes it, and TalkBack gets a delete custom action. There is no undo. (Superseded: see *Fix — Scrubbing a Voice Memo Could Delete It*.)
   - Only one memo plays at a time, on the media stream (`USAGE_MEDIA`, speech). Lengths are read with `MediaMetadataRetriever` off the main thread.
   - On the timeline strip, a bookmark with a memo has a dot on top. In the event list it reads *Bookmark · voice memo*.
   - Night events are now observed live (`observeEventsFor`), so deleting a memo refreshes the open summary.

9. **Not in K3:**
   - There is no waveform. The plan's "waveform/play scrubber" is a plain scrubber, since drawing amplitude would need a decode pass or a sidecar file.
   - Night History has no delete-night UI yet. `deleteNight` (with file cleanup) is ready in the repository.
   - There are no device instrumentation tests for `MediaRecorder` / `MediaPlayer`. JVM tests use fakes behind `VoiceMemoRecorder` / `VoiceMemoPlayer`.

## K4 — Sadhana ↔ Liminal Insights & Fitbit `Health Connect` REM Overlay

1. **Platform Health Connect, No New Library:**
   - On Android 14+ (`minSdk = 34`), Health Connect is part of the platform, so the reader uses `android.health.connect.HealthConnectManager` directly. The Jetpack `connect-client` is not added. There is no new dependency, and no network or `<queries>` entry is needed.
   - `READ_SLEEP` is the only health permission. It is declared in `:feature:liminal` and requested only when *Sync wearable sleep stages (Health Connect)* is tapped, on the morning summary or on Insights. Granting it is the opt-in: there is no separate setting.
   - Android 14 grants health permissions only to an app that answers `VIEW_PERMISSION_USAGE` / `HEALTH_PERMISSIONS`. `:app` declares an `activity-alias` of `MainActivity`, guarded by `START_VIEW_PERMISSION_USAGE`. That link opens Liminal Insights, which explains the read.
   - After a refusal Android stops asking, so both screens then offer *Open Health Connect* (`ACTION_MANAGE_HEALTH_PERMISSIONS`).
   - Reads happen only while a screen is open (foreground). Without background read access, nothing runs overnight.
   - `SleepStageSource` hides the platform API. JVM tests use a fake. Mapping: `AWAKE`, `AWAKE_IN_BED` and `AWAKE_OUT_OF_BED` become *Awake*; light, deep, REM and generic sleep keep their meaning. A session with no stages counts as plain sleep, so chimes in it count as misses rather than being ignored.

2. **Correlation Rules (`PracticeCorrelationAnalyzer`, pure and unit-tested):**
   - A night is "with sadhana" when a `session_log` sit ended in the 8 hours before the night started. Sits under 5 minutes of meditated time do not count.
   - *Breakthrough* means the morning tags include OBE exit, vibrations or lucid dream. Rates are shown as % (count) for each group.
   - `session_log` keeps no per-stage times, so the plan's "median *Paravastha* / breath count" uses the total meditated minutes of the sits before each OBE-exit night (several sits before one night add up). The breath median uses only nights where breaths were counted.
   - The "top-performing hour offset and volume" is the median sweet-spot chime time after lights-out and its median level in dB. The app speaks dB everywhere, so it is not shown as a %.

3. **REM Hit Rate (`RemWindowAdvisor`):**
   - Every Ghost Chime pulse counts (WBTB wake bowls do not). A pulse is a hit when it falls inside a wearable REM interval and no *Awake* interval starts in the 3 minutes after it.
   - Chimes outside the wearable's recorded sleep are not counted, so a night that was only partly synced is not penalized.
   - A night's stages are read from its start until whichever is later: its end, or lights-out + 7.5 h.

4. **Silence-Gate Advice:**
   - *Late-REM onset* is the start of the first REM block, at least 5 minutes long, between 3.5 h and 7.5 h after lights-out. Fragments less than 2 minutes apart are merged.
   - Advice appears once at least 5 of the last 30 nights have one. The suggested gate is the median onset + 5 min (so the first chime lands once REM has settled), rounded to 5 min and kept within 3 h–7 h.
   - *Tune silence gate to my Fitbit REM cycles* stores `ZenSettings.liminalSilenceGateMinutes`. Night setup reads it into `LiminalConfig.silenceGate` and shows a *tuned* line. *Reset* restores the 4 h 45 m default.
   - Out-of-range stored values fall back to the default. The gate only moves `PASSIVE_TLR` windows; WBTB keeps its wake time.

5. **Where It Lives:**
   - *Insights* is a button on the Liminal home screen (a separate route, not a tab).
   - The morning summary draws REM, deep, light and awake bands behind the existing timeline strip, with a legend and the night's REM Hit Rate.
   - Room is unchanged (still v5). The only new query is `observeAllEvents()`, which gives the sweet spots across nights.

6. **Not in K4:**
   - Health Connect is not read in the background and no history beyond what it returns is imported.
   - Stages are not written back to Health Connect.
   - There are no device instrumentation tests against a real Health Connect. The platform reader is covered by compile-time API checks and manual testing on the Pixel.

## K5 — Optional Pixel Watch 1st Gen Companion (`:wear`)

1. **Modules:**
   - `:core:wrist` (Android library, `minSdk = 30`) holds what both sides share:
     - the Data Layer paths and payloads (`WristProtocol`);
     - the pure wrist classifier (`WristRemClassifier`, `WristSamplingSession`);
     - `StillnessDetector` / `AccelSample`, moved here from `:feature:liminal` so the watch reuses them;
     - `WristLink`, with `GmsWristLink` over `MessageClient` / `CapabilityClient`.
   - `:wear` is the watch app: `minSdk = 30`, same `applicationId` and debug key as `:app`. It has no Hilt and no Material: plain Compose `foundation` on black.
   - The phone end is wired in `:app` (`WristModule`, `ZenWristListenerService`). `:feature:liminal` and `:feature:sequences` each add a `WristTapHandler` to a multibound set.
   - Peers find each other by capability (`zen_phone` / `zen_wrist` in `res/values/wear.xml`), so a watch without Zen is never messaged.
   - `play-services-wearable` and `health-services-client` add no `INTERNET` permission. Both merged manifests were checked.

2. **Gate Timing (Non-Blocking):**
   - The plan has the phone send `query_state` and wait while the watch samples 3 minutes. Waiting would hold the controller mutex and the alarm's `goAsync()` for minutes.
   - Instead, `query_state` goes out at the existing 6-minute `STILLNESS_SAMPLE` boundary. The watch samples from then on and pushes a verdict every minute once 3 minutes are in, capped at 8 minutes.
   - `PixelWatchRemGate.evaluateBeforeCue()` only reads the latest verdict. It must be at most 2 minutes old and must have arrived after this window's request. Every send is fire-and-forget on the app scope.
   - The plan's "phone falls back to `MattressAccelerometerGate`" is per placement: the watch wraps the placement's own gate, which samples alongside it. A fresh `FIRE_NOW` / `DEFER` decides. With `UNKNOWN` (charging, no heart rate) or no fresh verdict (disconnected, out of range), the mattress sensor or the nightstand pass-through decides.
   - Wrist-gated nights get the 6-minute sampling boundary on the nightstand too (`LiminalConfig.sensesStillness`). The phone's accelerometer still only runs on the mattress.

3. **Wrist Classifier (Pure, Unit-Tested):**
   - *Movement:* the same high-pass detector with a wrist threshold of 1.5 m/s² (the mattress uses 0.35). Any movement in the last 5 minutes means `DEFER`.
   - *Heart rate:* the last 3 minutes, needing at least 45 readings. A standard deviation of 2 bpm or more (an irregular, REM-like pulse) means `FIRE_NOW`; less (a deep, steady pulse) means `DEFER`.
   - On the charger, or with too few readings, the verdict is `UNKNOWN`.
   - There is no per-user heart-rate baseline: the watch only samples minutes before a window.

4. **Running on the Watch:**
   - Sampling runs in `WristNightService`, a `health`-type foreground service, under an 8 + 1-minute partial wake lock.
   - Android may refuse to start a foreground service from a background message. So the watch screen has *Arm wrist gate tonight*: starting the service from the foreground keeps it running idle, with no sensors, for up to 12 hours.
   - Unarmed, a `query_state` still tries to start it for one run. If Android refuses, the watch answers `UNKNOWN`.
   - Heart rate needs `BODY_SENSORS` (Wear OS ≤ 5.1) or `health.READ_HEART_RATE` (API 36+), asked for on the watch screen. Without it, only wrist movement is read, so a still wrist gives `UNKNOWN`.

5. **Wrist Ghost Tap:**
   - `LiminalConfig.wristCue`: `OFF` (sound), `WITH_CHIME` or `WRIST_ONLY`. It applies only to Ghost Chimes. Conditioning, the WBTB wake bowl and the nod chime always ring.
   - The watch plays `PRIMITIVE_LOW_TICK` at scale 0.3, 0.45 or 0.6 by ladder pulse, or a 60 ms one-shot where primitives are unsupported. Taps carry the pulse index, not dB.
   - In `WRIST_ONLY`, a tap that no watch accepted rings the bedside chime after all, unless the night has ended. The chime is logged as fired either way.

6. **Wrist Taps (Bookmark & Mala):**
   - The watch does not track what is running: it sends `/zen/wrist/tap` and the phone routes it to the practice that holds the lock.
     - During a night, it is `LiminalController.tap()`: a bookmark, or the acknowledgement of a ringing wake.
     - During a sit, it is `recordCountTap()`: a bead, a milestone or the end of the Count stage. Outside a Count stage it is ignored.
   - The phone replies with the result. The watch ticks once for a bookmark or bead, twice for a milestone, wake or stage end, and not at all when ignored. It shows a dim amber word.
   - The phone's own haptic for a bookmark or bead still plays, as for a screen tap.

7. **Settings:** `ZenSettings.liminalWristGate` and `liminalWristCue` (stored as the enum name) are remembered like voice recall. Night setup shows a *Pixel Watch (optional)* section with the connection status (checked on resume), the gate switch, the delivery choice and the bedtime tip.

8. **Not in K5:**
   - There is no watch tile and no always-on (ambient) screen. The plan says "tile/screen", and K5 ships the screen.
   - There are no device or instrumentation tests on a real watch. JVM tests cover the classifier, protocol, gate, controller delivery, tap routing, setup and the watch's vibration mapping. The Health Services and sensor glue is exercised only on hardware.
   - Wrist verdicts are not logged per window. Deferrals are logged as before (`GHOST_CUE_DEFERRED`).

## R1 — Repeat Stages (Rounds)

Not part of plan 0003; added at the user's request for Vishuddhi–Nabhi Kriya (Vishuddhi 10 s, Nabhi 30 s, 5 s break, × 3).

1. **Model:** `StageSpec.Rounds(steps, rounds, restBetween, stepBell)` with `RoundStep(name, duration)`, and `StageKind.ROUNDS`. Bounds are in `RoundsRules`: 1–8 steps of 1 s to 1 h, 1–108 rounds, a 0–10 min break.
2. **Played as Timed stages:** `toSessionPlan` unrolls each block with `RoundsExpander` *after* depth scaling and the harmonic ladder. So `SessionTimeline`, the controller, alarms, notifications and the runtime codec still only ever play Timed, Count and Open stages, and a restored sit never needs Room. The pieces are named `"<step> r/N"` (just `"<step>"` for one round) and `"Break"`; they keep the saved stage's id.
3. **Bells:** every change inside the block rings `stepBell`; the last piece keeps the saved stage's end bell (or the final bell when the block ends the sequence). With *Ascending stage bowls*, the ladder steps per saved stage, not per round, so a block takes one rung.
4. **Depth Dial:** Repeat blocks are treated like other short ritual stages and play as saved at Short, Daily and Deep.
5. **Room v6:** `stages` gains `rounds`, `rest_seconds`, `round_steps` (a JSON array of `{name, seconds}`) and nullable `step_bell_*` columns. `duration_seconds` stores the block's total length for reference. Unreadable step JSON loads as one default 30 s step rather than failing.
6. **History counts pieces:** a sit's planned, completed and skipped stage counts (and *Skip*) work on the unrolled pieces, so a 3-round, 2-step block with breaks counts as 8 stages.
7. **Editor:** the stage-kind picker became wrapping chips, because four kinds no longer fit one segmented row at large font sizes. Step and break lengths change in 5 s steps (snapping to the 5 s grid); there are no per-step bells or Count steps inside a block.

8. **Fix — migrated stages crashed the Sequences screen:** `ALTER TABLE … ADD COLUMN … DEFAULT 0` wrote `0` into `step_bell_vibrate` and `step_bell_ears_sealed` on every existing row. Room reads a nullable `@Embedded` bell as absent only when *all* its columns are NULL, so it built a step bell for every old stage and threw on its NULL sound. `MIGRATION_5_6` now sets those two columns back to NULL wherever `step_bell_sound` is NULL; a Room-level regression test opens a migrated v5 database through `SequenceDao`. The schema keeps the `DEFAULT 0` that `BellColumns` declares.

## Fix — Bottom Sheets Jumping While Dragged

`ModalBottomSheet` (Material3 1.4.0) pads its content with the status-bar inset minus the sheet's current offset, and computes its resting position from the sheet's height. A sheet about one screen tall (the Count stage sheet with Depth counts) therefore changed height on every frame of a drag near the top, re-anchored, and jumped up and down. All sheets now use `ZenModalBottomSheet` (`core/designsystem`), which keeps the status bar outside the sheet and passes only the bottom inset to the content, so the height no longer depends on the offset. Verified on a Pixel 9 Pro XL by frame-by-frame screen recording; Robolectric reports zero window insets, so there is no unit test.

## Editor Undo

Added at the user's request. The ViewModel keeps up to 100 earlier versions of the editable buffer (name, stages, prep, bells, *Ascending stage bowls*) in `EditHistory`. Edits of the same field that follow each other within 1 s (typing, slider drags, stepper taps) count as one step. Undo restores the buffer and is autosaved like any edit, so it also reverses what was already saved; a deleted stage comes back with its old id. A snapshot taken before a save gets the stage ids that save assigned, so an undo never re-creates a stage under a new id. History lasts while the editor is open; there is no Redo.

## Fix — Hold-to-Confirm Shortened by the Animation Speed

Found while running the plan 0001 §10 checklist on a Pixel 9 Pro XL. `HoldToConfirmButton` drew its ring with a 1.5 s `tween` and confirmed when that animation finished. Compose scales animation durations by the system *Animator duration scale*, so on a phone set to 0.5× a 0.8 s hold skipped the stage, and with *Remove animations* (0×) a touch would have confirmed at once. The hold is now timed from frame timestamps, which are real time, and the ring is drawn from that progress. Robolectric tests run the button at 0.5× and 0× and check that 0.8 s and 1.4 s holds do not confirm and 1.55 s does. No other control finishes on an animation.

The same run found that the Pixel's vibrator HAL plays the 6 ms Count tick (plan 0001 §10) as a 36–47 ms pulse (`dumpsys vibrator_manager`). The app still asks for 6 ms, and the tick feels short and distinct, so this is left as is.

## Delete Records from History

Added at the user's request (design: `docs/superpowers/specs/2026-12-01-history-delete-design.md`).

- **Deleting:** a sit in **History** or a night in **Night history** is deleted by swiping it left, from a long-press menu, or with a TalkBack *Delete* custom action (`DeletableRow` in `core/designsystem`).
- **Undo:** the row disappears at once, and the totals and bookmark count drop with it. A snackbar offers *Undo*. The row is deleted for real only when the snackbar goes away, when another row is deleted, when another night is opened, or when the screen closes. `PendingDeletion` (`core/common`) runs that delete on `@ApplicationScope`. So *Undo* restores the row exactly, with the same id and, for a night, the same voice memos. `undo` and `commitPending` take the row's id, so a snackbar that has been replaced cannot act on the newer pending row.
- **Swipe state:** `DeletableRow` deliberately does not save its `SwipeToDismissBoxState`. A lazy list saves item state by key, so a saved *swiped away* value would delete the row again as soon as *Undo* brought it back.
- **Effects of deleting:** a deleted sit also leaves the Insights correlations, which read the same `session_log`. Deleting a night removes its events and memo files (`NightHistoryRepository.deleteNight`, which no screen called before).
- **Not included:** bulk delete and "clear all".

## Fix — A Finishing Service Stopped the Next Practice

`SessionService` and `LiminalService` ignored every state change once a practice had finished, then stopped the service. A sit repeated during the closing bell (up to 25 s) therefore lost its foreground service. *End night* tapped after a process death did nothing, because the command ran before the night was restored. Both services now delegate to `PracticeServiceLifecycle` (`core/common`): a new practice cancels the wind-down, so a sit's completion notification is not posted if the next sit starts first, and the saved practice is restored before an empty state is believed or a notification action is applied. There is no Hilt test harness, so the lifecycle is unit-tested and the few lines of Android wiring are not.

## Fix — Backups Without the Write-Ahead Log

`data_extraction_rules.xml` listed only `zen.db` (as in 0001-deviations item 3). Room runs SQLite in write-ahead-log mode, so recent sequences, logs, profiles and dream notes can live only in `zen.db-wal`. Both cloud backup and device transfer now include the whole database directory (`path="."`).

## Fix — The Watch Release Build

`:app` alone set release signing and R8 (as in 0003 `K5`, the watch had no release setup), so `:wear:assembleRelease` produced an unsigned, unshrunk APK that could not pair with a release phone build. The application convention plugin now configures the release build type for every app module (`ZenRelease.kt`): R8, resource shrinking, and the `zen.release.*` key from `local.properties`, with the same debug-key fallback. Each app module keeps its own `proguard-rules.pro`; neither needs an app-specific keep, because the libraries ship consumer rules. Both release APKs were checked to carry the same certificate, with a real keystore and with the fallback. Neither was smoke-tested on hardware.

## Fix — The Watch Crashed When It Could Not Go Foreground

`WristNightService` stopped itself without calling `startForeground` when Android refused the `health` type (no heart-rate permission), which crashes the app. On Android 14+ the watch now checks the permission before arming or starting the service for a phone request, and answers the phone `UNKNOWN` instead. If the `health` start is still refused, the service goes foreground as a `shortService` (added to the manifest) and stops at once. Android 13 and older do not enforce the type, so motion-only sampling still starts there.

## Fix — Wrist Vibrations Muted by Bedtime Mode

`WristVibes` vibrated without a usage, which Wear OS Bedtime mode and Do Not Disturb suppress, while the phone still counted the tap as delivered and kept *Wrist tap only* silent. Wrist vibrations now use the alarm usage, like the phone's haptics (`VibrationAttributes` on Wear OS 4+, `AudioAttributes` on 3.x), and the night setup screen says what still blocks them. There is no delivery receipt from the watch, so a watch that blocks alarms still gets no fallback chime. Not verified on a watch.

## Fix — Editor Undo Left the Old Name in Its Field

The sequence and stage name fields keep their own text so the cursor never jumps, and nothing reloaded it after *Undo*: the field showed the undone name, and the next keystroke wrote it back. `SequenceEditorUiState.undoGeneration` now counts Undos, and each name field re-reads the buffer when it changes. The field text is no longer saved with the screen state (`rememberSaveable`); the ViewModel's buffer already survives rotation and is the only truth.

## Fix — A Sit and a Night Could Run Together

Both controllers ignored a refused claim while restoring, the coordinator granted claims before it had read the saved snapshots, and it also released a claim whenever it saw a snapshot cleared. The last meant the previous sit's `clear()`, observed late, freed a repeated sit mid-session. `ActivePracticeCoordinatorImpl` now reads both stores once, makes every acquisition and release wait for that read, and afterwards moves the claim only through `tryAcquire` and `release` (instead of the suggested ownership tokens: both controllers already release explicitly). If both snapshots are on disk, the one saved last owns the claim. A refused restore starts nothing and leaves its snapshot in place, to be restored later or closed as interrupted once it is stale.

## Fix — The Wave Pacer Ignored Interruptions

The Pranic Wave tone checked for a call only when it started, never heard about audio focus afterwards, kept its 5 h wake lock if the `AudioTrack` failed, and let its haptic timing drift by one timer delay per phase. `AudioBackend.requestTransientFocus` now reports later changes. A transient loss (a call, a voice assistant) halts the tone, and the regain restarts it at the current position. A permanent loss ends the tone until the next stage or *Resume*. Ducking requests, including the app's own bells, are ignored, so bells and wave still mix. A track that cannot open or fails mid-stream now releases focus and, without vibration, the wake lock too. Each haptic swell is timed from the playback position. The call state is still not polled: if Android refused the focus request, a call that arrives mid-wave would not silence the tone. Not verified on a phone.

## Fix — Alarm Delivery Gaps

The exact-alarm scheduler remembered pending alarms only in memory, armed them outside its lock, re-armed already delivered ones after a clock change, and crashed if `setAlarmClock` threw. It now keeps each namespace's receiver and action in `SharedPreferences`, so `cancel` removes the system alarm after a process death. Arming and cancelling run under one lock. Both alarm receivers call `AlarmScheduler.markDelivered`, and a refused exact alarm uses the wake-lock fallback. The fallback now sends an ordered foreground broadcast and releases its wake lock when the receiver finishes, not when the send returns. Pending alarms are still not rebuilt in a new process; the controllers re-arm theirs when they restore. The receiver wiring is not unit-tested (no Hilt test harness).

## Fix — Voice Memo Races

A quick two-finger touch could run *stop* before *start* and leave the microphone open, the listening pulse fired before the recorder had started, Ghost Chimes could ring into a memo, and a memo started from TalkBack had nothing to stop it. `NightViewModel` now feeds memo requests to the controller one at a time through a channel. The 3-minute ceiling moved from the ViewModel into `LiminalControllerImpl`, beside the recorder. The double pulse follows a successful start, and a failed start gives the single bookmark tick. While the microphone is open, a ringing cue is cut and due Ghost Chimes are neither rung nor sent to the watch; the other cues still ring. Their timeline events are still logged as fired. The night ending, the night screen leaving composition (including a rotation) and the app stopping all close the memo.

## Fix — A Bookmark Could Stop Stillness Gating

A tap that landed as a Ghost Chime window opened, before its alarm, withheld the window's first pulse. Nothing then marked the movement sensor's run as finished, so it kept listening and no later window was gated. The bookmark now ends that run and arms the next window's sample. Taps inside an open window, or before one, leave the sampling schedule alone.

## Fix — The Veil Fell in the Middle of a Hold

In a Count stage the Zero-Photon veil falls 2 s after the last touch, and a 1.5 s hold on *Skip* or *End* did not restart that countdown, so the screen could go black just before confirming. `SessionScreen` now watches for a finger anywhere on the session screen (without consuming the touch), stops the countdown while one is down and starts it again from the release. A tap on a veil that is already down still counts without lifting it.

## Fix — An Edge Swipe Left the Dark Screen

Neither the session screen nor the night screen handled system Back, so an accidental edge swipe popped to a lit screen while the practice kept running. Both now swallow Back while a practice is under way, with no confirmation step: the way out stays the 1.5 s hold on *End* (TalkBack: its long-press action). So the app's Home screen can no longer be reached with Back during a practice; the device's Home gesture still leaves the app, and returning shows the practice again. Back works as before once a night has finished.

## Fix — Scrubbing a Voice Memo Could Delete It

Each memo row was swipe-to-delete around a horizontal scrubber, and a dismissed row unlinked its `.m4a` at once. The swipe is gone, and with it the row's TalkBack custom action, which duplicated the labelled delete button. Deleting now goes through `PendingDeletion` and the same *Undo* snackbar as the histories: the memo leaves the list, and the file is removed when the snackbar goes away or the summary is closed. If the process dies first, the recording is kept.

## Fix — The Night Screen Ticked All Night

`NightViewModel` rebuilt the screen every 500 ms for the whole night, while *keep screen on* held the phone awake, although only the 3-minute conditioning countdown changes with time. The ticker now runs only in the conditioning phase; afterwards the screen updates when the night or the recorder changes. The once-a-minute pixel drift of the status line is unchanged. The battery effect has not been measured.

## Fix — Voice Memo Playback Kept Going and Blocked the Screen

Playing a memo ran `MediaPlayer.prepare()` on the main thread, took no audio focus, kept playing after Home or the lock button, and a player in the wrong state threw `IllegalStateException` into the UI. `MediaVoiceMemoPlayer.play` is now a suspend function: the file is prepared on the IO dispatcher, a preparation that is cancelled, released or overtaken by another memo is thrown away, and every player call is guarded so that a failed player is discarded and the next play starts a new one. Playing asks for transient audio focus (speech); if it is refused the memo does not start, and losing it (a call, another app) pauses the memo and the row shows it paused where it stopped. `NightSummaryRouteScreen` pauses on `ON_STOP`. A scrub made while a memo is still preparing is applied when it starts.

## Fix — A Charging Watch Swallowed the Wrist Tap

*Wrist tap only* relies on the phone ringing the chime when the watch cannot deliver the tap, but the watch buzzed on its charger and the phone could not know. On a `ghost_tap` the watch now checks whether it is charging; if so it does not vibrate and answers the phone with a new `ghost_tap_declined` message carrying the pulse index. `LiminalControllerImpl` keeps the wrist-only cue it last sent and rings it when that answer arrives (once, for that pulse, and only while the night is running). *Sound and wrist tap* has already rung, so a decline changes nothing there. A watch that is off the wrist but not charging is not detected: it still buzzes, and the phone does not ring. The reply carries no acknowledgement the other way, so a tap the watch accepted but could not feel is still unknowable to the phone (as the README says).

## Fix — The Wrist Gate Forgot It Was Armed

`WristNightService` held *armed* in RAM and returned `START_NOT_STICKY`, so a process reclaimed during the 5-hour silence gate left a watch that looked armed to nobody; each later `query_state` then tried a background foreground-service start, was refused and fell back to `UNKNOWN`. Arming now writes its deadline (wall clock, so it survives a reboot) to `WristArming` in private preferences. While armed the service returns `START_STICKY`, so Android restarts it with a null intent and it re-arms for what is left of the 12 hours (or stops if the deadline has passed). A `query_state` that finds the service not armed with a deadline still on disk re-arms first, and opening Zen on the watch calls `restoreIfArmed`. Disarming clears the deadline. A cold `query_state` is still answered `UNKNOWN` when Android refuses the background start: no way around that restriction was added. Whether Wear OS restarts a sticky health service reclaimed for memory has not been tried on a watch.

## Fix — Wrist REM Gate Read Noise as Sleep

`WristNightService` fed every heart-rate sample to the classifier, so a watch off the wrist or a failing sensor (`HeartRateAccuracy.sensorStatus` of `NO_CONTACT` or `UNRELIABLE`) could widen the spread and look like a REM pulse, and `WristRemClassifier` checked wrist movement before it checked there were enough readings, so a watch knocked on the nightstand answered `DEFER` instead of `UNKNOWN`. Those two statuses are now dropped on arrival (`isUsableHeartRate`; a reading with no status, or `UNKNOWN`, is kept), and the classifier returns `UNKNOWN` below `MIN_HR_SAMPLES` before it looks at movement. The phone's own gate decides on `UNKNOWN`, as it does on the charger. Consequence: a restless sleeper whose watch also lost contact is no longer deferred by the wrist, only by the phone's gate.

## Fix — A Watch Tap Could Wake a Phone That Then Dropped It

A Data Layer message can be what starts the phone app after Android killed it, and a night or sit saved on disk is only restored by the app's start-up initializer, which races the tap: the tap found no practice, answered `IGNORED`, and the watch ticked nothing. `LiminalWristTapHandler` and `SequenceWristTapHandler` now call `restoreIfNeeded()` before looking at the practice (it is a no-op once a practice is in memory, and each controller's mutex orders it against the initializer). `ZenWristListenerService` handles the tap and the wrist-tap decline under `launchHoldingWakeLock`: a partial wake lock with a 15 s ceiling, released as soon as the work ends, fails or is cancelled, since the callback returns before the work does. The 15 s ceiling is not exercised by a test (Robolectric's wake-lock shadow does not report it).

## Fix — Wrist Taps Bookmarked During Conditioning

`NightViewModel.tap` has always ignored a tap while the 3-minute bedtime conditioning counts down, but a watch tap reaches `LiminalControllerImpl.tap` directly, so a wrist tap then logged a bookmark. `LiminalTimeline.tap` now returns `IGNORED` (and the runtime unchanged) while the phase is `CONDITIONING`, which covers every route in. The view model keeps its own early return, so a phone tap still never reaches the controller. This reverses the earlier timeline rule that a conditioning-phase tap was a bookmark (`bookmark_betweenWindowsOrDuringConditioning_cancelsNothing`), which only the wrist path could ever use. The 2-finger voice memo also bookmarks through `tap`, but it already refuses the conditioning phase (`NO_MEMO_PHASES`), so it is unchanged.

## Fix — The Watch Screen in a Dark Room (part 1)

Part of the watch's night ergonomics: the arm button was one tap to arm *and* to disarm, so a brushed wrist could switch the REM gate off; it now takes a hold to disarm (TalkBack gets a *Stop the wrist gate* long-click action). Tap answers ("Bookmarked", "Phone not reachable") are shown for 4 s and then cleared, and a repeated answer restarts the 4 s (`WristRuntime.lastTap` now carries one object per answer). The app and activity theme `Theme.Zen.Wrist` sets the window background and the Android 12+ splash to `#000000`, with no splash icon, instead of `Theme.DeviceDefault`. Side margins are 14.6 % of the width on a round face (Wear Material's figure) and the old 24 dp on a square one. In ambient mode (`AmbientLifecycleObserver`, the new `androidx.wear:wear` dependency) the screen draws nothing, which also spares burn-in; a tap on it still counts. No rotary input was added: the screen does not scroll. None of this has been run on a watch.

## Fix — The Watch Screen in a Dark Room (part 2)

Arming now asks for `POST_NOTIFICATIONS` (Wear OS 4+) and then arms whatever the answer, since the foreground service runs without it; denied, the armed notification and its way back from the watch face are simply not shown. The armed notification is an Ongoing Activity (`androidx.wear:wear-ongoing`, a new dependency alongside `androidx.wear:wear`, neither adding a permission): a chip on the watch face whose touch intent opens `WristActivity`, so the night screen is a tap from the watch face at 4 AM. The ambient mode, hold-to-disarm, fading banners, black theme and round-face margins of part 1 and this make up review item #23; nothing in it has been run on a watch, and whether the Ongoing Activity chip survives Wear OS's own bedtime and battery rules has not been seen.

## Fix — A Cancelled Bell Could Leak a Player and Jump in Volume

`BellPlayerImpl` made each strike's `MediaPlayer` on the IO dispatcher, and a bell cancelled while that ran lost the finished player (cancellation surfaces only when `withContext` returns), leaving its native resources held. The new player is now released in that case. Separately, a bell stopped part-way through its fade-in faded out from the full target gain, so the volume jumped up before it fell; each strike now remembers the volume it was last set to and the stop fade starts there.

## Fix — The Watch Said Nothing Was Running During Conditioning

Since wrist taps stopped bookmarking during the bedtime conditioning (`cab8204`), the phone answered them `IGNORED`, which the watch shows as *Nothing running on the phone*; a sit outside a Count stage gave the same answer. `WristTapResult` gains `CONDITIONING` and `NOT_COUNTED`: `LiminalWristTapHandler` answers `CONDITIONING` when the running night refused the tap in that phase, and `SequenceWristTapHandler` answers `NOT_COUNTED` when a running sit took no bead (not a Count stage, or inside the refractory gap). The watch shows *Conditioning, not bookmarked* or *Not counted now*, with no tick, as before. `IGNORED` now means only that nothing is running. A watch app older than this phone app decodes the new answers as unknown and shows nothing; both apps ship from one build, so this only matters if one is updated alone.

## Fix — The Last Paravastha's Bell Chip Did Nothing

Plan 0001 §4.4's Last Stage Bell Rule sent the bell chip of a last Timed or Count stage to the sequence's final bell, and left a last Open Horizon stage's chip on its own `endBell`. But `SessionTimeline` rings the final bell whenever the last stage ends, bowing out of a Paravastha included, so that chip edited a bell that never rang (the flagship *Kriya Sadhana* ends on one). `SequenceEditorUiState.isFinalBellStage` is now true for the last stage of any kind. The stage's own `endBell` is left as it was, and is used again if a stage is added after it. The horizon whisper is part of the Open Horizon spec and is unaffected.

## Fix — Start Fell Off the Start Sheet

The Start sheet laid its title, depth dial, preview and *Start* in one column that did not scroll, so a long Sadhana plan at Short or Deep, a small screen or a large font pushed *Start* below the screen. The title, dial and preview now scroll, and *Start* is pinned beneath them.

## Fix — Calibration Read the Wrong Stream Step

Three faults around the stream step a whisper floor is measured at (plan 0002 §3.2). `AcousticProfileViewModel` read the step in `init`, before Room had emitted the profile, so it always read the alarm stream and a Media profile was compared against the wrong stream on open. `CalibrationViewModel` read it only on resume and returned early while the profile was still loading, so the first *Now: step X of Y* never showed. And the volume keys moved the ringer or media, not the profile's stream, while neither screen noticed a change until the next resume. `StreamVolumes` gains `observe(output)`, the step now and after every change, polled once a second on the IO dispatcher (as the muted-stream warning already is: Android has no public broadcast for one stream's volume); both view models follow the loaded profile's stream through it, and `refreshStreamStep()` is gone. `VolumeKeysAdjust` sets the activity's `volumeControlStream` to the profile's stream while the profile or calibration screen is shown and puts the old value back when it leaves. `AudioOutput.streamType()` in `:core:audio` is now public for it. `:core:audio` gains Robolectric as a test dependency.

## Fix — Night Setup Missed Volume and Charger Changes (#26, part 1)

Plan 0002 §3.2 asks for a warning before bed when the stream a profile was calibrated on has changed, but only the profile screen showed one, and the bedding charger warning was read on resume, so plugging in or unplugging on the setup screen changed nothing. `NightSetupViewModel` now follows the chosen profile's stream through `StreamVolumes.observe` and warns when it is off (*the chimes would be silent*) or at another step than the calibrated one (the profile screen's wording); the setup screen also points the volume keys at that stream. `PowerStatus` is no longer a `fun interface`: it gains `observe()`, which `AndroidPowerStatus` backs with an `ACTION_BATTERY_CHANGED` receiver (sticky, so it starts with the current state), and the warning follows it. `refreshPower()` became `refresh()`, for the microphone and the watch only. Whether a `RECEIVER_NOT_EXPORTED` receiver gets the battery broadcast was checked only under Robolectric; it is a protected system broadcast, which Android delivers to such receivers.

## Fix — Sequences Started Silent Sits Without a Word (#26, part 2)

Only Settings and the editor's bell sheet warned that the bells' stream was muted; the sequence list, the Start sheet and the session screen, where a sit actually begins, did not. The editor's muted-stream flow is now `mutedBellOutput` in `feature/sequences/ui/MutedOutput.kt`, with the warning composable it already had, and the list (a banner above the cards), the Start sheet (just above *Start*, from both the list and the editor) and `SessionViewModel` use it. On the session screen it is a dim line under the title, in the header's own colour rather than the error red, and the veil hides it with the rest. The warnings in Settings and Sequences say to raise the stream with the volume keys, which was untrue for Alarm (the keys moved another stream), so while one is shown `VolumeKeysAdjust` points the keys at the bells' stream. `VolumeKeysAdjust` moved to `:core:designsystem` for that, and `AudioOutput.streamType()` to `:core:common`. The session screen does not redirect the keys, since Volume Down counts breaths there.

## Fix — Stale R8 Verification

The phone's keep rules had last been checked at M6, before Liminal, the watch Data Layer, Health Connect, voice recall and Repeat stages. Both release builds (`:app:assembleRelease`, `:wear:assembleRelease`) were rebuilt and audited against R8's `configuration.txt` and `mapping.txt`: every `dev.zen` manifest component keeps its name, `ZenDatabase_Impl` keeps its name, the codec and route serializers survive, enums are read and written by `name`/`valueOf` (kept by the default rules), Health Connect is the platform API, and the watch's Health Services protobuf messages are covered by that library's own rule. No keep rule was needed, so `proguard-rules.pro` (phone and watch) only records the audit. `tools/releasecheck/check_release.py` repeats the mechanical checks after a build, including that neither module's debug or release manifest asks for a network permission. No release build has been run on the phone or the watch in this pass: R8 can still break code reached reflectively in ways the mapping does not show.

## Fix — One Tap Deleted a Calibrated Profile

*Delete profile* removed the profile, and its calibrated whisper floor, on a single tap. It now opens a confirmation dialog (*Delete* / *Cancel*) first. A dialog rather than the *Undo* snackbar used for sits, nights and memos: deleting leaves the profile screen, so there would be no screen left to show the snackbar on. Nights already logged keep the profile's name, as before.

## Fix — The Sequence List's Undo Was Keyed on a Name

The list's Undo snackbar ran in a `LaunchedEffect` keyed on the deleted sequence's name, so a second sequence of the same name deleted while the first snackbar showed got no snackbar of its own, and its dismissal or Undo took no id, so a late callback could act on the newer delete. Leaving the list cancelled the snackbar but kept the Undo, which replayed on return. The list now uses the histories' `DeletedRecordSnackbar`, keyed by the sequence's id (`DeletedSequence`), and `undoDelete(id)` / `onUndoDismissed(id)` act only for the delete they were shown for, as `PendingDeletion` does. Opening a sequence, starting one, the history or going back gives up a pending Undo (`onLeave`): the sequence is already deleted, and stays so. The snackbar text is now the shared *Deleted · name*.

## Fix — A New Sequence Was Saved Twice After Process Death

The editor of a new sequence inserted it on its first autosave but kept `sequenceId = 0` in its `SavedStateHandle`, so after process death it reopened as a blank new sequence and its next save inserted another. `persist()` now writes the new id to the handle (`ARG_SEQUENCE_ID`) after that first insert, so a recreated editor loads the saved sequence instead.

## Fix — An Outcome Chip Could Lose to the Dream Note

On the morning summary a tag toggle saved the note and tags at once, while a typed note saved 500 ms after the last keystroke with the tags Room had last emitted. A chip toggled inside that pause was overwritten when the note saved, and two quick toggles each started from the same old tags, so the first was lost. `NightSummaryViewModel` now keeps the tags as last chosen (`tagsDraft`, shown at once) beside the note draft, and every journal save goes through one `Mutex` on the app scope and writes the latest note and tags when it runs, so no save can undo a later choice. A toggle also drops the pending note save, since its own save carries the note.

## Fix — Returning From Fitbit Did Not Re-Read Sleep

The morning summary and Insights read Health Connect when the night or the permission changed, and `refreshHealth()` (on resume) re-set the permission flow. Coming back from Fitbit with the permission already granted set `GRANTED` on a `StateFlow` that held `GRANTED`, which emits nothing, so a night synced meanwhile stayed missing until the screen was reopened. Both view models now keep a `healthReads` counter in the read's trigger, and `refreshHealth()` bumps it when the permission is still granted (a changed permission triggers the read by itself, so it is not read twice).

## Fix — Adopting a Sweet Spot Reported a Level It Did Not Save

*Use −20 dB as the default* saved a cue boost clamped to −1..+6 dB above the profile's floor, so the default chime could end up well below the level the button and the confirmation (*now chimes at −20 dB*) named. `SweetSpots.adoptedLevel` gives the level actually saved (floor plus the clamped boost); the button offers it, and when it is capped says so and names the chime's own level, and the confirmation names it too.

## Fix — A Tap and the Wave Counted One Breath Twice

In a Count stage that counts beads from the Pranic Wave, a wave bead already sets the tap refractory anchor, but a habitual tap a moment *before* the wave finished its breath, or while that cycle's alarm was overdue (Doze), counted the breath and then the wave counted it again. A tap within `WAVE_TAP_WINDOW_MS` (1.5 s, at most half a cycle) of a cycle's end is now that cycle's bead: the cycle moves on (the next wave boundary is unchanged) without a second bead, tick or, if it would have ended the stage, its bell; `advanceDueTransitions` now takes a wave cycle's bell from the bead it actually counted. A tap inside that window after a wave bead is ignored even when the stage's refractory is shorter. Taps further from a cycle's end still count on their own, as before.

## Fix — Stage Changes Rang the Bell Before Stopping the Wave

At a stage change `SessionControllerImpl` rang the transition bell and then synced the Pranic Wave, and stopping the outgoing wave calls `haptics.cancel()` on the shared vibrator, so it could cut the bell's pulse or *Jyoti-safe* swell; the alarm path and a Count tap that ends a stage now sync the wave first. Separately, `onAlarm` decided whether a wave-counted bead may tick from the stage *before* `advanceDueTransitions`, so an alarm late from Doze that crossed into a vibrating wave stage ticked over that wave; it now looks at the stage the alarm ends in. Not changed: syncing first also starts the next stage's wave before its bell, and a vibrating wave's first pulse could still replace that bell's swell on the actuator. Neither ordering has been felt on the phone.

## Fix — Editor Undo Grouped the Wrong Edits

Three mismatches. A drag reorder recorded one Undo step per slot it crossed, so dragging a stage five places took five Undos: the drag handle now calls `dragStage`, whose steps coalesce for the whole gesture (`EditHistory.record(untilBroken = true)`) until `endStageDrag` on release, however long the finger pauses; the TalkBack move actions stay a step each. Every spec edit in the stage sheet shared one group, so unrelated edits within a second (a target, then a milestone; adding a Repeat step, then removing one) undid together: `specEditField` now groups by the one field changed, and a change of kind, of the number of Repeat steps, a switch or several fields at once is a step of its own. And the sheet's Undo undid the newest step anywhere, even on another stage behind it: each step now records the stage it touched (`EditHistory.nextSubject`, exposed as `undoStageKey`), and the sheet's Undo is enabled only when the next Undo is for that stage; the top bar's Undo is unchanged.

## Fix — A Disabled Hold Could Still Confirm

`HoldToConfirmButton` runs its 1.5 s ramp in the composition's coroutine scope, outside the gesture handler. Disabling the button mid-hold restarts the gesture handler (its `pointerInput` key changes), but the ramp ran on and confirmed. The handler now stops the ramp and reports *hold cancelled* in a `finally` however the gesture ends, the ramp checks `enabled` before confirming, and it stops writing progress once cancelled (`ensureActive()` after each frame), since a frame already handed to it could resume it once more and leave the ring showing *Holding*.

## Fix — Screens Undid Each Other's Window Settings

`KeepScreenOnEffect`, `ImmersiveModeEffect` and `ScreenBrightnessEffect` each reset the window when they left (screen-on off, bars shown, the brightness they had found). In a navigation transition both screens run their effects together and the outgoing one's clean-up comes last, so it could undo the incoming screen's settings: a night screen left lit or with its bars showing. `WindowRequests` (one per view) now holds each composable's request under its own token: the screen stays on and the bars stay hidden while any screen asks, the newest brightness request wins, and the window's own brightness returns only when the last one leaves. `ImmersiveModeEffect` also hides the bars again on every `ON_RESUME`, since returning from another app or the lock screen shows them. The transitions themselves have not been watched on the phone.

## Fix — Rotating During the Notification Prompt Dropped the Sit

`MainActivity` kept the sit waiting on the `POST_NOTIFICATIONS` answer in a plain field, so rotating while the prompt was up recreated the activity without it and the answer started nothing. `PendingStartState` now saves it (sequence id and depth) in the instance state and `onCreate` restores it before the result arrives. Covered by a test of the save and restore; the activity itself is not driven in a test (it is a Hilt entry point and the app module has no Hilt test setup), and the rotation has not been tried on the phone.

## Fix — Watch Messages Out of Order, and a 12-Hour Arming That Outlasted 12 Hours

`PixelWatchRemGate` sent each message to the watch in a coroutine of its own, so over a slow Bluetooth hop a `query_state` could arrive after the `stop_sampling` sent after it, leaving the watch sampling. Messages now go through one outbox, sent one after another by a single coroutine that ends when the outbox is empty (a later message starts it again), still fire-and-forget. On the watch, `WristNightService` disarmed after `delay(12 h)`, which counts time awake only and stops while the watch sleeps, so the gate could stay armed (and its notification up) long after the night. The disarm now loops on `delay(1 min)` at most and compares `elapsedRealtime()`, which keeps counting through sleep, and the wall-clock deadline saved in `WristArming`, taking whichever comes first. After a long sleep it disarms within a minute of the watch next being awake, not at the exact deadline: no alarm was added to wake the watch for it. Not tried on a watch.

## Fix — A Wrist Tap Also Buzzed the Phone

A watch tap went to the same `LiminalController.tap()` and `SessionController.recordCountTap()` as a tap on the phone, which tick the phone's vibrator, so the phone on the nightstand or mattress buzzed alongside the watch's own tick. Both take `feelOnPhone` (default `true`), and the wrist tap handlers pass `false`: the bookmark, wake acknowledgement or bead is recorded and the watch ticks, but the phone does not. A bell (a Count stage ending, the WBTB wake bowl stopping) behaves as before.

## Fix — TalkBack Could Reach Controls Under the Veil

The Zero-Photon veil is drawn over the session screen, but the canvas and the Pause, Skip and End controls under it stayed in the accessibility tree, so TalkBack could find and press controls the user could not see. `Modifier.hiddenUnderVeil(veiled)` (in `:core:designsystem`) clears their semantics while the veil is down, so TalkBack reaches only the veil, whose own tap and long-press actions count a breath or wake the screen; they return with the light. Not tried with TalkBack on the phone.

## Fix — Settings Switches, the Volume Slider and the Duration Steppers for TalkBack

A Settings switch row was three TalkBack stops (title, subtitle, a bare switch) and only the switch toggled; the row is now one `toggleable` switch (`Role.Switch`) that reads its title, subtitle and state, and a tap anywhere on it toggles. The bell volume slider had no label; it now says *Bell Volume* and its value (*60 percent*). In `DurationPicker` a step that would cross a bound was disabled, so a 10 s minimum could not be reached from 12 s with the −5 s button; a step is now enabled whenever the value is not at that bound, and stops on it. Each unit's value is a polite live region (*10 seconds*), so a step is announced without TalkBack's focus leaving the button.

## Fix — Layouts That Crushed at 200 % Font

At 200 % font on a small phone, four Sequences layouts clipped or wrapped. `SingleChoiceRow` (`:core:designsystem`) is now the depth dial on the Start sheet and the wave's *Tone / Vibration / Both* choice: a segmented row as before, and from 150 % font (`isLargeFontScale()`) a list of radio rows one under another, with the same test tags. The Count stage's Short and Deep target rows put their label above the stepper and *Auto* chip at that size. The editor's top bar keeps its title on one line and shows *Start* as its icon alone, labelled for TalkBack. The summary's meditated time uses the session screen's `FittedReadout` (now shared in `feature/sequences/ui`), which shrinks to one line rather than wrapping. Checked in Robolectric at 360 × 640 dp; not looked at on the phone at 200 %.

## Fix — What Each Setting Reaches (#51, part 1)

Settings did not say that *Keep Screen On* and the *Zero-Photon Veil* are for sits (a Liminal night always keeps its black screen on), or that the bell volume, output and *Vibrate with Bell* do not touch a night (it plays on its acoustic profile's own stream and level). Their subtitles now say so, and a note under *Audio & Haptics* scopes the section to Sequences. *Dim After* is the veil's delay, so its chips are disabled while the veil is off. Not changed: `defaultStageBell` and `defaultFinalBell` stay in `ZenSettings` without a Settings control. The editor reads them for a new stage's bell and a new sequence's final bell, and each sequence's bells are chosen in the editor.

## Fix — The Sequence List Did Not Lead Back to a Running Sit (#51, part 2)

Only Home had a banner back to a running practice, so from the sequence list, where a sit is started, a second *Start* was simply refused. The list now shows *A sit is running — return to it* above the cards while `SessionController` holds an unfinished sit, and a tap opens the session screen. A running night is not offered here: the Sequences feature has no route into Liminal, and Home's banner already leads back to it.

## Fix — Insights and the Watch Were Hard to Find (#51, part 3)

Insights, which compares sits with nights, was reachable only from a button inside Liminal, and the watch's setup only from the bottom of Liminal's night plan, out of sight of anyone who only sits, although a wrist tap also counts mala beads. Insights now has its own Home card (`LiminalInsightsFeatureEntry`, after Liminal), and Settings has a *Pixel Watch (optional)* section that says what the watch does in each practice, with a button to tonight's plan (`navigateToNightSetup`). Kept as designed, after review item #51's question: the ▶ on a sequence card starts a *Daily* sit at once, while the editor's *Start* opens the depth sheet (plan 0003 §2.1); the card's tune button opens the same sheet.

## Fix — Repeat Blocks Could Unroll Into Tens of Thousands of Stages

Each Repeat block allows 8 steps × 108 rounds with breaks (971 played stages), and a sequence 50 stages, so a sit could unroll into about 48 000 stages, and the whole unrolled plan is written to DataStore on every change during a sit. `SequenceRules.PLAYED_STAGES_MAX` (1 000) caps what one sit plays, counted by `StageSpec.playedStages`. The editor refuses any edit that would take the sequence past it (`SequenceEditorViewModel.edit`), and adding a stage stops at it. The Repeat sheet disables the rounds stepper, the presets and *Add step* where they would go over, and says why. The cap is not enforced when a sit starts: a sequence saved over it before this change (no template comes near) still plays in full, and still saves its whole plan on every change.

## Fix — The Summary and the History Disagreed by a Second

The live summary showed the runtime's exact milliseconds, which `formatTimer` floors, while the log stores the time sat rounded to the nearest second, which the history shows, so one sit could read 20:34 on the summary and 20:35 in the history. `loggedSeconds` is now the one rounding, used by the log and by `SessionRuntime.toRecord`.

## Fix — Loaded Count Stages Skipped Sanitizing

`StageEntity.toDomain` sanitized Repeat stages only, so a malformed or legacy Count row (a target of 0, a milestone beyond the target, a refractory under 0.5 s) reached the editor and the sit as stored. Every loaded spec now goes through `StageSpec.sanitized()`, the same bounds an edit applies. Nothing is written back until the sequence is next edited.

## Fix — The Completion Notification After a Sit Ended by Hand

The optional *sit complete* notification (Settings: *notify gently when a timed practice finishes*) was also posted when the user ended the sit themselves, at the screen, and a sequence with a blank name gave text beginning with a bare separator. `SessionNotifications.postCompletion` now posts nothing for `ENDED_EARLY`, and names an untitled sit *Sadhana*, as the session screen does. A sit cut short by a reboot (`INTERRUPTED`) is logged on the next start and never reaches this notification.

## Fix — A Bell Preview Played On After Rotating

The editor's bell sheet is opened from a plain `remember` (it is not restored after a configuration change), and its preview plays in the view model, which survives one, so rotating mid-preview closed the sheet and left the bell ringing with nothing to stop it. `BellSheet` now stops the preview whenever it leaves composition (a `DisposableEffect`), as it already did on dismiss.

## Fix — The Repeat Editor's Lengths and Step Bell

The Repeat sheet stepped every step and break length by 5 s on a 5 s grid, so a 2–4 s step could not be set and a long one took many taps, and `RoundsRules.STEP_PRESETS` and `REST_PRESETS` were never shown. The steppers now move by 1 s under 10 s (5 s for breaks), 5 s under a minute, 30 s under ten minutes and a minute beyond, snapping to the grid of the range they land in. Each step and the break have their preset chips, and the step bell has the same *Preview* button as the other bells, stopped when the stage sheet closes.

## Fix — A Start Before the Restore Overwrote the Saved Practice (#61)

The coordinator takes its claim from the saved snapshot as soon as the process starts, but the controllers only learn of the saved sit or night when the restore initializer runs. A Start tapped in between (same practice type) passed the claim, found nothing in memory and committed a new practice over the snapshot: the saved one was never logged, and for a night the orphan-memo sweep deleted its voice memos. `SessionControllerImpl.start` and `LiminalControllerImpl.start` now restore first, as `onAlarm` does, so a live saved practice is resumed and the Start answers *busy*, and a stale one is logged as interrupted before the new one begins.

## Fix — A Vibrating Wave Cut Off the Bell Beside It (#62)

The phone has one vibrator, and each `vibrate()` replaces what is playing. When a stage with a vibrating Pranic Wave began with a bell (the start bell, or the bell of the stage before), the wave's first swell and the bell's *Jyoti-safe* swell or strike pulses were started together, and whichever came second cut the other off. `#39` only made the outgoing wave stop first. `PranicWavePlayer.start` now takes `hapticsAfterMs`: the wave's haptics stay off the vibrator for that much wave time (kept across a pause), then join the glide under way, while the tone and the count are untouched. The controller passes `BellCue.hapticSpanMs`: the swell (2 s), the last strike's pulse, or, for a bell with no swell, the 250 ms pulse that stands in for it during a call. A three-strike vibrating bell therefore holds the wave's haptics for 5.25 s.

## Fix — A Sequence Saved Over the Stage Cap Still Started (#63)

`#53` capped a sit at `SequenceRules.PLAYED_STAGES_MAX` (1,000) stages in the editor only, so a sequence saved over it before then still unrolled in full at Start and re-encoded that whole plan into the snapshot on every tap and alarm. `SessionControllerImpl.start` now answers `StartResult.TOO_LONG` for it before claiming anything, and the app says to shorten a Repeat block in the editor. It is refused rather than cut short, so a sit never silently loses its end; the editor already lets a Repeat block shrink.

## Fix — A Practice Finished Unseen During a Wind-Down Lost Its Own (#64)

`PracticeServiceLifecycle` ignored any finished practice while another's wind-down (a sit's ringing-out, a night's fade) was running or done. A practice that started and finished between two collections of the state, so that only its finished state was seen, was therefore never wound down itself: the first practice's wind-down stopped the service while the second's closing sound still played. The lifecycle now remembers whose wind-down it holds (`identity`, the practice's token in both services) and replaces it with a new one for a different finished practice; the same finished practice seen again, by a refresh, still never winds down twice.
