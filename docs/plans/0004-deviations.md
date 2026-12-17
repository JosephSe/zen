# Plan 0004 Deviations & Physical QA Log

This document records implementation adjustments and physical-device QA evidence for [`docs/plans/0004-the-disappearing-instrument.md`](0004-the-disappearing-instrument.md) on integration branch `v2`.

## U1 — Sovereign Light and Visual Foundation

1. **Full Domain Exclusions & Legacy Backup Disclosure (`U1.1`):**
   - `:app` now sets `android:allowBackup="false"` and attaches both `@xml/data_extraction_rules` and `@xml/backup_rules` (matching `:wear`). Both modules declare zero `<include>` tags and exclude all nine Android backup/extraction storage domains (`root`, `database`, `file`, `sharedpref`, `external`, `device_root`, `device_database`, `device_file`, `device_sharedpref`) across `<cloud-backup>`, `<device-transfer>`, and `<full-backup-content>`.
   - `tools/releasecheck/check_release.py` now parses merged `debug` and `release` manifests and backup XMLs for both `:app` and `:wear`, verifying no network permissions, `allowBackup="false"`, zero `<include>` entries, full 9-domain exclusions, and survival of `@xml/data_extraction_rules` and `@xml/backup_rules` after R8 resource shrinking.
   - Per Honesty Gate 5, `SettingsScreen` and its `NightSafeSheet` disclose that disabling backup on update does not remotely erase older backups already stored in Google Drive or Android system backup, and direct the owner to **Android Settings → System → Backup** (or **Google Drive → Backups**).

2. **Shared Fail-Closed Wearable Data Layer Adapter (`U1.1`):**
   - `SovereignWristLink` in `core/wrist` wraps `GmsWristLink` and defaults to `WristTransportPolicy.STRICT_OFFLINE_BLOCKED`. Under the default policy, `transportAvailable == false`, and `reachable()`, `send()`, `reply()`, and `acceptIncoming()` all return `false` without invoking Play Services `CapabilityClient` or `MessageClient`.
   - Both `ZenWristListenerService` (`:app`) and `WristListenerService` (`:wear`, including `handleGhostTap` decline replies) gate incoming `MessageEvent` handling on `link.acceptIncoming(sourceNodeId)`, blocking legacy incoming messages and replies in one shared contract.
   - `WristLink` retains default `transportAvailable = true` on the interface so existing protocol and gate unit-test fakes in `:feature:liminal` and `:wear` remain decoupled, while `WristLinkSovereigntyTest`, `ZenWristListenerServiceTest`, `WristListenerServiceTest`, and `WristScreenTest` directly verify both `STRICT_OFFLINE_BLOCKED` and `NEARBY_ISOLATED_TRIAL` (`node.isNearby == true` filtering on discovery, incoming acceptance, and replies).
   - `:wear` replaces the platform `@android:drawable/ic_menu_compass` launcher icon with a closed Night-safe vector (`@drawable/ic_launcher_wrist`, `#C85A00` on `#000000`) and discloses `Companion link unavailable in strict-offline mode` / `Use phone controls`.

3. **Closed Night-Safe Palette Contrast & Black-Mediated Transitions (`U1.2`):**
   - To satisfy both `B == 0`, `G <= 0x5A` (`90`) and WCAG 2.1 contrast (`>= 4.5:1` for normal text, `>= 3.0:1` for essential graphical outlines), `NightAmberColorScheme` uses `#000000` background/surface, `#E05A00` (`5.63:1`) for `onBackground`, `onSurface`, and `onSurfaceVariant` (distinguishing secondary text by size/weight rather than low-contrast dimness per §3.1), `#C85A00` (`4.92:1`) for `primary` and `outline`, `#6E3200` for decorative `hairline` / `outlineVariant`, and `#F04600` (`5.57:1`, `G = 70 <= 90`) for `error` (raising the previous `#D92B00` `4.30:1` error token above `4.5:1`). Container tokens (`#1A0900`, `#140700`, `#170800`, `#1A0500`) pair with `#E05A00` / `#F04600` at `>= 5.2:1`.
   - Replaced per-channel `animateColorAsState` crossfading in `ZenTheme` (which interpolated blue/white intermediate colors when switching between `CalmLight`/`Dynamic` and `NightAmber`) with `120 ms` fade-to-black (`#000000`), atomic token swap while black, and `180 ms` reveal, bypassing animation when `ANIMATOR_DURATION_SCALE == 0f` (`reducedMotion`).
   - `Theme.Zen` now sets `android:windowSplashScreenAnimatedIcon="@android:color/transparent"` over `@android:color/black`, and `MainActivity` holds a pure `#000000` frame until the first persisted `ZenSettings` emission arrives (and while routing directly into an active sit or night on fresh launch), eliminating startup flashes of the `#FFE6E8E6` launcher star or default `CalmDark` tokens.

4. **Primitive Pilot Scope (`U1.3`):**
   - `QuietHeader`, `PrimaryAction`, `InstrumentAxis` (`1f / density` dp physical-pixel decorative rule), and `NightSafeSheet` are piloted on `SettingsScreen` so the existing four-tab shell (`HUB`, `SADHANA`, `LIMINAL`, `INSIGHTS`) remains intact and operable until `U2` replaces the top-level topology.

### Physical QA Record (`U1`, §9.3)

| Field | Recorded Value |
|---|---|
| Date (UTC) | `2026-12-13` |
| Phone device | Google Pixel 9 Pro XL (`komodo`, serial `47221FDAS006J4`) |
| Phone OS / API | Android `17` (API `37`) |
| Phone build fingerprint | `google/komodo/komodo:17/CP3A.261005.005/16271449:user/release-keys` |
| Watch device | Not connected over ADB during this cycle |
| Radio state | `airplane_mode_on = 0` (WAN radios active, not isolated) |
| Installed permissions (`dev.zen.app`) | `POST_NOTIFICATIONS` (granted), `health.READ_SLEEP` (granted), `RECORD_AUDIO` (not granted), `USE_EXACT_ALARM`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `VIBRATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`; zero network permissions |
| Acoustic route | Phone speaker (`Next to Pillow (Quiet)` profile, `-6 dB` floor / `-3 dB` cue) |

**Observed on physical Pixel 9 Pro XL:**
- `./gradlew :app:installDebug` installed in place over prior `94bdbb8` install without clearing user data.
- `adb shell dumpsys package dev.zen.app` confirmed `ALLOW_BACKUP` was removed from `flags` (`flags=[ DEBUGGABLE HAS_CODE ALLOW_CLEAR_USER_DATA ]` vs. prior `ALLOW_BACKUP KILL_AFTER_RESTORE`) and zero network permissions exist.
- Cold launch (`am start -W -n dev.zen.app/.MainActivity`) succeeded (`LaunchState: COLD`, `TotalTime: 600 ms`) with the 4-tab Hub rendering cleanly.

**Remaining mandatory hardware QA blockers before merging PR into `v2`:**
- **Pixel 9 Pro XL dark-room & accessibility walkthrough:** Verify visually in a dark room that cold launch, process-death active-night recovery, and Day → Night-safe (`120 ms` / `180 ms`) transition emit zero app-owned white flash (noting OS mic indicator / system bars separately), and verify TalkBack + `200%` font scale on `SettingsScreen` and `NightSafeSheet` (phone was unplugged before completing the interactive dark-room pass).
- **Pixel Watch 1st Gen (`:wear`):** Sideload `:wear` onto physical Pixel Watch 1st Gen and confirm `#000000` launch with no white/compass splash leak, `Companion link unavailable in strict-offline mode` / `Use phone controls` UI, and zero Data Layer payload/reply transmission.

---

## U2 — Sanctum and Sequence Instrument

1. **Sanctum Topology, Face Resolver & Editable Circadian Window (`U2.1`):**
   - Retired the 4-tab `ZenBottomBar` and `ZenInstrumentTopBar` (`ZenAppChrome.kt` removed) in favor of Sanctum (`HomeRoute`) with `QuietHeader("Zen", actionLabel = "Instrument")`, a `56 dp` `Sit | Tonight` segmented control supporting tap and gated horizontal swipe (`≥ 48 dp` travel, `|dx| ≥ 1.5 × |dy|`), and fixed `56 dp` `Studio` / `Journal` text doors that disappear on nested and active routes.
   - `SanctumFaceResolver` enforces `activeRuntime > explicitRoute > unexpiredManualFace > userScheduleSuggestion > lastFace` using an editable `NightWindowSchedule` in `ZenSettings` (default `21:00–07:00`, shift-work presets in Settings). Open Sanctum holds its resolved face in memory so a `06:59 → 07:00` clock tick never rearranges an open route beneath the user's finger.
   - `ReadinessClassifier` surfaces only actionable `BLOCKING` / `DEGRADED` exceptions immediately above `Begin` / `Hold 1.5 s to arm`; healthy diagnostics and informational watch/Health Connect states stay out of Sanctum. Legacy routes (`SequencesListRoute`, `LiminalHomeRoute`, `LiminalInsightsRoute`, `NightSetupRoute`, etc.) remain registered for deep links (`ACTION_VIEW_PERMISSION_USAGE`).

2. **Truthful `SequenceScore`, Non-Destructive Editor Depth Preview & `SessionAperture` (`U2.2`):**
   - `SequenceScoreMapper` formats mixed-unit summaries (`"9 min timed + 24 breaths + open rest"`) without collapsing Count stages or OpenHorizon into fabricated minutes, while preserving the legacy `SequenceSummary.label()` helper for existing unit-test contracts.
   - `SequenceEditorScreen` replaces `StageStrip` with truthful summaries, an explicit `"Editing saved practice"` vs. `"Previewing Short/Deep — saved values unchanged"` banner, and a non-destructive `Preview depth` bar (`Short · Daily · Deep` + `Begin with these values`) that never mutates saved Room data. Drag-handle reorder emits one H1 detent (`beadTick()`) per slot crossed while preserving 500 ms autosave, grouped Undo, TalkBack move actions, and Repeat caps (108 rounds / 1,000 expanded stages).
   - `SessionScreen` replaces `TimerRing` (and deletes the independent 4-second breathing glow) with `SessionAperture`: a single `120°` `2 dp` Timed arc, single Count bead notch, open-ended OpenHorizon horizontal line with minimum notch, and two-line Repeat step/round display, reading monotonic `PranicWaveMath` elevation whenever a stage has a wave.

3. **Phase-Linked `WaveSculptor` & Floor Finder Calibration Fingerprint (`U2.3`):**
   - `WaveSculptorCanvas` plots one horizontal `144–216 Hz` synthesis-pitch cycle with four `48 dp` drag handles (`0.5 s` steps), inhale/exhale ratio linking, press-and-hold (plus accessible Start/Stop) one-cycle preview (`≤ 60 s`, `120 ms` raised-cosine release fade in `PcmWaveSynth` / `PranicWavePlayerImpl`), live phase cursor, and optional Evolution cap ghost trace. At `200%` font scale, the canvas becomes decorative while accessible numeric controls stay primary.
   - Because Room remains at `v6` through `U2` (Plan 0004 §7.2; `liminal_profiles.calibration_fingerprint_json` is scheduled for `F1` Room `v8`), `U2.3` persists per-profile `CalibrationFingerprint` (`routeId`, `routeLabel`, `audioOutputName`, `streamStep`, `soundId`, `envelopeVersion`, `placementModeName`, `bracketMinDb`, `bracketMaxDb`) in non-backed-up `ZenSettings` DataStore via `CalibrationFingerprintCodec`.
   - `AndroidAudioRouteMonitor` uses `AudioManager.registerAudioDeviceCallback` to detect route changes (`[S12]`), stopping an in-progress calibration ladder immediately on route change and invalidating `"Calibrated"` status whenever route, stream, volume step, tone, or placement changes. An optional second pass computes `AudibilityBracketResult`, flagging `> 6 dB` divergence (`Room or placement changed — keep the quieter plan or retry`) and always retaining the quieter floor without raising output.

### Physical QA Record (`U2`, §9.3)

| Field | Recorded Value |
|---|---|
| Date (UTC) | `2026-12-13` |
| Phone device | Google Pixel 9 Pro XL (`47221FDAS006J4`) — connected via USB in `unauthorized` ADB state during build/test run |
| Watch device | Not connected over ADB during this cycle |
| Automated gates | `./gradlew spotlessApply testDebugUnitTest lintDebug` **PASS** (all 11 modules); `./gradlew assembleDebug :app:assembleRelease :wear:assembleRelease` **PASS**; `python3 tools/releasecheck/check_release.py` **PASS** |

**Remaining mandatory hardware QA blockers before closing `U2` physical verification:**
- **Pixel 9 Pro XL (`47221FDAS006J4`):** Authorize USB debugging, sideload `U2` APK in place (`:app:installDebug`), verify Begin from pinned sit in `≤ 2` deliberate actions with zero unrelated diagnostics, verify `Sit | Tonight` face switching (tap + gated swipe), `Studio`/`Journal` Back return, `SequenceScore`, `SessionAperture`, `WaveSculptor` hold audition, and Floor Finder route invalidation + second-pass bracket on hardware (plus `200%` font scale and TalkBack walkthrough).
- **Pixel Watch 1st Gen (`:wear`):** Confirm existing Count behavior remains unchanged or honestly unavailable under `STRICT_OFFLINE_BLOCKED` transport policy.

---

## U3 — Blind Interaction and Durable Sensory Runtime

1. **Pure `BlindInputReducer` & Blind Field UI/Semantics (`U3.1`):**
   - Extracted pointer/key/focus/timer arbitration into `:core:common`'s pure `BlindInputReducer` (`220 ms` / `< 12 dp` tap, `900 ms` single-finger reveal hold, `400 ms` 2-finger memo hold on `NIGHT_ACTIVE` with voice enabled, cancellation on 3rd pointer / cancel / focus loss, `reveal -> release -> destructive-hold` ordering, and `4 s` reveal auto-hide frozen by touch or accessibility focus).
   - Wired `BlindInputController`, `blindInputSurface`, and `trackRevealContact` (`core/designsystem`) across `SessionScreen` (zero-photon veil during Count/Timed/OpenHorizon sits, Volume Down pass-through, `Return to darkness`, frozen under-veil `displayModel`) and `NightScreen` (4 s initial status fade to pure `#000000` canvas, no `LiveRegionMode` speech interruptions, TalkBack custom actions, and hidden-control semantics pruning under darkness).
   - Wrapped `BlindInputController.syncAndNotify` state updates inside `Snapshot.withMutableSnapshot` so release-gating invalidates Compose state deterministically both on device and under paused Compose test clocks.

2. **`SensoryArbiter`, Acknowledgement-After-Save & Room `v7` (`U3.2`):**
   - Added `SensoryArbiter` (`core/audio`) serializing audio and haptic cue emission by priority tier with `HapticCapabilities` gating (including fallback tick scaling on devices lacking `PRIMITIVE_LOW_TICK`), `USAGE_TOUCH` vs. `USAGE_ALARM` separation, and wave-pause coordination (`PranicWavePlayer`).
   - Introduced `PracticeInput`, `PracticeReceipt`, and bounded high-water `ReceiptLedger` (`core/common`, `core/wrist`) persisted in `SessionRuntimeCodec` and `NightRuntimeCodec`; `SessionControllerImpl` and `LiminalControllerImpl` advance `claimedOutputSeq` before side effects and withhold receipts + haptics if DataStore persistence fails (`IOException` rollback).
   - Upgraded `ZenDatabase` to schema **v7** (`MIGRATION_6_7` + exported `7.json`) adding `practice_token` columns and unique partial indices (`index_session_log_practice_token`, `index_liminal_sessions_practice_token`) plus `insertIdempotent` / `insertSessionWithEventsIdempotent` in `SessionLogDao` and `LiminalDao` to prevent duplicate completion rows across process kills and redelivery.

3. **Pure Kotlin v2 Wrist Codec & Wear Platform Hardening (`U3.3`):**
   - Because `:core:wrist` is pure Kotlin without `kotlinx-serialization` (and unit tests run without Android `org.json` stubs), implemented a deterministic escaped pipe-delimited UTF-8 codec in `WristProtocol` (`PROTOCOL_VERSION = 2`, `HANDSHAKE`, `HANDSHAKE_ACK`, `PRACTICE_INPUT`, `PRACTICE_RECEIPT`), refusing mismatched versions with `REASON_UNSUPPORTED_VERSION` while keeping `SovereignWristLink` fail-closed in `STRICT_OFFLINE_BLOCKED`.
   - Hardened `WristRemClassifier` / `WristSamplingSession` to reject HR samples older than `WristVerdicts.MAX_AGE_MS` as `WristVerdict.UNKNOWN`, gated `WristNightService` background HR with `BODY_SENSORS_BACKGROUND` (`maxSdkVersion="35"`) / `READ_HEALTH_DATA_IN_BACKGROUND` (`API 36+`) and a `60 s` (`FOREGROUND_HR_MAX_MS`) foreground-only cap emitting `UNKNOWN` thereafter, added `350 ms` ambient-to-active wake-guard suppression + 4 s idle fade / 900 ms reveal + max-1 `pendingTap` bound on `WristActivity`, and refused Ghost/feather cues on watches lacking both `PRIMITIVE_LOW_TICK` and `hasAmplitudeControl()`.

### Physical QA Record (`U3`, §9.3)

| Field | Recorded Value |
|---|---|
| Date (UTC) | `2026-12-13` |
| Phone device | Google Pixel 9 Pro XL (`47221FDAS006J4`, `komodo`, Android 17 / API 36+ debug) — authorized over USB ADB |
| Watch device | Not connected over ADB during this cycle |
| Automated gates | `./gradlew spotlessApply testDebugUnitTest lintDebug` **PASS** (all 11 modules); `./gradlew assembleDebug :app:assembleRelease :wear:assembleRelease` **PASS**; `python3 tools/releasecheck/check_release.py` **PASS** |
| In-place Pixel upgrade (`v6 -> v7`) | `./gradlew :app:installDebug` installed over prior `2026-11-30` / `2026-12-13` data without clearing app data; `am start -W -n dev.zen.app/.MainActivity` succeeded (`WaitTime: 535 ms`), process `dev.zen.app` stayed alive (`pid 19482`), `dumpsys dbinfo dev.zen.app` confirmed `/data/user/0/dev.zen.app/databases/zen.db` opened cleanly (`WAL`, `COMMIT` succeeded), zero `AndroidRuntime:E` / `SQLiteLog:E` / `Room:W` errors |

**Remaining manual & hardware QA blockers for `U3`:**
- **Pixel 9 Pro XL manual posture / sensory pass:** Eyes-closed Count + `1.5 s` Skip/End holds with sealed ears in intended posture to confirm tactile confirmation without visual glare and zero accidental `End` during reveal holds.
- **Pixel Watch 1st Gen (`:wear`):** Pair watch over ADB Wi-Fi, sideload `:wear`, verify ambient wake touch does not emit a Count/bookmark tap, verify `350 ms` wake guard, verify `PRIMITIVE_LOW_TICK` / unsupported-motor refusal, and verify denied-HR / 60 s foreground cap paths.


## U4 — Recall-first Journal and uncertainty canvas

U4.1–U4.3 are implemented on this branch. The plan checkboxes stay open until the physical pass below is recorded. Room stays at v7.

1. **No episode-duration band (`U4.2`):** v7 has no episode-duration field. That band is F3. The trace does not invent one.
2. **No carried-tone link (`U4.2`):** F1 is not shipped. The practice track is the qualifying sits in the preceding 8 hours, using the existing sit minimum.
3. **Window controls instead of pinch-zoom (`U4.2`):** Previous, Whole night, and Next are the navigation. A full window opens each half. A zoomed window pans by half its span and keeps that span. A drag does not shrink the night toward one millisecond. Step zero restores the whole night.
4. **Uncertain cues are counted, not plotted (`U4.2`):** v7 has no per-event timestamp for a cue whose delivery time is unknown. A mismatch between `cuesFired` / `cuesDeferred` and timestamped events is a count, not a mark at a made-up time.
5. **Legacy unanswered nights do not nag (`U4.1`):** Sanctum's "Keep last night's recall" line is written only when U4 finalizes a night whose recall is still unanswered. Opening an older unanswered night still shows first light until Save, Later, or Show evidence. A replay after Save does not write the line again.
6. **One sleep source (`U4.2`, `U4.3`):** More than one Health Connect origin, with none chosen, draws no spliced hypnogram and the comparison leaves that night's stages out. Contradictory stages inside one origin are Unknown. A chosen origin is the one used. `SLEEPING` and `UNKNOWN` are not Light. A missing read is not a hypnogram.
7. **Daytime light on the journal night (`U4.1`):** The summary route does not force Night Amber and does not re-latch when an older night is opened. "Use daytime light" clears the latch and, inside the night window, turns auto night amber off so the clock does not restore it. An explicit Night Amber theme on that button returns to Calm dark. The instrument sheet still restores the non-amber theme remembered in this process.
8. **Draft file, not a new Room column (`U4.1`):** Unconfirmed text lives in `recall_drafts`, which backup rules already exclude with every shared-preference domain. Schema values above 1 are left unread and unwritten. Text is bounded to 4,000 characters and the file keeps the newest 24 drafts. Save writes the existing night notes and `COMPLETE`. Later writes `LATER` and does not replace those notes with the draft. The trace keeps a Save this recall action until the night is `COMPLETE`, so Later and Show evidence can still be committed. A completed recall shows the committed note, not an older draft.

### Physical QA Record (`U4`, §9.3)

| Field | Recorded Value |
|---|---|
| Date (UTC) | `2026-12-14` |
| Phone device | Not connected. `adb devices -l` listed no devices. |
| Watch device | Not connected over ADB during this cycle |
| Automated gates | `./gradlew spotlessApply testDebugUnitTest lintDebug` **PASS**; `./gradlew assembleDebug :app:assembleRelease :wear:assembleRelease` **PASS** on the tree before the committed-note display fix, then `:feature:liminal:testDebugUnitTest --tests dev.zen.feature.liminal.ui.summary.NightSummaryViewModelTest` **PASS** and `:app:assembleRelease :wear:assembleRelease` rebuilt after that fix; `python3 tools/releasecheck/check_release.py` **PASS** |
| Robolectric | Not treated as hardware validation |

**Not observed.** No Pixel 9 Pro XL or Pixel Watch session was run for U4. The following §9.3 rows are open: dark-adapted first light, 200% type and TalkBack/Switch Access through Save / Later / Show evidence, process death keeping the draft, and a pending watch capture labeled separately from a phone-saved record.

**Required next action before this milestone can close:** connect the Pixel 9 Pro XL (serial `47221FDAS006J4` in earlier logs, if that is still the device), install this build, and record the rows above. Connect the Pixel Watch before claiming the pending-capture label on hardware.

## F1 — Resonance Carry

- The sequence editor saves the opt-in under Night bridge. Last Open Horizon resolves the actual entry bell after scaling, harmonic progression and round expansion. An explicit ladder selection is captured on entering the final stage. Neither choice changes the sit’s bells. A sit that never reaches the selected boundary has no offer.
- The completion screen saves a draft for the exact sit. Tonight → Review tonight opens the night contract. Night bridge also exposes advance calibration and deliberate selection of eligible interrupted sits. Home quick arm and the ordinary setup action keep their existing sound. Choosing a cue-free night leaves the night unarmed.
- Room v8 adds the sequence choice, resonance links, nullable calibration fingerprint and night provenance. Optional evening notes live on the link and familiarity lives on the night. The sit and link are written together. Deleting a sit clears its note and provenance, including on finished nights. The active snapshot keeps the sound, matched floor, hash and opaque link ID.
- Each pitch and stream has a separate Floor Finder profile, excluded from ordinary profile selection. The latest calibration for that pair must match route, placement, stream step and synthesis identity. Ordinary profiles retain the U2 compatibility map. Carried cues replace only Ghost Chimes and opted-in conditioning. WBTB wake and nod still use the ordinary profile. A mismatched cue is skipped and logged. Wrist-only has no carried sound fallback.
- Automated coverage includes waveform checks, descriptor identity, boundary and night restoration, calibration refusal, migration, timing, output count and deletion before and after finalization. Physical Pixel listening is pending. Check approved levels, endpoint clicks, changes of route and volume, and phone-only operation without watch or Health Connect.

## F2 — Threshold Bracket

- WBTB → Return anchor keeps Preset bridge as the default. Observe quiet is experimental. It suppresses the nod and skips rebound cues on uncertainty unless the owner opts into each alternative. The optional finger release records an interaction. Only an explicit manual timer choice schedules from that interaction alone.
- Observation ends at the original bridge end plus 15 minutes. Each device reserves up to two 180-second blocks before sampling. Interrupted blocks stay spent. New input before the first cue invalidates the old schedule. Qualifying quiet schedules cues 20, 35 and 50 minutes from the end of the observed interval.
- A nightstand phone contributes no motion evidence. Shared motion analysis lives in core/wrist so both Android targets can use it. The watch samples for 165 seconds within each reservation to allow time for aggregate delivery. Fresh heart rate supports wear detection. Settling requires sufficient passive coverage and an explicit awake baseline. Strict offline mode disables wrist transport by default, so the standard build relies on phone evidence, a manual timer or the saved fallback.
- Room v9 stores the interval, last interaction, source, decision and algorithm version without raw motion or heart rate samples. The morning trace shows the scheduling reference and explains that sleep onset can fall outside the interval.
- Automated checks cover quiet and disturbed motion, gaps, clock resets, stale or sparse heart rate, recovery with spent budget, alarm replacement, exclusive touch handling, recall and migration. Pixel and Watch checks remain open for quiet wakefulness, release, movement, placement, charging, off-wrist behavior, sparse passive data and comprehension of the uncertainty labels.

## F3 — Silent Glyphs

- Night Setup → Silent Glyphs demonstrates each of the five patterns for six seconds. Gesture capture stays off until explicitly enabled. Quick arm respects the saved choice. Plain tapping, named accessibility actions and the label grid in revealed controls remain available with gestures off. Touch exploration disables directional recognition.
- The existing blind input reducer now lives in the API 30-compatible `:core:input` module so the phone and watch share release rules and haptic timing. `:core:common` re-exports it. Sits retain their existing controls. The watch requires amplitude control and its own rehearsal. There is no audio fallback.
- A capture interrupts the current ladder even if the snapshot fails. A failure leaves an error in revealed controls and sends no acceptance haptic. Repeated identical input from one source within 800 ms merges while still interrupting F2 observation. A matching UUID can refine an unclassified event across devices. Mere clock proximity across devices never merges reports.
- Room v10 gives legacy events deterministic UUIDs and preserves the separate night-level tags. The morning report retains the original tag, capture time, source, timing uncertainty and current interpretation. A nullable event detail keeps the owner’s description with the bookmark. The latest edit time is stored. The first-light recall screen stays free of suggestions.
- Qualified watch links use v2 messages. Retries at 250 and 750 ms retain the UUID and sequence while updating age. Matching durable receipts remove local pending entries. The watch keeps at most 32 pending entries. Strict offline mode continues to disable the stock link.
- Automated coverage includes timing, displacement, reversal, pointer ownership, rehearsal, accessible capture, failed storage, recovery, migration, edits, retries and delayed receipts. The hardware gate remains open for the owner’s 100 randomized blind trials, accidental End checks, save-to-feedback p95 and shared-room silence on Pixel and Watch.

## F4 — Somatic Arrival

- Open Studio and tap the sliders beside KRIYA PROTOCOL ENGINE, or open a sequence and tap Start in the top bar. Choose Arrive first. The quick start on Sanctum still starts the saved practice directly.
- Tap my rhythm uses the median of four intervals between five inhale starts. Enter cycle duration accepts 4–20 seconds. The preview starts with the first stage’s inhale/exhale split when available and an equal split otherwise. It requires at least two seconds per phase. Haptics are on, audio is optional, and changing depth clears the choice.
- The accepted guide lasts at most 60 active seconds, with zero holds and fixed timing. Stop pacing preserves the original preparation and start bell. Recovery restores the consumed boundary. Arrival adds neither beads nor meditation time.
- Observe resting rhythm is available in debuggable builds for awake, unplugged trials. It runs in the foreground for up to 90 seconds. Touch cancels the observation. The estimator masks motion, gaps and Zen haptics, then checks the longest clean segment. An estimate describes periodic motion only.
- Check rhythm after sitting is a separate action on the summary. Keep with sit starts off for each observation. Room v11 stores only consented aggregates and deletes them with the sit. An active snapshot preserves accepted timing for recovery. Raw samples and individual tap timestamps stay in memory.
- Check pulse on the watch requires foreground heart rate access. The watch compares medians locally and discards the samples. Leaving the foreground or entering ambient mode stops the check.
- Automated tests cover synthetic rhythms, drift, low signal quality, motion, sample gaps, manual entry, consent, migration, recovery, playback cutoff and pulse medians. Physical validation remains open. Record accepted and refused trials on Pixel across supported positions, cases and deliberate motion. Report the refusal rate and require at least 90% of accepted estimates to fall within 10% of manual timing before enabling motion in release builds. Check the watch on and off wrist and with permission denied.

## F5 — Ground Key

- In a debug build, select the practice and depth in Studio, then open Hands occupied → Ground Key. Each start requires an explicit choice and a successful rehearsal. The ordinary Start action never arms the sensor. The setup is hidden during a sit or night. The sensor service checks that the sequence owns the active practice.
- Calibration uses a 5-second baseline, five separate 5-second pair windows with a feedback tick after each, and 15 seconds of ordinary movement. The sensor measures post-tick ringing separately. Calibration rejects weak separation and inconsistent pulse widths or peaks. Room v12 keeps one aggregate profile per audio configuration, plus nullable stage intent. A user must affirm the same case and surface before reusing a profile. Editing a stage can clear its suggested input mode. Raw samples never leave memory.
- Choose one meaning per sit. Manual Count shares its guard with taps, Volume Down and watch input. In Repeat, a pair requests a wait at the end of the current step, and another cancels it. The pending hold identifies the source stage, round and step. A held boundary defers its bell until Resume. Breaks, the final step before the session ends, OpenHorizon and ordinary timed stages do not listen.
- No continuous Wave route has passed a physical interference test. Ground input is disabled on every Wave stage, including the clutch. Wave auto-count retains sole authority on those stages in an armed sit. A call, changed audio configuration, poor sampling or sustained motion suspends Ground Key for the sit. A new sit requires explicit arming.
- Listening uses a 60-minute cumulative budget. Optional listening while paused shares that budget and has its own 5-minute cumulative cap. A live elapsed-time anchor charges downtime conservatively across restarts. Reacquisition requires two quiet seconds. Failed persistence produces no acknowledgement.
- Automated tests exercise pair timing, noisy and missing samples, third impacts, output masks, stale commands, failed writes, adjacent Count stages, wait cancellation, recovery, one-time bell delivery, budget exhaustion, accessible fallback and schema migration.
- The physical gate remains open. For each case and surface, record at least 98 accepted of 100 deliberate pairs with zero extra beads, zero accepted commands during two hours of ordinary movement and output fixtures, perceptible feedback in the owner’s actual posture, and power and interference results. These are acceptance samples only. If gentle movement or feedback fails, use the existing controls.

## F6 — Silence Covenant

- In Tonight → Review tonight, choose Capture-only or phone sound. Both wrist modes remain unavailable under the stock offline transport policy. This implements the phone fallback in the F6 gate. Wrist commands, receipts and restart testing remain open.
- Phone sound defaults to one fixed-level pulse per window. Up to three pulses per window across three windows allow at most nine pulses and 27 seconds of scheduled cue sound. Review conditioning, wake and return separately. The cutoff uses both the chosen local time and an elapsed-time limit.
- A bookmark or memo starts a 12-minute quiet period. Further captures extend it. Quiet until morning stops output and keeps capture available. If saving fails, the screen warns that quiet may be lost on restart.
- Room v13 records claims before playback. The morning trace distinguishes playback starts from uncertain claims and skipped cues after recall. A playback start cannot establish whether anyone heard it.
- Automated checks cover budgets, clock changes, shelter, recording, route changes, mute, interruption policy, failed writes, migration and interrupted playback claims. Follow the [field guide](0004-field-guide.html#F6) for device checks. Physical shared-room, restart and overnight trials remain open.
