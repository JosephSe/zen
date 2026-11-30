# Plan 0003: Pranic Wave Pacer, Sadhana Depth Dial & Kriya–OBE Mastery

| | |
|---|---|
| **Status** | **Approved — Build after Plan 0002 (`L1`–`L4`)** |
| **Date** | 2026-11-30 |
| **Audience** | An AI coding agent implementing milestones sequentially (`K1` → `K4`) |
| **Scope** | P2 & P3 enhancements across `:core:audio`, `:feature:sequences`, and `:feature:liminal`: adaptive spinal breath pacer, 1-thumb session scaler, dark-screen voice recall, and Sadhana ↔ OBE correlation with optional Android 14 `Health Connect` overlay |

---

## 0. Prerequisites & Agent Instructions

- **Prerequisite:** All milestones in [`0001-meditation-interval-timer.md`](0001-meditation-interval-timer.md) (`M0`–`M6`) and [`0002-liminal-obe-rem.md`](0002-liminal-obe-rem.md) (`L1`–`L4`) must pass before starting `K1`.
- Execute milestones **`K1` → `K4`** strictly in order (§5). Run `./gradlew spotlessApply testDebugUnitTest lintDebug` and update [`docs/plans/README.md`](README.md) after each milestone.
- Bump `ZenDatabase` version (`v2` → `v3` in `K1`/`K2`, `v3` → `v4` in `K3` if done in separate commits) with committed Room schemas and `MigrationTestHelper` coverage for every schema change.

---

## 1. Organic Pranic Wave Pacer (`K1`)

### 1.1 UX & Contemplative Goal

While self-paced **Zero-Look Mala** (`Plan 0001`) is the primary Kriya mode, restless mornings benefit from an optional, non-mechanical **spinal breath rail** that slows down naturally as heart rate and CO₂ sensitivity drop during *Pranayama*.

### 1.2 `PranicWaveConfig` & Real-Time `AudioTrack` Synthesis

```kotlin
enum class WaveModality { HARMONIC_AUDIO, HAPTIC, BOTH }

data class PranicWaveConfig(
    val inhaleMs: Long = 10_000L,               // ascending spinal wave (2s..30s)
    val crownHoldMs: Long = 2_000L,             // Kutastha stillness pause (0s..15s)
    val exhaleMs: Long = 10_000L,               // descending spinal wave (2s..30s)
    val rootHoldMs: Long = 1_000L,              // base stillness pause (0s..15s)
    val lengtheningPctPerSixCycles: Float = 2f, // 0f..5f progressive physiological slowing
    val maxScaleFactor: Float = 1.30f,          // caps slowing so breath stays effortless
    val modality: WaveModality = WaveModality.HARMONIC_AUDIO,
)
```

- **Pure PCM `AudioTrack` Synthesizer (`PranicWavePlayer` in `core/audio`):**
  - Instead of time-stretching static audio files, stream `16-bit 24 kHz` mono PCM via `AudioTrack` (`MODE_STREAM`, low-power buffer) generating a warm fundamental + fifth (`144 Hz → 216 Hz` smooth cosine glide on inhale, silent poise during `crownHoldMs`, `216 Hz → 144 Hz` glide on exhale) with raised-cosine envelopes so transitions never click.
  - Scale cycle `k` (`0`-indexed) by `min(maxScaleFactor, 1f + (k / 6) * (lengtheningPctPerSixCycles / 100f))`.
  - In **`Count` stages** with `PranicWaveConfig` enabled, add a toggle `autoCountFromWave: Boolean` (default `false` so manual tap stays authoritative, or `true` to auto-advance one Kriya bead at the end of each completed wave cycle while eyes and hands stay completely motionless in mudra!).
  - Pause, Skip, or End immediately halts `PranicWavePlayer`.

---

## 2. Sadhana Depth Dial & Harmonic Stage Signatures (`K2`)

### 2.1 1-Thumb Sadhana Depth Dial (`Short · Daily · Deep`)

Instead of maintaining three separate copies of a Kriya sequence for busy mornings vs weekends:
- Add a non-destructive **Start Sheet Dial** (`SHORT`, `DAILY` default, `DEEP`) when launching a sequence (with a quick one-tap bypass if the user taps `▶` directly on the card):
  - **`SHORT`:** Scales `Timed` stages ≥ `3 min` and `OpenHorizon.minimumDuration` by `0.65×` (rounded to nearest `30 s`, min `1 min`), and maps `Count` stages ≥ `12` to `shortCount` (default `max(12, targetCount / 2)` — e.g., `24 → 12` or user-editable `14`).
  - **`DAILY`:** `1.00×` saved sequence values.
  - **`DEEP`:** Scales `Timed` and `OpenHorizon` minimums by `1.50×`, and maps `Count` stages ≥ `12` to `deepCount` (default `targetCount * 2`, e.g., `24 → 48` or `36 → 72`, customizable per stage).
- Derived `SessionPlan` snapshots the scaled values at Start without modifying the stored Room entity.

### 2.2 Ascending Harmonic Stage Signatures

- Add `harmonicProgression: Boolean = false` to `MeditationSequence`.
- Extend `bellsynth.py` with 4 pitched singing bowls tuned to a calm pentatonic/just-intonation ladder (`bowl_c3` `130.8 Hz`, `bowl_eb3` `155.6 Hz`, `bowl_g3` `196.0 Hz`, `bowl_bb3` `233.1 Hz`).
- When `harmonicProgression == true`, stages automatically step upward across the bowl ladder so the practitioner recognizes which sadhana stage opened purely by tonal pitch without counting strikes.

---

## 3. Dark-Screen 2-Finger Voice Recall (`K3`, `feature/liminal`)

Typing dream or OBE exit notes at 4:50 AM destroys night adaptation and recall fades before morning:
- Declare `<uses-permission android:name="android.permission.RECORD_AUDIO" />` (still **no** `INTERNET` permission; audio never leaves internal app storage).
- Request `RECORD_AUDIO` at runtime **only** when the user enables "2-Finger Hold Voice Recall" in Liminal Settings.
- On the `590 nm` Pitch-Black Night Screen (`Plan 0002`), detecting a **2-finger touch-and-hold** (`pointerCount == 2` held `≥ 400 ms`):
  1. Emits a soft double haptic pulse and starts `MediaRecorder` (`OutputFormat.MPEG_4`, `AudioEncoder.AAC`, `64 kbps`, `24 kHz` mono) writing to `context.filesDir/liminal_memos/session_<id>_<epoch>.m4a`.
  2. Stops recording when fingers lift (or at a `3-minute` safety ceiling), emits 1 soft closing tick, and links `audioMemoPath` onto a newly created `USER_BOOKMARK` row in `liminal_events`.
- Morning Summary (`ui/summary`) renders an inline waveform/play scrubber per voice memo alongside the Ghost Chime timeline, with swipe-to-delete cleaning up the `.m4a` file on disk.

---

## 4. Sadhana ↔ Liminal Correlation & `Health Connect` Sleep Overlay (`K4`)

### 4.1 Offline Practice Correlation Card (`ui/insights`)

Kriya practitioners frequently observe that evening *Pranayama* and *Paravastha* stillness strongly amplify early-morning OBE vibrations and lucidity:
- Build a read-only SQLite/domain join pairing each `liminal_sessions` night with any `session_log` sadhana sit completed within the preceding `8 hours`.
- Display clean, private offline comparisons on the Liminal Insights tab:
  - Outcome rate (`OBE_EXIT` / `VIBRATIONS` / `LUCID_DREAM` / Bookmarks) on nights **with** preceding Kriya sadhana vs nights **without**.
  - Median *Paravastha* / breath count on breakthrough OBE nights, plus top-performing Ghost Chime hour offset (e.g., `+5h 20m`) and volume `%`.

### 4.2 Fitbit / Wearable `Health Connect` REM Overlay & Auto-Window Tuning (`K4`)

The owner wears a **Fitbit tracker nightly** (which syncs sleep stages into Android `Health Connect` on the **Pixel 9 Pro XL**) and also owns a **Google Pixel Watch (1st Gen)**:
- **Strictly Opt-In `Health Connect` Reader:** Add `"Sync Wearable Sleep Stages (Health Connect)"` on Liminal Morning Summary (`HealthPermission.getReadPermission(SleepSessionRecord::class)`).
- When Fitbit (or Pixel Watch) has synced the night's `SleepSessionRecord`:
  1. Overlay `STAGE_TYPE_REM`, `STAGE_TYPE_DEEP`, `STAGE_TYPE_LIGHT`, and `STAGE_TYPE_AWAKE` bands directly behind Zen's Ghost Chime & Bookmark markers on the Morning Summary timeline.
  2. Compute **`REM Hit Rate`** (% of Ghost Chimes that landed inside an actual wearable-recorded `STAGE_TYPE_REM` interval without triggering a `STAGE_TYPE_AWAKE` transition within `3 minutes`).
  3. **Smart Window Recommendation:** Across the last `≥ 5` synced nights, calculate the user's median late-REM onset offset (e.g., `+4h 55m` after lights-out) and offer a 1-tap **"Tune Silence Gate to My Fitbit REM Cycles"** button.

---

## 5. Optional Pixel Watch 1st Gen Companion (`K5` — `:wear` Module)

Cleanly isolated in its own `:wear` Gradle module (`minSdk = 30` for Wear OS 4/5 on Pixel Watch 1st Gen, strictly offline via local Bluetooth `Wearable.getMessageClient` — **never required by phone milestones `M0`–`K4`**):
- **Tip surfaced in UI:** Charge Pixel Watch 1st Gen for ~30 minutes during evening Kriya sadhana before targeted `WBTB_CANWILD` nights.
- **Capabilities:**
  1. **Live Wrist REM Gate (`PixelWatchRemGate` implementing `RemGate`):** During the late-REM window (`4.5 h–7.5 h`), the Pixel 9 Pro XL sends `/zen/liminal/query_state` over `MessageClient`; the watch samples `3 minutes` of `HealthServicesClient` heart rate + wrist accelerometer stillness and replies `FIRE_NOW` (elevated/variable REM-like HR + zero wrist motion) or `DEFER` (recent wrist movement or deep steady bradycardia).
  2. **Silent Wrist Ghost Tap (Optional Cue Delivery):** Option to deliver Ghost Chimes as a **feather-light wrist micro-vibration** (`PRIMITIVE_LOW_TICK` / gentle `60 ms` pulse) instead of or alongside bedside audio — zero sound in the bedroom.
  3. **Wrist 1-Tap Bookmark & Kriya Mala:** Single tap on the `#000000` watch face logs an overnight OBE Bookmark (or `+1` Kriya bead during daytime sadhana).

---

## 6. Sequential Milestones (`K1` → `K5`)

### K1. Organic Pranic Wave Pacer
1. Add `PranicWaveConfig` columns to `stages` (`ZenDatabase` migration + test) and Spec Sheet controls in Sequence Editor.
2. Implement `PranicWavePlayer` (`AudioTrack` cosine-glide harmonic synth + optional haptic sync + progressive slowing math) + pure unit tests on cycle lengthening and phase boundaries.
3. Integrate with `SessionController` (`Timed` and `Count` stages, including `autoCountFromWave`).
- **Accept:** Unit tests verify lengthening math and clean cancellation on Pause/Skip/End; `AudioTrack` wave glides smoothly with zero clicks.

### K2. Sadhana Depth Dial & Ascending Harmonic Bowls
1. Add `short_count` / `deep_count` + `harmonic_progression` to Room schema (migration + test) and extend `bellsynth.py` with the 4 pitched bowls.
2. Implement pure `SadhanaScaler.scale(sequence, depth)` + unit tests.
3. Add `Short · Daily · Deep` selector on Sequence Start sheet + harmonic pitch toggle in Editor.
- **Accept:** Starting `Short` vs `Deep` scales `SessionPlan` without mutating stored sequence; pitched bowls ascend across stages.

### K3. Dark-Screen 2-Finger Voice Recall
1. Add `audio_memo_path TEXT NULL` to `liminal_events` (migration + test) and implement `VoiceMemoRecorder` + `VoiceMemoPlayer` in `feature/liminal`.
2. Add 2-finger hold gesture detector on Night Screen + playback/delete controls in Morning Summary + file-cleanup tests.
- **Accept:** 2-finger hold records & attaches `.m4a` on `#000000` screen without visual flash; deleting session or memo deletes the file from `filesDir`.

### K4. Sadhana ↔ Liminal Insights & Fitbit `Health Connect` REM Overlay
1. Implement pure `PracticeCorrelationAnalyzer` + `RemWindowAdvisor` (calculating `REM Hit Rate` and suggested `silenceGate` from `SleepSessionRecord` intervals) + unit tests.
2. Build Insights screen + Android 14 `Health Connect` `SleepSessionRecord` reader overlaying REM bands onto Morning Summary.
- **Accept:** Correlation stats & REM Hit Rate compute accurately on fixture datasets; app runs cleanly both with and without `Health Connect` permissions granted.

### K5. Optional Pixel Watch 1st Gen Wear OS Companion (`:wear`)
1. Add `:wear` Wear OS module (`Wearable.getMessageClient` + `HealthServicesClient`, zero `INTERNET` permission).
2. Implement `PixelWatchRemGate` on `:feature:liminal`, silent wrist Ghost Tap delivery, and `#000000` watch tile/screen for 1-tap OBE Bookmarks & Kriya Mala bead taps.
- **Accept:** `./gradlew :wear:assembleDebug testDebugUnitTest` passes; phone app degrades gracefully to `MattressAccelerometerGate` whenever the watch is disconnected or charging.
