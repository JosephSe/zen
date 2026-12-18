# 0006 · Zen, one monochord from beginning to end

Design & architecture specification · Android phone (`minSdk = 34`) · 18 December 2026 · [Build queue](README.md) unchanged

**Before practice, show what Zen will do. During practice, disappear. Afterwards, let the person speak first.**

You have twelve minutes. See which whole rounds fit, rehearse the last crossing once with eyes shut, then put the phone face-down. When the final temple gong strikes, sit inside its sixteen-second decay in total darkness before a single number appears. At bedtime, see the whole night on one vertical stave, move the only possible chime into late-morning REM, and hold for `1.5 s` directly in place. In the morning you remember water, then a staircase. Keep them in that order. The clock can wait.

---

## 1. One invariant axis through the practice

The four tabs are already gone. [0004](0004-the-disappearing-instrument.md) established the Sanctum, `LightPolicy` and blind controls. [0005](0005-zen.md) explored one decision at a time. Retain those gains and the [accessibility fixes](../reviews/2026-12-18-android-ux-audit.md).

**Establish one account of truth first.** Today, Tonight has both a Home review dialog and a separate setup route, and a completed night can give two conflicting accounts of playback: `NightTrace.marksOf` treats a legacy `null` delivery status as `EMITTED` while `NightFeedback` requires player confirmation, and composite timestamp IDs fracture across deferrals. Give every entry path one shared projection and every summary, trace and journal view one pure delivery mapper.

**Commit to one gravitational law: time always flows downward ($t_0 \to t_{\text{end}}$).** Replace [LandscapeControls.kt](../../app/src/main/kotlin/dev/zen/app/ui/home/LandscapeControls.kt), the horizontal `32 dp` [NightScore.kt](../../feature/liminal/src/main/kotlin/dev/zen/feature/liminal/ui/setup/NightScore.kt) strip, and separate preview dialogs with a single left-anchored `1 dp` **Monochord Stave** (`x = 44 dp`).
- **Detents vs. Engraving:** Tapping a node or inter-stage join on **Sanctum** parts the stave inline (`140 ms`) for **ephemeral, run-scoped performance detents** (*Fit this sit*, *Rehearse crossing*, *Chime slot: Last*, *Whisper trim*), badged as today-only and cleared after the run. Structural mutations live exclusively in **Studio (`Engrave`)** on the exact same vertical stave.
- **Bookend Compression:** Never truncate the destination of a sit. When a sequence exceeds four stages, show Stage 1, Stage 2, an expandable middle chord (`⋮ +4 inner stages · 18 min · 108 beads`), and **always keep the final horizon stage (`╵`) anchored at the bottom**.
- **Zero-Hop Tonight with Exception-Latch:** Render a 1-line **Rig Header** (`Passive · Mattress · −42 dB ✓`) above the vertical **Night Stave** directly on `Sanctum → Tonight`. Whenever `ReadinessClassifier`, `CalibrationMatch` and `PlaceMemory` report zero blockers (and no unacknowledged `WBTB` or paired-silence disclosure is pending), `[ Hold to arm · 1.5 s ]` lives right at the bottom thumb zone—zero intermediate route hop. When an invariant trips, latch the bottom action into `[ Fix <Blocker> ]` or auto-unfold the inline rig drawer.
- **Phenomenology Above Chronology:** On waking and in Journal, subjective words and arranged dream slips sit in an unclocked **Recall Card** *above* the Evidence Stave; once the Evidence Stave unfolds below it, proportional chronology strictly flows top-to-bottom (`04:10` above `04:18`).

```text
SANCTUM · SIT                 SANCTUM · TONIGHT (0-HOP)     JOURNAL · REMEMBER & EVIDENCE
Engrave   Journal      ···    Engrave   Journal      ···    ‹ Journal         18 December
[Sit]     Tonight             Sit       [Tonight]           #000000 / #E05A00 until tap

Kriya Sadhana ▾      Today    Passive · Mattress · −42dB ▾  "Water on the stairs"
●  Settle            3 min    ┬ 23:40   Arm & Shelter       1. Water under floorboards
│                             │         3h 30m sleep gate   2. Staircase without railing
⫶  Mala           24 beads    ○ 03:10   First  (silent)     [ Arrange ]  [ Daylight view ]
├─ · · · · · · · · · · · ·    ○ 04:05   Middle (silent)     ── Evidence Stave ───────────
⟦  Rounds         4 × 90 s    ● 05:00   Last   (−42 dB)     ○ 05:00   Deferred (turn)
╵  Stillness        5+ min    ┴ 06:30   Hard Cutoff         ● 05:07   Emitted (carry_g3)
                                                            ◆ 05:11   My mark · Voice 8s ◈
Short    [Daily]      Deep    Quiet     [One]    Standard   ┴ 06:30   Cutoff
[          Begin         ]    [   Hold to arm · 1.5 s   ]   [     Compare / Insights    ]
```

### Where everything lives

| Moment | What the person sees and does | Remove |
|---|---|---|
| **First visit** | A ready sit, its vertical stave and `Begin`. Teach one blind action at its first relevant stage. Ask for `RECORD_AUDIO` only when enabling Voice Recall. | Tour, account, permissions wall, Health Connect prompt |
| **Return** | Keep `Sit / Tonight` stable (`ActivePractice` wins, then explicit route, manual choice, circadian window, last face). Never switch an open screen at a clock boundary. Surface unfinished recall as `Finish recall`. | Competing start during an active run, private notes on Home |
| **Sit (Sanctum)** | Tap practice name to switch. `Short · Daily · Deep` updates affected stave values in place. Keep minutes, beads and open minimums distinct. Bookend-fold $> 4$ rows while keeping the final stage visible. Tap a join or Repeat row for run-only inline detents. `Begin` stays one tap. | Decorative landscape, total-time guesses, permanent Home edits, separate review modal |
| **Studio (`Engrave`)** | Edit the persistent structure of the same stave. Expand one row at a time for duration, count, `WaveSculptor` (with Harmonic Lock) or bell. Fold Repeat into `steps × rounds` with breaks stated. Keep 500 ms autosave, undo, accessible move actions and explicit `Edit original`. | Duplicate previews, unrolled 108-row lists |
| **Tonight (Sanctum)** | Choose `Quiet · One · Standard` directly below the Night Stave. Tap the Rig Header for inline protocol, placement, Floor Finder, Bed Turn Check or Acoustic Horizon; tap a stave slot to move `One` chime (`First / Middle / Last`). Arm directly via `1.5 s` hold when healthy; Exception-Latch into inline fix when blocked. Keep deep-linkable `NightSetupViewModel` as the single source of truth. | Mandatory 2-step `Review` route hop on healthy nights, duplicate Home arm dialog, healthy status chips, unexplained acronyms |
| **Active (Abyss)** | `100%` `#000000` (`0.00 cd/m²`, `1 Hz` LTPO). Zero-photon `520 ms` mala haptic whisper; `900 ms` (`1,100 ms` with whisper active) visual reveal of *only* the current stave row, legal pause, and release-gated `1.5 s` end controls. Face-Down Capacitive Shield prevents phantom touches while keeping `Volume Down` and `:wear` live. Show `Tap when awake` during WBTB wake acknowledgement. Mirror legal actions in notification. Back never ends a run. | Ambient breath/ring animations, open-sit countdowns, polling UI clocks while veiled |
| **Close** | **Sit** holds `#000000` through the closing bowl’s deterministic `T60` decay + `800 ms` silence (**Post-Bell Afterglow**), then unveils actual time, accepted counts and `Done`. **Night** opens in `590 nm` Night-safe mode to `"What stayed with you?"` (`Save`, `Later`, `Arrange fragments`, `Show evidence`, and separate `Use daytime light`). Keep drafts and `.m4a` clips independent. | Premature summary during bell decay, congratulations, autoplay, automatic brightening |
| **Journal** | One chronological dated index (`Sit` / `Night` filters). Open subjective memory first, then unfold the proportional downward-time Evidence Stave (`EMITTED`, `DEFERRED`, `SKIPPED`, `UNCERTAIN`, `Unknown` gaps, optional Health Connect layer, 10-min pre-mark lens, and unguided `Count` Cadence Drift sparkline). Delete with undo. | Separate top-level histories, inverted event order, streaks, grades, causal/HRV claims |
| **Instrument** | Light, sound & touch, accessibility, background reliability (direct fix beside each blocker), and local storage (including **Sealed SAF `.zencapsule` Archive**). Preserve deep links. | Unavailable wrist prompts in strict-offline mode, developer trials in everyday setup |

---

## 2. How it should feel

- **Form & Typography.** At `390 dp` width use `20 dp` outer gutters, a `24 dp` semantic mark column (`x = 44 dp` `1 dp` Monochord rule), an `8 dp` label gap, and tabular monospace (`tnum`) values flush-right to the `20 dp` right rail. Pair a `34/40 sp` editorial serif for human/ritual voice (practice titles, recall prompt, dream titles) with `16/24 sp` sans labels, `14/20 sp` tabular mono telemetry, and one `60 dp` bottom ground action above system insets. Reserve filled shapes for the active stop and primary ground action.
- **Semantic Stave Marks.** Every `24 dp` rail mark has a distinct geometry and spoken TalkBack label:
  - `●` Solid (`6 dp`): Armed strike or player-confirmed `EMITTED`
  - `○` Hollow (`6 dp`, `1.25 dp` stroke): Unsounded slot, `SKIPPED`, or movement-`DEFERRED`
  - `◌` Dotted ring: Unconfirmed / legacy (`DELIVERY_UNCERTAIN`) — never drawn solid
  - `◆` / `◈` Diamond: Practitioner bookmark (`◈` when retained `.m4a` voice clip is attached)
  - `⫶` Segmented spine: `Count` mala stage (never fabricated minutes)
  - `⟦ ⟧` Double-hairline bracket: `Repeat` rounds block
  - `╵` Open-bottom ray: `OpenHorizon` (*Paravastha* — minimum notch fading into open space with no end cap)
  - `┴` T-bar: Hard morning `Cutoff`
- **Scale.** Minimum interactive target `48 × 48 dp`. At `320 dp` width or `200%` font scale, drop telemetry values below labels, stack actions vertically, and scroll the entire page smoothly. Above `600 dp`, center a `480 dp` instrument column (and place the Studio row editor alongside the stave when both panes fit).
- **Light & `1 Hz` Abyss.** Reuse `ZenColor`: Day uses warm vellum `#F6F3EB`, sumi ink `#252922`, muted `#63645A`, and kiln clay `#934228`; retain dark and system modes. Protected `NIGHT_SAFE` routes enforce `#000000` background, `#E05A00` primary phosphor amber (`B = 0`), `#C85A00` secondary, and `#6E3200` hairlines. Apply `LightPolicy` before first frame draw across process restore, sheets and recall. Keep the IME closed until explicit text tap and warn that third-party keyboards and system dialogs can emit white light. **Suspend all periodic UI clock coroutines (`produceState` tickers) and animations whenever veiled (`BLACK`) or backgrounded so LTPO OLED displays drop to `1 Hz` at `0.00 cd/m²`.**
- **Motion.** On a changed stop or inline drawer toggle, fire one light detent and a `140 ms` height/crossfade transition of changed values only; keep the `60 dp` bottom ground action motionless. Fade to black in `120 ms`, reveal in `180 ms`. Reduced Motion switches states instantaneously. Never animate an inferred breath.
- **5-Word Orthogonal Somatic Haptic Grammar & Sound.** Route all tactile and acoustic cues through `SensoryArbiter`, honoring independent mute toggles and dropping decorative feedback on contention. Never auto-audition on selection or raise volume automatically; explicit `[ Listen ]` previews fade out via a click-free `60–120 ms` raised-cosine ramp on exit:
  1. **Detent** (`1 × PRIMITIVE_LOW_TICK @ 0.35`): Stop/slot change only (silent on re-tap).
  2. **Receipt** (`1 × PRIMITIVE_CLICK @ 0.58`): Fires **strictly after** durable bead/bookmark commit (silent on rejected/failed writes).
  3. **Whisper** (`160 ms` pause → `1..4 × PRIMITIVE_LOW_TICK @ 0.26`, `180 ms` start-to-start): Zero-photon `520 ms` mala quarter query—distinctly softer and slower than Receipt.
  4. **Aperture** (`2 × PRIMITIVE_TICK @ 0.50`, `90 ms` gap on memo start; `1 × PRIMITIVE_LOW_TICK @ 0.65` on saved memo seal).
  5. **Covenant** (`PRIMITIVE_SLOW_RISE @ 0.45` over `1.5 s` → crisp `CLICK @ 0.75` on commit; `PRIMITIVE_QUICK_FALL @ 0.20` on early release).
- **Blind Operation.** Preserve `BlindInputReducer` invariants: `220 ms` / `< 12 dp` tap, `400 ms` two-finger memo, `520 ms` single-finger zero-photon mala whisper (when enabled on `COUNT_SIT`), `900 ms` visual reveal (`1,100 ms` when `520 ms` whisper is active), `KEYCODE_VOLUME_DOWN` counting, Silent Glyphs, pointer-release gate before any `1.5 s` destructive hold, and `4 s` auto-hide paused on touch or accessibility focus. Provide named TalkBack custom actions and explicit confirmation alternatives without adding competing gestures.

---

## 3. Core instrument physics & sovereign capabilities

Items **H, K, L, M** strengthen Zen’s baseline physics and offline data survival. Items **A–G, J** open contextually from existing stave rows/joins without adding Home chrome, shipping behind independent local flags until their hardware checks pass.

### Core H · Post-Bell Afterglow *(Sit inside the `T60` decay)*

**“Don’t lift the dark veil while the closing bowl is still ringing in the room.”** Every synthesized bowl and gong in `BellCatalog` has a deterministic raised-cosine endpoint reaching digital zero (`14–16 s`).

- Expose `acousticZeroMs` on `BellCatalog` descriptors. Add a `TAIL_RESONANCE` phase to `SessionTimeline` after the final closing strike (default enabled; toggleable in `Instrument`).
- Hold `ZeroPhotonVeil` at `#000000` (`0.00 cd/m²`) and ignore stray single taps until `strikeElapsed + bell.acousticZeroMs + 800 ms` (an `800 ms` pure-silence breath after `-60 dBFS` digital zero), then softly reveal the factual receipt (`180 ms`). Holding reveal → `Done` exits early with a click-free `120 ms` raised-cosine audio fade-out.
- On `Count → Timed` crossings where `PranicWave` starts, optionally wait for the transition bowl’s `-24 dBFS` knee (`~3.2 s`) before fading in the breath wave so modal mallet partials never clash with `PcmWaveSynth`.
- **Pass** pure `SessionTimeline` tests verifying `COMPLETED` receipt waits for `acousticZeroMs + 800 ms`, survives rotation/process restore during decay, and produces zero PCM click (`< -70 dBFS` step) on early `Done`.

### Core K · Face-Down Capacitive Shield *(Pocket, zafu & mattress ghost-touch lock)*

**“Put the phone face-down beside the pillow or inside a robe pocket without sheets or thigh heat firing phantom touches.”**

- While an active `Sit` or `Night` window is foregrounded with screen on, sample low-pass `Accelerometer` gravity at `5 Hz` (unregister immediately when display turns off overnight—zero idle battery cost).
- When $g_z < -8.5\text{ m/s}^2$ (within $\sim 28^\circ$ of flat inverted) continuously for `1.5 s`, transition `BlindInputReducer` into `CAPACITIVE_SHIELDED`: discard touchscreen `PointerDown/Move/Up` ingress while keeping **`KEYCODE_VOLUME_DOWN` clicks, `Ground Key` (`F5`) toe-knocks, and `:wear` taps 100% active**.
- Unshield within `250 ms` once $g_z > -5.5\text{ m/s}^2$ (lifting or turning face-up) so hold-to-reveal responds immediately.
- **Pass** when simulated bedsheet/palm `PointerDown` bursts produce zero beads/bookmarks while inverted, `VolumeDown` advances identically, and zero sensor listeners remain registered on screen-off or exit.

### Core L · Somatic Cadence Drift Receipt *(Non-judgmental inter-bead settling trace)*

**“See how unguided breath naturally lengthened across a mala—and seed `WaveSculptor` from where the body settled.”**

- Record monotonic inter-bead deltas $\Delta t_k$ (excluding paused intervals and rejected debounce taps) as a compact packed decisecond array ($\le 216\text{ bytes}$ for 108 beads) on `SessionLogEntity` for unguided manual `Count` stages (`N ≥ 8`).
- Never display during practice. Attach zero grades, streaks, targets or HRV/medical claims. Under Journal `Details`, render a quiet `24 dp` hairline sparkline and factual quartiles (`First quarter median: 19 s → Final quarter median: 34 s`), plus a single utility action: **`Use final rhythm in WaveSculptor`**.
- **Pass** pause/resume subtraction, process-death recovery mid-mala, `< 250 B` storage overhead, and TalkBack summary announcement (`"First quarter median 19 seconds, final quarter median 34 seconds"`).

### Core M · The Brass Capsule *(Passphrase-sealed offline `.zencapsule` via SAF)*

**“Strict `allowBackup=false` sovereignty must not destroy years of dream voice memos when hardware dies.”**

- In `Instrument → Local Storage`, add **`Seal local archive`** and **`Restore from archive`** using Android `StorageAccessFramework` (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`)—requiring **zero storage permissions and zero `INTERNET` permission**.
- Stream a deterministic archive (`WAL`-checkpointed Room database + `VoiceMemoStore` `.m4a` clips + `manifest.json` with schema version and per-entry SHA-256) through **`AES-256-GCM`** (`PBKDF2WithHmacSHA256`, `600,000` iterations, `16 B` random salt, `12 B` IV) keyed by a user passphrase.
- On restore, verify the GCM authentication tag, schema compatibility (`≤ current Room version`), and every SHA-256 digest inside a staging folder in `cacheDir` (wiped in `finally {}`) *before* atomic swap/migration. Wrong passphrase or truncated bytes fail closed with zero live data mutation.
- **Pass** `tools/releasecheck/check_release.py` (`allowBackup="false"`, zero `INTERNET`, full domain exclusions intact), bit-exact round-trip of Room `v14`, fragment groups (`F`) and `.m4a` files, and tamper-rejection tests.

---

### A · Rehearse the crossing

**“What do I do when this bell sounds?”** Tap the join `├─` between two sit stages on the Sanctum stave. Try the last action of one and the first action of the next, eyes closed.

- Start with manual `Count → Timed` and `Timed → manual Count`. Seed an isolated `SessionTimeline` one bead or `2 s` before the boundary using the real reducer, simulated clock and real blind input. Show `Practice only` before fading to `#000000`. A separate `[ Listen ]` button auditions the configured transition bell once.
- Stop on the first accepted destination action, `2 s` inside `Timed`, or `20 s` total. Reveal explains factually what happened (e.g., *“Your tap finished the mala. Nothing else is needed.”*) with `Repeat` and `Done`. Cancel on focus loss or active practice.
- **Pass** when rejected taps stay rejected, the final bead advances once, leaving cancels audio cleanly (`60 ms` cosine fade), and zero services, alarms, mic reads, saved counts or journal rows are created. Give TalkBack users identical steps with `Next`.

### B · Fit whole rounds

**“I have 12 minutes. Keep the closing stillness intact.”** In a `Repeat` row’s inline Sanctum drawer, choose *Fit this sit*. Preview what rounds remain and approve for this run only.

- Support one adjustable `Repeat` surrounded by fixed `Timed` stages (exclude open, counted, arrival and manual waits; apply `Short · Daily · Deep` first). Let $F$ be prep plus fixed stages, $S$ one round’s steps, $R$ one inter-round break and $B$ the time budget, all in milliseconds.
- Select the largest integer $1 \le n \le N_{\text{saved}}$ satisfying:
  $$F + nS + (n - 1)R \le B$$
  With `4 min` fixed, `90 s` steps, `30 s` breaks and `6` saved rounds, a `12 min` budget fits $n = 4$: show `Today · 4 of 6 rounds · 11m 30s · 30s spare`. Leave spare time unallocated. If $n < 1$, show the minimum required time and leave the plan untouched.
- Freeze the approved `RoundsExpander` plan at `Begin`; never shorten a step, invent a trailing break or overwrite the saved template.
- **Pass** at the exact millisecond boundary and `1 ms` below it, with zero rest ($R = 0$), rotation and process restore, preserving the single closing bell and recording the performed plan in history.

### C · Ask the mala by touch *(Zero-photon `520 ms` quarter whisper)*

**“Am I near the end?”** Enable *Feel my place* on a manual `Count` stage. A brief intentional hold answers through the hand while the OLED stays completely dark (`0.00 cd/m²`).

- On a single-pointer (`maxPointers == 1`, travel `< 12 dp`) hold reaching **`520 ms`** during `COUNT_SIT`, snapshot committed count $c$ and target $N$. For $N \ge 4$ and $0 \le c < N$, emit $1 + \lfloor 4c / N \rfloor$ soft `Whisper` pulses (`160 ms` quiet lead-in, `45 ms` `LOW_TICK @ 0.26` spaced `180 ms` start-to-start) while **keeping the screen at `#000000`**.
- Lifting between `520 ms` and `1,099 ms` emits **zero photons**, mutates zero counts, and keeps visual controls hidden. Continuing to hold past **`1,100 ms`** triggers visual `REVEAL_CONTROLS` showing the exact count in `#E05A00` text.
- Teach the 1–4 pulse pattern in Studio. Exclude automatic wave counting and Ground Key. Cancel immediately on stage change, second pointer (`400 ms` memo wins cleanly), pause, focus loss or higher-priority `SensoryArbiter` cue. Devices lacking primitive haptics keep normal `900 ms` visual reveal.
- **Pass** at `0, 5, 6, 17, 18` and `23` of `24` (completed stages never pulse), zero pixel excitation on lift at `800 ms`, zero unintended beads, and $\ge 18/20$ correct quarter identifications per person in blind randomized hardware trials.

### D · Can this bed feel a turn? *(Eyes-shut quarantined coupling check)*

**Test mechanical coupling between mattress and phone in natural sleeping posture before trusting a motion gate.**

- From the Tonight Rig Drawer (`Placement`), run a `20.4 s` bedside check with the phone in sleeping position (preserving charging and thermal warnings, with `Switch to nightstand` one tap away).
- Allow `4 s` to lie down and settle, `6 s` still, a soft `-18 dB` `chime_wood` ping + **`400 ms` excised ring-down quarantine** cueing *“Turn once now”*, `4 s` to roll naturally, `6 s` still, and a completion ping (pair with a large `#E05A00` visual phase readout for muted/deaf operation; **zero vibration throughout**).
- Sample `AccelerometerSource` and `StillnessDetector` continuously with `< 1 s` maximum inter-sample gap, discarding the `400 ms` post-ping quarantine window. Report `Movement registered` **only** when threshold crossing occurs inside the `4 s` turn window and zero crossings occur in either `6 s` stillness window; otherwise report `Movement while still`, `No turn detected`, or `Check unavailable`, noting a partner/pet can also move the mattress.
- Checks mechanical coupling only—never auto-tunes thresholds, certifies sleep stages or overrides arm gates. Unregister sensor listener in `finally {}` on exit, backgrounding, timeout or error.
- **Pass** synthetic still, turn, quarantined-ping, noisy, sparse and missing streams; verify mattress vs. rigid nightstand discrimination on a physical Pixel with zero leaked listeners.

### E · Save the only chime for later *(Deferral-reserved late-REM slot)*

**“If there’s only one sound tonight, let it come in late-morning REM.”** In `Passive → One`, tap a slot on the Night Stave to choose `First`, `Middle` or `Last`; the two unselected slots render hollow (`○`) to show what stays silent.

- For gate end $G$, hard cutoff $C$, raw span $W = C - G$, and stillness gate duration $T_{\text{still}}$, reserve a stillness-deferral margin $D_{\text{margin}} = \min(\lfloor W / 4 \rfloor, \max(30\text{ min}, 2 \cdot T_{\text{still}}))$ so `Last` never crowds $C$. Across usable span $W' = (C - D_{\text{margin}}) - G$, compute candidate starts:
  $$t_i = G + \left\lfloor \frac{i \cdot W'}{2} \right\rfloor, \quad i \in \{0, 1, 2\}$$
  Share this exact pure projection between the Sanctum Night Stave and `LiminalTimeline.start` (defaulting to $i = 0$ when unset for backward compatibility).
- Freeze `selectedSlotIndex` in the armed night config. Schedule only that slot’s first rung, stillness lead and boundaries; disable any slot $\ge C$; keep conditioning off and exclude `WBTB`.
- Movement deferrals may push delivery later up to $C$ under all `SilenceContract` (`F6`) shelter checks. Atomically claim the single night-token opportunity *before* player dispatch (even across deferral cue-ID updates); crash or uncertain playback spends the token with zero escalation, channel fallback or catch-up.
- **Pass** DST/clock jumps, cutoff equality, duplicate alarm broadcasts, process kill on both sides of atomic claim, and a bookmark `10 s` before delivery (requiring zero earlier chimes, $\le 1$ claimed output, and truthful `DEFERRED` / `SKIPPED` / `EMITTED` provenance).

### F · Put the dream back together

**Keep remembered narrative order separate from wall-clock chronology.** After writing first-light recall, choose *Arrange fragments*.

- Present the night’s bookmarks and retained `.m4a` clips as unclocked numbered slips (initially hiding timestamps, cue outcomes and sleep stages). Select slips, give them a shared title, and reorder via accessible `Move earlier / Move later` controls (playing audio only on explicit tap).
- Save persists a local `DreamFragmentGroup` + ordered `LiminalEventEntity` foreign-key references (`Room v14` additive migration, same-night & unique-membership constraints, transactional reorder, audio left in place in `filesDir`). Toggling `Show evidence` reveals the true downward-time chronological Evidence Stave alongside the remembered reading order without inferring grouping or mutating raw event timestamps/glyphs.
- **Pass** when two marks sharing an identical millisecond timestamp swap cleanly, survive restart, tolerate single-clip audio deletion without losing text/mark provenance, undo cleanly, and cascade-delete with the parent night (zero cloud/transcription copies).

### J · Harmonic Sadhana Arc *(Just-intonation wave-to-bowl pitch lock)*

**“Make breath wave, stage bowls and overnight Resonance Carry part of one unbroken acoustic chord.”**

- In Studio’s `WaveSculptor`, add a **Harmonic Lock** toggle that snaps `PcmWaveSynth` carrier pitch (`144–216 Hz`) to exact just-intonation intervals ($1:1$, $3:2$, $4:3$, $2:1$) of the stage’s closing `BellCatalog` fundamental (e.g., `155.6 Hz` unison with `bowl_eb3`, `174.0 Hz` with `bowl_soft` / `totem_distant_bowl`, or `192.0 Hz` fourth below `256 Hz` `totem_theta_shimmer`).
- Across the final exhalation before an `OpenHorizon` closing bowl, phase-align `PcmWaveSynth` and crossfade (`400 ms` raised cosine) directly into the bowl onset so resonance emerges seamlessly from the breath—and carries forward when `F1 Resonance Carry` arms tonight’s totem.
- **Pass** FFT/boundary waveform continuity (`< -70 dBFS` step) across all `BellCatalog` bowls, leaving free continuous Hz tuning intact when unlocked.

### G · Acoustic Horizon *(Zero-storage band-matched room-floor delta check)*

**“Catch a loud fan masking tonight’s `-42 dB` totem—or an eerie 3 AM silence making it startle.”**

- Strictly piggybacks on **already-granted** `RECORD_AUDIO` (never prompts for mic permission; invisible when ungranted). During `Floor Finder` completion, sample `2.0 s` of ambient PCM in an ephemeral RAM buffer (`0` disk writes, buffer zeroed in `finally {}`) and store only scalar 1/3-octave band RMS `calibratedBandRmsDbfs` matched to the profile totem’s partials ($174\text{–}792\text{ Hz}$).
- On explicit `Check room` in Tonight’s Rig Drawer, compute live `2.0 s` band delta $\Delta L = L_{\text{now}} - L_{\text{cal}}$:
  - $\Delta L > +6\text{ dB}$: warn `"Room is louder than calibration (+X dB) — chime may be masked"` with `Recalibrate` or `Arm unchanged` (**never** auto-increase gain).
  - $\Delta L < -8\text{ dB}$: warn `"Room is much quieter than calibration — startle risk"` with an optional run-scoped **`-3 dB` / `-6 dB` Whisper Trim**.
- **Pass** zero file allocations, `finally` buffer zeroing, clean no-op on revoked permission, and sub-80 Hz hum rejection on high-band totems.

*(Parked for `0007` Lab Spike: **Hypnagogic Drop Catcher** — Edison–Dalí continuous zero-photon thumb-contact release for N1 naps and WBTB re-entry, isolated so OEM `ACTION_CANCEL` digitizer palm heuristics can be validated on physical hardware without gating `0006`.)*

---

## 4. Build in this order

| Slice | Work | Release gate |
|---|---|---|
| **0 · Single Truth** | Close open physical `U4` checks. Build one pure `DeliveryLedgerMapper` shared across `NightFeedback`, `NightTrace` and Journal (prefer cue UUID, preserve distinct legacy rows, separate `DEFERRED` from `SKIPPED`). | Only player-confirmed `EMITTED` renders solid `●`. `null`, legacy and `DELIVERY_UNCERTAIN` render unconfirmed `◌`. Never claim audibility. Mixed fixtures agree across all views. |
| **1 · Monochord Sanctum** | Replace `LandscapeControls`, horizontal `NightScore` and duplicate Home Tonight review dialog with the unified downward-time **Monochord Stave** (`Bookend` sit compression + run-scoped inline drawers + **Zero-Hop Tonight** with Exception-Latch, backed by `NightSetupViewModel`). Suspend veiled/idle UI polling for `1 Hz` LTPO black. | Familiar `Sit` starts in `1 tap`; healthy `Tonight` arms in `1 hold` (`0` hops). Direct inline fix appears on any blocker. `Quiet` schedules zero output. `320 dp @ 200%` type & TalkBack green. |
| **2 · Somatic Sit** | Ship core **H (Post-Bell Afterglow)**, **K (Face-Down Capacitive Shield)**, and **L (Cadence Drift Receipt, Room `v14`)**; ship **A (Rehearse)** and **B (Fit rounds)** behind local flags; trial **C (`520 ms` Zero-Photon Mala Whisper)** on hardware. | Pure `SessionTimeline` & `BlindInputReducer` JVM tests first. Verify `0.00 nit` `#000000` during `520 ms` whisper and `T60 + 800 ms` tail, zero ghost touches when inverted, exact bell count. |
| **3 · Consonance & Memory** | Ship **F (Dream Fragment Arranger)** and core **M (Brass Capsule `.zencapsule` SAF `AES-256-GCM` archive)** on the additive Room `v14` schema, plus flagged **J (Harmonic Sadhana Arc)** in `core/audio`. | Populated `v13 → v14` migration test, bit-exact `.zencapsule` round-trip & GCM tamper rejection, `< -70 dBFS` wave-to-bowl handoff, zero lost notes or orphaned `.m4a` clips. |
| **4 · Nocturne Bedside** | Trial **D (Eyes-shut quarantined bed turn check)** and **G (Acoustic Horizon band-RMS delta)** before **E ($D_{\text{margin}}$ late-REM single chime)**. Version night runtime codec (`null` slot retains `First`). | Test Doze, reboot, route disconnect, muted stream, `SilenceContract` shelter and `07:00` rollover. Zero leaked sensor/mic buffers. Independent flag rollback honors active frozen nights. |

**First build ticket** — Create the mixed delivery fixtures and pure `DeliveryLedgerMapper` (**Slice 0**), wire `NightTrace`, `NightFeedback` and Journal to it, then trace one passive night end-to-end (`Tonight Stave → 1.5 s arm → mark → First-Light recall → Evidence Stave`) before touching Studio.

**Definition of done** — Run `./gradlew spotlessApply testDebugUnitTest lintDebug assembleRelease` and `tools/releasecheck/check_release.py`. Verify `320 dp` at `200%` type, TalkBack, Reduced Motion, denied permissions, strict offline operation (`no INTERNET`), `allowBackup="false"` domain exclusions, `.zencapsule` round-trip restore, `1 Hz` `#000000` veil, and overnight Pixel recovery.

Observe five returning practitioners without coaching. All five must predict tonight’s maximum sounds, find `Quiet`, arm `Tonight` in one gesture when healthy, recover controls in darkness, and distinguish `Emitted` (`●`) from `Uncertain` (`◌`) and “heard”. At least four must begin a familiar sit (sitting through the closing bowl decay) and save arranged morning recall unaided. Simplify or remove any flagged option that makes the basic path harder.

## Implementation status (18 December 2026)

Checked items are in the running app. Domain-only work stays unchecked. See [0006-deviations.md](0006-deviations.md).

- [x] Slice 0 delivery ledger. Solid marks require player-confirmed `EMITTED`. A later receipt replaces an earlier claim. Deferrals stay. Legacy rows do not merge on timestamp alone.
- [x] Slice 1 vertical night stave and direct 1.5 s arm. First, Middle, and Last share one plan with Night Setup. An expired slot explains the blocker and does not keep the practice claim.
- [x] Slice 2 Sit stave, bookend fold, today-only fit, crossing rehearsal, cadence sparkline, afterglow, shield, and whisper. Afterglow stays off until a physical listen.
- [x] Slice 3 dream arranger on first-light and the night summary. Instrument seals and restores a `.zencapsule` only after the staged file verifies. Harmonic lock remains a Studio switch without a physical listen.
- [x] Slice 4 Tonight rig opens the bed-turn check and Acoustic Horizon. The late-REM slot is armed from the stave. No mattress or room listen has been run.
- [x] Archive rollback leaves an open database untouched until replacement starts, and a rejected restore does not keep imported recordings.
- [x] Tonight's maximum counts scheduled sounds, including conditioning, from the same timeline the night arms.
- [ ] Physical Pixel, Watch, mattress, and listening checks.
