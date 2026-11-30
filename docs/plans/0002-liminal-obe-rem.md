# Plan 0002: Liminal OBE & REM Sleep Cueing Lab (`feature/liminal`)

| | |
|---|---|
| **Status** | **Approved — Build after Plan 0001 (`M0`–`M6`)** |
| **Date** | 2026-11-30 |
| **Audience** | An AI coding agent implementing milestones sequentially (`L1` → `L4`) |
| **Scope** | Add `:feature:liminal` — an eyes-shut, zero-touch overnight acoustic cueing & conditioning lab for Out-of-Body Experiences (OBEs) and REM lucidity (`PASSIVE_TLR` & `WBTB_CANWILD` protocols) |

---

## 0. Prerequisites & Agent Instructions

- **Prerequisite:** All milestones (`M0`–`M6`) in [`0001-meditation-interval-timer.md`](0001-meditation-interval-timer.md) must pass before starting `L1`.
- Reuse `core/scheduling` (`AlarmScheduler`, namespace `"liminal"`), `core/audio` (`BellPlayer`, micro-step `0.1%–100%` gain, fade envelopes), and `core/designsystem` (`NIGHT_AMBER` `590 nm` + `#000000` OLED veil, `FeatureEntry`).
- Execute milestones **`L1` → `L4`** in order (§8), running `./gradlew spotlessApply testDebugUnitTest lintDebug` and updating [`docs/plans/README.md`](README.md) after each milestone.

---

## 1. Sleep-Science & UX Foundation

### 1.1 Why Late-REM Zero-Touch Cues Work

1. **First 4.5 hours = Silence Gate:** Early sleep is dominated by N3 slow-wave sleep; acoustic cues there cause grogginess without lucidity. Late sleep (`4.5 h–7.5 h` after lights-out) has long `30–45 min` REM periods with high cortical activation and **REM muscle atonia** (body asleep, mind vivid).
2. **Zero-Touch Self-Dismissal ("Ghost Chime"):** Standard alarms fail for OBEs because moving an arm to dismiss an alarm destroys REM atonia within milliseconds. Every Liminal cue **fades in softly over ~1.8 s, shimmers briefly, and stops itself automatically (`4–5.5 s` total)** — requiring zero movement.
3. **Two Evidence-Backed Night Protocols:**
   - **`PASSIVE_TLR` (Targeted Lucidity Reactivation — Work Nights):** 3-minute bedtime totem conditioning → uninterrupted sleep → whisper-level Ghost Chimes during the `4.75 h–6.5 h` late-REM window.
   - **`WBTB_CANWILD` (Wake-Back-To-Bed + Hypnopompic Grazing — Deep Practice Nights):** Gentle wake chime at `5.0 h` → quiet `5–10 min` awake bridge holding awareness at *Kutastha* → return to sleep → self-vanishing Ghost Chimes at `+20 min`, `+35 min`, and `+50 min` as the user drops directly into rebound REM.

### 1.2 Hardware Placement & Wearable Strategy (Tailored for Pixel 9 Pro XL + Fitbit + Pixel Watch 1)

- **Primary Placement — Next to Pillow / On Mattress (`MATTRESS_PILLOW`, Default):**
  - Unplugged (`> 50%` battery, Airplane Mode + DND ON) resting beside the pillow or under the top corner of the fitted sheet (`10–25 cm` from ear).
  - Enables **Mattress Accelerometer Stillness Gate (`L4`)**, **Zero-Photon `1 Hz` LTPO `#000000` Blind 1-Tap Bookmarks**, and intimate low-dB Ghost Chimes without waking anyone else in the house.
  - **Safety Warning:** Check `BatteryManager.isCharging` when `MATTRESS_PILLOW` is selected; if charging, display an amber warning banner advising to unplug before placing on bedding, or switch to `NIGHTSTAND`.
- **Secondary Placement — Nightstand (`NIGHTSTAND`):** Safe while plugged into power; bypasses accelerometer sampling.
- **Nightly Wearable Synergy:**
  - **Everyday Sleep Tracker (Fitbit -> Android `Health Connect`):** Worn effortlessly every night; syncs REM/Deep/Light windows into `Health Connect` on the Pixel 9 Pro XL so Plan 0003 (`K4`) overlays true REM stages onto Zen's Ghost Chime timeline and calculates your personal REM cycle offset.
  - **Dedicated OBE Nights (Pixel Watch 1st Gen, Optional in Plan 0003 `K5`):** Charge the watch for ~30 min during evening Kriya sadhana; wear on targeted `WBTB_CANWILD` nights for optional silent wrist micro-haptic Ghost Cues or live Bluetooth HR/stillness gating.

---

## 2. Module & Package Structure

Add `:feature:liminal` in `settings.gradle.kts` with the `zen.android.feature` convention plugin and register `LiminalFeatureEntry` (`order = 20`) into Home Hub's `Set<FeatureEntry>`:

```text
feature/liminal/src/main/kotlin/dev/zen/feature/liminal/
├── data/           # LiminalRepositoryImpl, Room v2 mappers, AcousticProfileStore
├── domain/         # LiminalProtocol, AcousticProfile, LiminalTimeline (pure Kotlin!), RemGate
├── session/        # LiminalController, LiminalService, LiminalAlarmReceiver, MattressAccelerometerGate
└── ui/             # home/, calibration/, conditioning/, night/, summary/
```

---

## 3. Audio Totems & Pillow-Distance dB Calibration

### 3.1 Extend `tools/bellsynth/bellsynth.py` & `BellCatalog`

Add three specialized **Liminal Totems** to `bellsynth.py` (crafted with zero percussive transient so they never startle, yet distinct from household white noise):

| `soundId` | Synthesis Spec | Duration |
|---|---|---|
| `totem_theta_shimmer` (default) | Warm `256 Hz + 384 Hz` harmonic fifth modulated by a `5 Hz` sinusoidal theta envelope; `1.8 s` raised-cosine fade-in, `1.5 s` fade-out | `4.8 s` |
| `totem_crystal_drop` | Soft `528 Hz + 792 Hz` glassy bell harmonic pair (`600 ms` apart) with smooth `20 ms` attack and airy exponential tail | `4.0 s` |
| `totem_distant_bowl` | `174 Hz` fundamental + soft `2.71×` overtone with `2.0 s` slow swell and zero mallet strike noise | `5.5 s` |

### 3.2 Pillow-Side dB Whisper-Floor Calibration (`ui/calibration`)

Because Pixel 9 Pro XL's lowest hardware `STREAM_ALARM` step (`1/7`) is ~50 dB at `15 cm` from the pillow, calibrate in **decibels (`dB` relative to full scale)** rather than coarse linear `%`:
- User places the phone in its exact sleep spot (next to pillow / mattress corner) with normal room acoustics (fan/AC running), sets system alarm/media stream to step `1` or `2` (display current system stream step!), lies on the pillow with eyes shut, and taps **Start Calibration** on the `#000000` + `590 nm` screen.
- After `3 s` of silence, Zen plays short totem pulses every `2.8 s` stepping upward by `+3 dB` from `-54 dB` to `-6 dB` (`gain = 10^(dB / 20)`):
  `[-54f, -51f, -48f, -45f, -42f, -39f, -36f, -33f, -30f, -27f, -24f, -21f, -18f, -15f, -12f, -9f, -6f]`.
- **Single tap anywhere** stops the ladder and saves `whisperFloorDb` (plus current system stream index so Zen warns if system stream volume changed later!).
- Default Ghost Chime level is `whisperFloorDb + cueBoostDb` (default `cueBoostDb = +2.0f` dB, adjustable `-1.0..+6.0 dB` with a `Test Next to Pillow` button).
- Allow saving named **Acoustic Profiles** (e.g., `"Next to Pillow (Quiet)"`, `"Next to Pillow (Fan On)"`, `"Nightstand"`).

---

## 4. Domain Model, Room v2 Schema & Pure `LiminalTimeline`

### 4.1 Domain Models (`dev.zen.feature.liminal.domain`)

```kotlin
enum class LiminalMode { PASSIVE_TLR, WBTB_CANWILD }
enum class PlacementMode { MATTRESS_PILLOW, NIGHTSTAND }

data class AcousticProfile(
    val id: Long,
    val name: String,
    val totemSoundId: String = "totem_theta_shimmer",
    val whisperFloorDb: Float = -36f,             // calibrated dBFS (-54f..-6f)
    val cueBoostDb: Float = 2.0f,                 // dB above whisper floor (-1f..+6f)
    val calibratedStreamStep: Int = 1,            // warns if system stream step changed since calibration
    val audioOutput: AudioOutput = AudioOutput.ALARM,
)

data class LiminalConfig(
    val mode: LiminalMode = LiminalMode.PASSIVE_TLR,
    val profile: AcousticProfile,
    val runBedtimeConditioning: Boolean = true,     // 3-min pre-sleep totem priming (4 pulses x 45s)
    val silenceGate: Duration = 4.hours + 45.minutes,
    val remWindowSpan: Duration = 2.hours,          // e.g. 4h45m -> 6h45m for PASSIVE_TLR
    val cueWindowCount: Int = 3,                    // number of cue windows across REM span
    val ladderPulsesPerWindow: Int = 3,             // 1..3 pulses (90s apart at +0.0, +1.5, +3.0 dB)
    val wbtbWakeAt: Duration = 5.hours,             // used in WBTB_CANWILD
    val wbtbBridgeDuration: Duration = 8.minutes,   // quiet awake focus before returning to sleep
    val wbtbReboundOffsets: List<Duration> = listOf(20.minutes, 35.minutes, 50.minutes),
    val placementMode: PlacementMode = PlacementMode.MATTRESS_PILLOW,
)
```

### 4.2 Room Database Migration (`ZenDatabase` `v1` → `v2` in `core/database`)

Bump `ZenDatabase` to `version = 2`, commit `2.json` schema, and write an explicit `MIGRATION_1_2` + `MigrationTestHelper` test:

- **`liminal_profiles`:** `id PK`, `name TEXT`, `totem_sound_id TEXT`, `whisper_floor_db REAL`, `cue_boost_db REAL`, `calibrated_stream_step INTEGER`, `audio_output TEXT`, `updated_at INTEGER`. Seed `"Next to Pillow (Quiet)"` (`whisperFloorDb = -36.0`) on migration/first launch.
- **`liminal_sessions`:** `id PK`, `mode TEXT`, `placement_mode TEXT`, `profile_name TEXT`, `totem_sound_id TEXT`, `started_at INTEGER`, `ended_at INTEGER`, `conditioning_completed INTEGER`, `cues_fired INTEGER`, `cues_deferred INTEGER`, `bookmarks_count INTEGER`, `outcome TEXT` (`COMPLETED | CANCELLED | INTERRUPTED`), `notes TEXT NOT NULL DEFAULT ''`, `tags_csv TEXT NOT NULL DEFAULT ''` (`VIBRATIONS,OBE_EXIT,LUCID_DREAM,HEARD_AWAKE`).
- **`liminal_events`:** `id PK`, `session_id INTEGER FK -> liminal_sessions.id ON DELETE CASCADE`, `kind TEXT` (`CONDITIONING_PULSE | WBTB_WAKE | GHOST_CUE_FIRED | GHOST_CUE_DEFERRED | USER_BOOKMARK`), `at_wall INTEGER`, `level_db REAL NULL`, `window_index INTEGER NULL`, `pulse_index INTEGER NULL`.

### 4.3 Pure `LiminalTimeline` Rules

1. **Conditioning Phase (`0..3 min` when `runBedtimeConditioning == true`):** Emits 4 totem cues at `+15 s, +60 s, +105 s, +150 s` at `whisperFloorDb + 4.0f` dB so they are clearly audible while awake, then automatically transitions into `SleepingSilenceGate` at `+180 s` with zero user touch required.
2. **`PASSIVE_TLR` Schedule:** Distributes `cueWindowCount` windows evenly across `[silenceGate, silenceGate + remWindowSpan]`. Inside each window, schedules up to `ladderPulsesPerWindow` pulses `90 s` apart with step offsets `[+0.0f, +1.5f, +3.0f]` dB above `whisperFloorDb + cueBoostDb`.
3. **`WBTB_CANWILD` Schedule:**
   - Fires a gentle crescendo wake bowl at `wbtbWakeAt` (repeating softly up to 3 times over `45 s` until single-tap acknowledged; if unacknowledged, falls back to passive Ghost Chimes so it never rings endlessly).
   - Once acknowledged, runs the `wbtbBridgeDuration` silent *Kutastha* focus timer, plays 1 soft nod chime ("Lie down & stay still"), and schedules Ghost Chime windows at `wbtbReboundOffsets` (`+20m, +35m, +50m`).
4. **Blind 1-Tap Bookmark (`onBookmarkTap`):** Records a `USER_BOOKMARK` event and **cancels any remaining unplayed ladder pulses in the current cue window** (so pulse 2 or 3 never interrupts an active exit or recall), while keeping later REM windows intact unless the user holds `End Night` (`1.5 s` hold).

---

## 5. Mattress Accelerometer Stillness Gate (`L4`)

```kotlin
sealed interface GateDecision {
    data object FireNow : GateDecision
    data class Defer(val by: Duration) : GateDecision
}

interface RemGate {
    suspend fun evaluateBeforeCue(): GateDecision
}
```

- **`NightstandPassthroughGate`:** Immediately returns `GateDecision.FireNow`.
- **`MattressAccelerometerGate`:**
  - **Strict Battery Rule:** Never keep `SensorManager` active during the `4.5 h` Deep Sleep Silence Gate. Instead, schedule a pre-sampling alarm `6 minutes` before each Ghost Chime window.
  - Registers `Sensor.TYPE_ACCELEROMETER` at `SENSOR_DELAY_NORMAL` inside `LiminalService` (holding a light partial wake lock for that `6 min` check window) and computes high-pass filtered magnitude variance (`|a - g|`).
  - If any gross body movement spike (`peakDelta > 0.35 m/s²`, configurable sensitivity) occurred in the last `5 minutes`, returns `GateDecision.Defer(10.minutes)` (max `3` deferrals per window; logs `GHOST_CUE_DEFERRED`), then unregisters the sensor listener immediately.
  - Otherwise returns `GateDecision.FireNow` and unregisters the sensor listener immediately.

---

## 6. Night Screen & Morning Correlation Summary UX

- **Overnight Screen (`ui/night`):**
  - Strictly `#000000` background + `590 nm` deep red-amber (`#8A3B0E`) minimal status line + `screenBrightness = 0.01f`.
  - Entire screen surface acts as the **Blind 1-Tap Phenomenon Bookmark** button (`6 ms` haptic tick confirmation).
  - Bottom edge hosts a single dim `HoldToConfirmButton("End Night", holdDuration = 1.5.seconds)`.
- **Morning Summary (`ui/summary`):**
  - Timeline strip displaying lights-out, Ghost Chimes (with volume `%`), any movement deferrals, and user Bookmarks.
  - **Sweet-Spot Callout:** Automatically highlights cues fired `≤ 10 minutes` before a Bookmark (e.g., *"05:22 AM Ghost Chime (2.3% vol) preceded your 05:25 AM bookmark"*), with a 1-tap button to adopt that volume as the profile default.
  - Quick outcome chips (`Vibrations`, `OBE Exit`, `Lucid Dream`, `Slept Through`, `Woke Too Fully`) + offline journal note field.

---

## 7. Concurrency & Safety Rules

- Apply the exact same `< 200 ms` `LiminalAlarmReceiver.goAsync()` rule from Plan 0001 §6.2: state transition inside `Mutex`, Ghost Chime playback launched asynchronously in `@ApplicationScope`, `pendingResult.finish()` called immediately.
- Mutual exclusion with `feature/sequences`: starting a Liminal night session checks that no daytime sequence session is running (and vice versa), prompting cleanly if active.
- Persist `ActiveLiminalSnapshot` (with `Settings.Global.BOOT_COUNT`) in a non-backed-up DataStore file (`active_liminal.preferences_pb`, excluded in `data_extraction_rules.xml`).

---

## 8. Milestones (`L1` → `L4`)

### L1. Liminal Totems, Room v2 Schema & Whisper-Floor Calibration
1. Extend `tools/bellsynth/bellsynth.py` + `BellCatalog` with `totem_theta_shimmer`, `totem_crystal_drop`, and `totem_distant_bowl`.
2. Upgrade `ZenDatabase` to `v2` (`liminal_profiles`, `liminal_sessions`, `liminal_events`) with `MIGRATION_1_2` and `MigrationTestHelper` test.
3. Build `:feature:liminal` scaffold, `LiminalFeatureEntry`, Acoustic Profile list/editor, and the interactive **Pillow Whisper-Floor Calibration** screen + ViewModel tests.
- **Accept:** `MIGRATION_1_2` test passes; calibration wizard steps softly from `0.2%`, captures single-tap threshold, and previews calibrated totems cleanly.

### L2. Pure `LiminalTimeline` & Overnight Ghost Chime Engine
1. **Test-first** `LiminalTimeline` + exhaustive `LiminalTimelineTest` (conditioning transitions, `PASSIVE_TLR` windows & 3-pulse ladders, `WBTB_CANWILD` wake/bridge/rebound offsets, bookmark pulse-cancellation, overdue recovery).
2. `LiminalControllerImpl`, `LiminalService` (`specialUse` FGS), `LiminalAlarmReceiver`, and `ActiveLiminalSnapshot` persistence/restore.
- **Accept:** All unit & Robolectric alarm scheduling tests pass; simulated clock progression fires Conditioning → Silence Gate → Ghost Chimes with zero ANRs.

### L3. Conditioning UI, 590 nm Night Screen & Morning Recall Log
1. Liminal setup hub (`PASSIVE_TLR` vs `WBTB_CANWILD` presets, Nightstand vs Mattress safety guidance).
2. 3-minute **Bedtime Totem Conditioning** guided dark screen (auto-transitioning into Night Mode).
3. **590 nm Pitch-Black Night Screen** (Blind 1-Tap Bookmark + `1.5 s` hold to End Night) and **Morning Correlation Summary** + History list.
- **Accept:** Compose UI tests pass; tapping bookmark logs event, cancels remaining ladder pulses in current window, and highlights matching cue in Morning Summary.

### L4. Mattress Accelerometer Stillness Gate
1. Implement `RemGate`, `NightstandPassthroughGate`, and `MattressAccelerometerGate` (6-min pre-window sampling, movement variance threshold, max 3 deferrals, immediate sensor unregister, charging safety warning).
2. Unit tests feeding synthetic stationary vs toss-and-turn accelerometer traces into `MattressAccelerometerGate`.
- **Accept:** Synthetic movement trace defers Ghost Chime by `10 min` and logs `GHOST_CUE_DEFERRED`; stationary trace fires on time and unregisters sensor listener immediately.
