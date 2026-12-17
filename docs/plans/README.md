# Zen Implementation Plans & AI Agent Execution Queue

This directory contains the finalized, ordered engineering plans for **Zen**. An AI coding agent can build the entire application **one milestone at a time** by working straight down the checklist below.

---

## One-by-One Agent Protocol

When asked to *"build the next milestone"* (or *"continue building Zen"*):

1. **Locate the next task:** Find the **first unchecked `[ ]` milestone** in the Master Queue below. Never skip ahead.
2. **Read the active plan:** Read the full specification file for that milestone (`0001`, `0002`, `0003`, or `0004`), paying close attention to concurrency, timing, Room schema, and eyes-closed UX invariants.
3. **Implement & test:** Write production code and tests together (pure timeline/domain logic **test-first**).
4. **Verify before stopping:** Run `./gradlew spotlessApply testDebugUnitTest lintDebug` (plus `assembleRelease` on `M6`). Fix every failure or lint error before finishing.
5. **Update progress & commit:** Mark the completed milestone `[x]` in this file, record any unavoidable API/library adjustments in `docs/plans/<nnnn>-deviations.md`, update the root [`README.md`](../../README.md) (**Status** count and **Features** list) with what the milestone ships, and create a focused Conventional Commit.

---

## Non-Negotiable Guardrails Across All Plans

- **`minSdk = 34` (Android 14+)**, `applicationId = dev.zen.app`, strictly offline (**never add `android.permission.INTERNET`**).
- **AGP 9.x Built-in Kotlin:** Do **not** apply legacy `org.jetbrains.kotlin.android` on Android modules when using AGP 9+; use Hilt `≥ 2.59.2` and matching KSP2. Standardize on **JUnit 4** across JVM, Robolectric, and Compose tests.
- **No `BroadcastReceiver` ANRs:** Never await audio playback inside `goAsync()` or inside a controller `Mutex`. Transition state in `< 50 ms`, launch `BellPlayer` asynchronously in `@ApplicationScope`, and call `pendingResult.finish()` immediately.
- **Zero-Photon & Night-Safe UX:** Active dim veil uses true `#000000` OLED black; night mode (`21:00–07:00`) uses `590 nm` deep red-amber (`B = 0`). Use `1.5 s` progressive haptic press-and-hold (`HoldToConfirmButton`) instead of confirmation popups during sessions.
- **Backup Hygiene:** In `v2` (`0004` `U1`+), disable app backup (`android:allowBackup="false"`) and exclude all sensitive `root`, `database`, `file`, `sharedpref`, `external`, and `device_*` domains from both `<cloud-backup>` and `<device-transfer>` in `data_extraction_rules.xml` and `backup_rules.xml` across `:app` and `:wear`.

---

## Master Milestone Queue (`16` Milestones, Ranked `P0` → `P3`)

### Phase 1 (`P0`): App Foundation & Kriya Sadhana Sequencer — [`0001-meditation-interval-timer.md`](0001-meditation-interval-timer.md)

- [x] **M0 — Repository Scaffolding & Build Logic:** Gradle wrapper, `libs.versions.toml` (`minSdk = 34` for Pixel 9 Pro XL), `build-logic` convention plugins, Spotless + Lint, empty `:app` shell (`assembleDebug` green).
- [x] **M1 — Core Modules & App Shell:** `core/common`, `core/designsystem` (`ZenTheme` w/ `#000000` LTPO OLED & `590 nm` Night Amber, `FeatureEntry`, `TimerRing`, `HoldToConfirmButton`), `core/datastore` (backup-isolated), `core/database` v1 (`sequences`, `stages`, `session_log`), Home Hub & Settings.
- [x] **M2 — Sequences Data, Templates & Editor:** Polymorphic stages (`Timed`, `Count` Zero-Look Mala, `OpenHorizon` Paravastha), stable-ID Room upsert, **Kriya Sadhana** & calm templates, List & Editor screens (ViewModel-owned 500 ms autosave buffer).
- [x] **M3 — Synthesized Audio & Pixel Rich Haptics:** `tools/bellsynth/bellsynth.py` + `res/raw/` bowls/gongs, `BellPlayerImpl` (`-54..0 dB` bedside whisper attenuation + `1%–100%` gain, 1 player per strike, single audio focus, muted-stream warning), `HapticCuePlayerImpl` (`PRIMITIVE_LOW_TICK` bead/milestone ticks, `PRIMITIVE_SLOW_RISE` hold ramp, `jyotiSwell`).
- [x] **M4 — Shared Scheduling & Session Engine:** Pure `SessionTimeline` (test-first), `core/scheduling` (`AlarmClockSchedulerImpl`, `WakeLockScheduler`, `TimeChangeReceiver`), `SessionControllerImpl`, `SessionService` (`specialUse` FGS + ringing-out tail), `BellAlarmReceiver`.
- [x] **M5 — Eyes-Closed Session UI, Summary & History:** Immersive `Timed` / `Count` (full-screen tap + `KEYCODE_VOLUME_DOWN`) / `OpenHorizon` UI, `#000000` OLED veil, `HoldToConfirmButton`, Summary, History, Home active banner.
- [x] **M6 — Polish, Accessibility & Signed Release:** TalkBack + `200%` font scaling, adaptive vector launcher icon, R8 `assembleRelease` verification, signing docs.

### Phase 2 (`P1`–`P2`): Liminal OBE & REM Sleep Cueing Lab — [`0002-liminal-obe-rem.md`](0002-liminal-obe-rem.md)

- [x] **L1 — Liminal Totems, Room v2 & Pillow dB Calibration:** Synthesize `totem_theta_shimmer`, `totem_crystal_drop`, `totem_distant_bowl`; `ZenDatabase` `MIGRATION_1_2`; `:feature:liminal` scaffold & interactive `-54 dB..-6 dB` Pillow Whisper-Floor Calibration wizard.
- [x] **L2 — Pure `LiminalTimeline` & Overnight Ghost Chime Engine:** Test-first `LiminalTimeline` (`PASSIVE_TLR` & `WBTB_CANWILD`, 3-pulse dB micro-escalation ladders, bookmark pulse cancellation), `LiminalControllerImpl`, `LiminalService`, `LiminalAlarmReceiver`.
- [x] **L3 — Bedtime Totem Conditioning, 590 nm Night Screen & Morning Recall:** 3-min pre-sleep conditioning screen, `#000000` + `590 nm` Night Screen with Blind 1-Tap Phenomenon Bookmark, Morning Sweet-Spot Correlation Summary & History.
- [x] **L4 — Mattress Accelerometer Stillness Gate (`P2`):** `RemGate` + `MattressAccelerometerGate` (6-min pre-window low-power sampling for beside-pillow/mattress placement, toss-and-turn deferral, immediate unregister, charging safety warning) + synthetic trace unit tests.

### Phase 3 (`P2`–`P3`): Kriya Pacer, Depth Dial, Fitbit Sync & Pixel Watch — [`0003-kriya-pacer-and-mastery.md`](0003-kriya-pacer-and-mastery.md)

- [x] **K1 — Organic Pranic Wave Pacer (`P2`):** Real-time PCM `AudioTrack` spinal breath glide synthesizer + haptic sync + physiological breath-slowing curve + `autoCountFromWave` option.
- [x] **K2 — Sadhana Depth Dial & Ascending Stage Bowls (`P2`):** `Short · Daily · Deep` non-destructive Start scaler + 4 pitched bowls (`bellsynth.py`) for ascending harmonic stage progression.
- [x] **K3 — Dark-Screen 2-Finger Voice Recall (`P3`):** Eyes-shut 2-finger hold offline `.m4a` voice memo recorder on the Night Screen + Morning Summary playback & disk cleanup.
- [x] **K4 — Sadhana ↔ Liminal Insights & Fitbit `Health Connect` REM Overlay (`P3`):** Offline correlation card pairing evening Kriya/*Paravastha* sits with early-morning OBE bookmarks + Android 14 `Health Connect` Fitbit REM stage overlay & `REM Hit Rate` window advisor.
- [x] **K5 — Optional Pixel Watch 1st Gen Companion (`:wear`, `P3+`):** Offline Wear OS module (`MessageClient` + `HealthServicesClient`) for live wrist HR/stillness REM gating, silent wrist Ghost Tap cues, and 1-tap wrist Bookmarks / Mala counts.

### Post-Plan Additions

- [x] **R1 — Repeat Stages (Rounds):** a `ROUNDS` stage kind (named steps × N rounds, optional break between rounds, a bell at each change), Room v6 (`MIGRATION_5_6`), unrolled into Timed stages at Start so the session engine is unchanged. Notes in [`0003-deviations.md`](0003-deviations.md#r1--repeat-stages-rounds).

### Phase 4 (`v2` Redesign): The Disappearing Instrument — [`0004-the-disappearing-instrument.md`](0004-the-disappearing-instrument.md)

[Open the implementation and testing guide](0004-field-guide.html) for feature paths, expected results and a 30-step checklist.

- [x] **U1 — Sovereign Light & Visual Foundation:** `allowBackup="false"` and full domain exclusions across `:app` and `:wear` (`check_release.py` audited), fail-closed `SovereignWristLink` blocking non-qualified Wearable Data Layer traffic and replies, `LightPolicy` (`DAY | NIGHT_SAFE | BLACK`) with durable Night-safe latch (`Use daytime light` release), closed WCAG-tested Night-safe palette (`#000000` / `#E05A00` / `#C85A00` / `#6E3200`) with `120 ms` fade-to-black / `180 ms` reveal choreography and Skia raster tests, black startup surface, and `QuietHeader` / `PrimaryAction` / `InstrumentAxis` / `NightSafeSheet` pilot on `SettingsScreen`. Notes in [`0004-deviations.md`](0004-deviations.md#u1--sovereign-light-and-visual-foundation).
- [x] **U2 — Sanctum & Sequence Instrument:** Retired 4-tab bar in favor of Sanctum (`Sit | Tonight` `56 dp` selector with tap + gated horizontal swipe), deterministic `SanctumFaceResolver` with editable circadian night window, fixed `Studio` / `Journal` doors, quiet `Instrument` menu, exception-only `ReadinessClassifier`, truthful mixed-unit `SequenceScore`, non-destructive editor `Short · Daily · Deep` preview, stage-honest `SessionAperture` with monotonic `PranicWaveMath` phase tracking, phase-linked `WaveSculptor` (`144–216 Hz` + ratio link + hold/accessible preview + Evolution cap ghost trace), and Floor Finder (`AudioRouteMonitor` route invalidation, `CalibrationFingerprint` match, horizontal threshold notch, and second-pass audibility bracket keeping the quieter floor). Notes in [`0004-deviations.md`](0004-deviations.md#u2--sanctum-and-sequence-instrument).
- [x] **U3 — Blind Interaction & Durable Sensory Runtime:** Pure `BlindInputReducer` tap/hold/memo ownership, `SensoryArbiter` priority serialization, acknowledgement-after-save, stable `practice_token` idempotent Room v7 finalization, and Wear v2 handshake/HR audit. Notes in [`0004-deviations.md`](0004-deviations.md#u3--blind-interaction-and-durable-sensory-runtime) (Pixel 9 Pro XL live `v6 -> v7` upgrade verified; manual sealed-ears & Pixel Watch hardware checks remain open).
- [ ] **U4 — Recall-First Journal & Uncertainty Canvas:** Night-safe first-light raw recall draft (`Save` / `Later` / `Use daytime light`), aligned 4-track `NightTrace` with explicit `Unknown` bands and event list, and denominator-backed comparison questions. Engineering notes in [`0004-deviations.md`](0004-deviations.md#u4--recall-first-journal-and-uncertainty-canvas). This box stays open until the §9.3 physical pass is recorded.
- [ ] **F1 — Resonance Carry:** Versioned `ResonanceDescriptor`, deterministic strike-free night variants (`bellsynth.py`), matched floor calibration fingerprint, dusk sit-to-night bridge selection, and Room v8 provenance. [Implementation and tests](0004-deviations.md#f1--resonance-carry) are in place. The physical Pixel listening check remains open.
- [ ] **F2 — Threshold Bracket:** Pure `ReturnAnchorReducer`, bounded two-block WBTB return-to-quiet observation, optional touch witness and passive wrist annotation, explicit uncertainty brackets, and Room v9 observations. [Implementation and tests](0004-deviations.md#f2--threshold-bracket) are in place. Physical Pixel and Watch checks remain open.
- [ ] **F3 — Silent Glyphs:** Five relative tactile night gestures with visible/haptic rehearsal, provisional vs. edited phenomenon tags, event UUIDs, and Room v10 event provenance. [Implementation and tests](0004-deviations.md#f3--silent-glyphs) are in place. Blind trials and latency checks remain open.
- [ ] **F4 — Somatic Arrival:** Confidence-gated 90 s seated respiratory-motion cadence estimator plus manual 5-tap rhythm alternative, separate zero-hold arrival prelude, and opt-in Room v11 aggregates. [Implementation and tests](0004-deviations.md#f4--somatic-arrival) are in place. Motion estimation remains debug-only pending physical trials.
- [ ] **F5 — Ground Key:** Physical-feasibility-gated paired toe-knock accelerometer recognizer (`100 Hz`), stage-specific count/boundary-wait authority, full-duplex interference masking/refusal, and Room v12 calibrated profiles. [Developer trial and tests](0004-deviations.md#f5--ground-key) are in place. Release remains blocked on physical validation.
- [ ] **F6 — Silence Covenant:** Explicit all-output `SilenceContract`, 12-minute post-bookmark/memo shelter, `Quiet until morning`, strict-silent fail-closed wrist delivery without sound fallback, and Room v13 delivery/suppression ledger. [Phone implementation and tests](0004-deviations.md#f6--silence-covenant) are in place. Wrist delivery remains blocked.
