# Plan 0004: The Disappearing Instrument

## Zen's circadian sanctum, sensory language, and six flagship capabilities

| Field | Decision |
|---|---|
| Status | Design proposal and engineering handoff; not implementation approval |
| Date | 2026-12-13 |
| Baseline | The working tree, including its existing uncommitted changes, not an imagined greenfield app |
| Audience | Principal Android/Compose engineer, Wear engineer, interaction designer, practitioner conducting device QA |
| Scope | UX milestones U1–U4; feature milestones F1–F6; phone-first, optional wrist and local sleep imports |
| Product boundary | A personal instrument for an already instructed practice and subjective nocturnal exploration; not a teacher, sleep diagnostic, or detector of spiritual attainment |
| Deliverable | This document only. No application code, existing plans, or execution-queue approvals are changed |

> **Zen should become easier to operate as the practitioner becomes less available to operate it.**
>
> Prepare in light. Practice by touch. Explore in darkness. Integrate without judgment.

### Reading contract

- **Observed** means present in inspected source. **Proposed** means new behavior specified here. **Experimental** means an interaction or inference must pass a physical feasibility gate before shipping.
- Numerical thresholds below are initial engineering constants and acceptance targets, not validated physiological boundaries. Store algorithm versions; never silently reinterpret old observations with a new classifier.
- The six features are original proposals for this implementation, not a claim of worldwide novelty, patentability, or demonstrated meditation/lucid-dreaming efficacy.
- Source references `[S01]`–`[S18]` are listed in §10. Repository references are root-relative. Platform evidence establishes constraints, not the efficacy of the proposed features.

**Document map:** §0 repository findings and honesty gates; §1 critique and circadian behavior; §2 navigation; §3 sensory/design system; §4 runtime contracts; §5 six feature specifications; §6 wireframes; §7 schema and capability map; §8 milestones; §9 verification; §10 sources.

---

## 0. What is actually here—and what the new instrument must not pretend

### 0.1 Repository inspection ledger

| Inspected area | Consequential observation |
|---|---|
| `README.md`; `docs/plans/README.md`; plans 0001–0003 and deviation records | M0–M6, L1–L4, K1–K5 and Repeat already exist. This is a redesign of a capable instrument, not a feature wish list starting from zero. |
| `app/src/main/kotlin/dev/zen/app/ui/shell/ZenAppChrome.kt` | Four equal tabs, persistent offline badge, history, theme, and a filled Settings action. Settings visually competes with practice. |
| `app/src/main/kotlin/dev/zen/app/ui/home/HomeScreen.kt` | Diagnostic strip precedes practice; primary sequence, Liminal, Zero-Look Mala, calibration, and hardware status are separate surfaces. Mala can launch the same sequence again through a second presentation. |
| `app/src/main/kotlin/dev/zen/app/navigation/ZenNavHost.kt`; `MainActivity.kt` | Feature graphs and active-practice routing already exist. Reuse these; do not rewrite the engine to change navigation. |
| `core/designsystem/.../component/InstrumentPrimitives.kt`; `theme/ZenColor.kt`; `theme/ZenTypography.kt` | Good reusable tokens and local fonts already exist. The dominant problem is repeated containers and equal emphasis, not missing visual sophistication. |
| `core/designsystem/.../component/StageStrip.kt`; `TimerRing.kt` | Strip is weighted/color-coded; the ring has two progress tracks, ticks, and an optional independent 4-second breathing animation. That decorative breath must not compete with the actual Pranic Wave. |
| `feature/sequences/.../domain/Models.kt`; `SadhanaDepth.kt`; `SessionTimeline.kt`; `ui/editor/` | Timed, Count, OpenHorizon, and Rounds are real domain structures. Rounds expand at Start; the editor has 500 ms autosave and grouped Undo. Preserve all three behaviors. |
| `feature/sequences/.../domain/Models.kt` | `autoCountFromWave` already exists. Calling automatic wave-counted beads a new flagship would be repackaging. |
| `feature/liminal/.../domain/LiminalTimeline.kt`; `NightRuntime.kt` | WBTB rebound is anchored to the bridge schedule, not measured sleep onset. Runtime time is monotonic; `transitionSeq` protects alarm transitions. |
| `feature/liminal/.../ui/night/NightScreen.kt`; `NightTouchTracker.kt` | Night keeps the display awake; a barely lit drifting status remains visible. Single tap and 400 ms two-finger memo already exist. |
| `feature/liminal/.../session/MattressAccelerometerGate.kt` | Six-minute sensor windows use a partial wake lock with an eight-minute timeout. “Low-power sensor” does not mean the complete implementation is free of CPU wake cost. |
| `core/wrist/.../WristRemClassifier.kt` | A 3-minute HR window, minimum 45 samples, 2 BPM sample spread, and movement heuristics choose gate verdicts. These are not validated REM detection or beat-to-beat HRV. |
| `wear/src/main/.../WristActivity.kt`; `WristNightService.kt`; `WristFeedback.kt` | The “watch face” is a black companion Activity, not a custom system watch-face service. Sampling currently uses Health Services `MeasureClient`. |
| `core/wrist/.../WristLink.kt` | Reachable nodes are sorted by `isNearby`, not restricted to nearby nodes. Messages are sent to every reachable peer. |
| `feature/liminal/.../data/SleepStageSource.kt` | Uses Android 14 framework `HealthConnectManager`, not an AndroidX client. Preserve this API boundary unless a separately approved migration is needed. |
| `feature/liminal/.../ui/components/HypnogramChart.kt` | Already a stepped Canvas chart, not merely static bars. However, `UNKNOWN`/generic `SLEEPING` currently share the Light row. Uncertainty needs its own visual encoding. |
| `core/database/.../ZenDatabase.kt`; `entity/`; `core/datastore/` | Room is version 6. Night tags are currently night-level CSV; event rows have no typed phenomenon or UUID. Active session/night snapshots are separate DataStore JSON envelopes. |
| `app/src/main/AndroidManifest.xml`; `res/xml/data_extraction_rules.xml` | `allowBackup=true`; cloud-backup rules include database and settings directories. Zero `INTERNET` permission does not, by itself, satisfy “no cloud telemetry export.” |
| `docs/adr/0001-session-timing.md` | Preserve monotonic boundaries, stale-alarm rejection, asynchronous audio, and reboot-as-interrupted behavior. Existing physical QA is not proof of every new behavior below. |

`...` in this ledger abbreviates the inspected module's `src/main/kotlin/dev/zen/...` package path, not a proposed directory.

### 0.2 Honesty gates, before visual polish

1. **590 nm is a palette name, not a spectral certificate.** An RGB OLED rendering `#C85A00` is not a monochromatic 590 nm emitter. Enforce `B == 0`, `G <= 0x5A` on app-owned night pixels; never claim measured wavelength, melatonin protection, or medical sleep benefit.
2. **Black, display-off, and 1 Hz are different states.** A black foreground Activity can accept touches while the panel remains on. An off/locked display generally cannot deliver those app gestures. Android's frame-rate request is a hint, not a command that guarantees a panel's LTPO operating point. Do not promise 1 Hz on every brightness/OS configuration. [S09]
3. **No “exact second of consciousness loss.”** Touch release, stillness, and watch BPM cannot establish this. Ship a last-interaction timestamp and an explicitly uncertain quiet-transition bracket, not a sleep-stage diagnosis. Quiet wakefulness is a real confound. [S16]
4. **No absorption score.** Motionlessness is motionlessness. Heart-rate settling is a peripheral observation. Neither establishes Paravastha, samadhi, REM, OBE exit, or the quality of a sit.
5. **No hidden backup exception.** U1 must disable app cloud backup and exclude sensitive data from device-transfer rules too. Android documents differences in device-to-device behavior, so verify extraction rules as well as `allowBackup=false`. Existing external backups are not automatically erased by an app update. Tell the owner how to review them without claiming Zen can remotely delete them. [S03]
6. **Data Layer is not inherently Bluetooth-only.** It can use a cloud path. `MessageClient` is best-effort; a successful send does not prove durable application acceptance. Merely filtering `isNearby` reduces exposure but does not create an enforceable transport guarantee. [S01, S02]
7. **Strict wrist release boundary:** until a Bluetooth-only guarantee is demonstrated for the target setup, the sovereign release disables all Data Layer payload transmission, including replies. Phone operation remains complete. A separately gated engineering trial may use radios isolated from WAN on both devices, Bluetooth re-enabled, and remote nodes rejected; this is not an unattended production guarantee. If the public API cannot enforce the iron law, keep the wrist path unshipped rather than quietly relaxing it. Do not substitute custom BLE without changing the user's Data Layer mandate.
8. **Health Services is not a continuous background ECG.** `MeasureClient` is for short-lived measurements; passive delivery is batched and lacks exact sample-time guarantees. U3 must audit the existing six-minute background gate rather than using it as permission to add all-night high-rate HR. F2 works without watch HR. [S04, S05, S06]
9. **Health Connect is a local reader, not a promise about Fitbit's upstream behavior.** Zen reads what is already present locally and never initiates provider/cloud sync. Missing or stale stages mean “not available,” never fabricated REM. Imported wearable labels are estimates. [S15]
10. **The OS owns some light and sound.** Microphone privacy indicators, permission dialogs, system bars, accessibility speech, calls, alarms, and the lock screen cannot be recolored or suppressed by an ordinary app. “Zero-photon” means app-owned pixels at zero, with these limits disclosed. Voice recall is therefore incompatible with an absolute no-system-light requirement; Silent Glyphs are the strict-dark alternative. [S10]

---

## 1. Ruthless critique and the new north star

### 1.1 The shell currently asks the wrong question

The current shell asks, **“Which subsystem do you want to inspect?”** The practitioner needs, **“What must happen next, and can I stop looking now?”**

| Current choice | Friction at a lived moment | Replacement |
|---|---|---|
| Hub and feature tabs show overlapping entry points | At 05:00 the owner must distinguish a sequence start, Mala launch, and Sadhana destination | One pinned practice with one Begin action; counting is a stage attribute, not another front door |
| Healthy alarm/battery/veil diagnostics above practice | Converts routine arrival into a maintenance checklist | Only actionable exceptions before Start; full diagnostics live under Instrument |
| Persistent offline badge | Reassures by repeating an invariant while backup/transport still need real auditing | Explain sovereignty once in onboarding and Instrument; prove it in release gates |
| Equal-weight Sadhana, Liminal, and Insights tabs | Makes analysis as visually urgent as settling down | Stable Sanctum entry; Studio and Journal remain secondary, spatially stable doors |
| Three top-bar icons, with filled Settings | The brightest affordance is configuration | One quiet Instrument menu; Night-safe reveal is available without a global toolbar |
| Card inside card, badges, eyebrows, recessed metrics | Borders create many competing “objects” on a small surface | One continuous canvas with spacing, one axis, and one active focus |
| Same hierarchy at 14:00 and 22:45 | Demands daytime working memory at lights-out | State-specific density, never automatic rearrangement beneath a finger |
| Mixed time/count/progress graphics | A count segment can appear to have a known duration; OpenHorizon looks finishable | Explicitly different time, count, and open-ended geometries |
| Independent breathing glow | Can imply a second pace unrelated to real audio | A single shared phase source for any visible, acoustic, and haptic breath |
| “Sweet spots,” breakthrough rates, and bright event nodes | Implies an objective success condition and encourages nightly outcome pursuit | Event adjacency with denominators, uncertainty, and self-report attribution; no “best night” |
| Watch-only sound fallback | Loss of connection may wake a partner | User-selected delivery contract; strict-silent means skip, never covertly ring |
| Morning statistics before recall | Asks the owner to interpret before preserving fragile recollection | Raw capture first; timeline and correlations only after Save, Later, or an explicit inspection request |

Keep the flatness, local fonts, deterministic engine, holds, Undo, and monochrome night palette. Remove their dashboard arrangement, not their useful precision.

### 1.2 Paradigm: one sanctum, three depths of attention

**The Disappearing Instrument** is a stable spatial architecture with a circadian *presentation*, not a clock-controlled rearranging app.

1. **Prepare:** one next action; exact details available one level down.
2. **Inhabit:** no navigation chrome; a black field routes intentional touch, hardware input, sound, and haptics.
3. **Integrate:** recollection first, observations second, comparisons only by request.

Time suggests a starting face. Explicit intent and an active runtime always outrank time. Night safety stays latched through a running night and morning recall—even if 07:00 passes. There is no geolocation, online sunrise service, or inferred religious practice schedule.

### 1.3 The five lived moments

| Moment | Entry and density | Primary action | What disappears | Exit |
|---|---|---|---|---|
| Brahmamuhurta / morning sadhana | Pinned sequence, selected depth, one meaningful total; ≤3 actionable groups | Begin; immediate black preparation field | Last night's outcomes, device status when healthy, charts, all percentages | Quiet closure → optional note; no accomplishment screen |
| Daytime Studio & Review | Explicit Studio or Journal; high-contrast, full labels, precise units | Edit one stage or inspect one question | Nothing hidden behind gestures alone | Back returns to the same Sanctum face and scroll position |
| Dusk sadhana → night arming | Pinned evening sit; after closure, one optional “Carry this tone tonight” link | Complete sit, then separately Arm night | No auto-start of sleep exploration; no premature watch/mic permission dialog | Night contract → conditioning if selected → Veil |
| 04:45 liminal threshold | Same active runtime, no clock, no persistent status pixel | One bookmark/glyph, optional voice hold, or no interaction | Every app-owned visible element; no new decision about protocol | Automatically stays dark; explicit 900 ms hold reveals controls |
| First-light integration | Still Night Amber by default; “What remains?” above evidence | Save text, attach existing memo, or Later | Hypnogram, rates, suggestions until raw recall is preserved or deliberately skipped | Reveal night's trace; optionally enter daylight Journal |

**Success measures:** fewer required decisions, shorter eyes-open setup, reliable blind completion, less unwanted cueing, no lost capture. Never retention streaks, “REM wins,” or minutes as moral achievement.

---

## 2. Exact navigation and spatial architecture

### 2.1 Retire the four-tab bar; do not replace it with a novelty rotary navigator

A circadian dial looks poetic but requires learning spatial targets at precisely the wrong moment. Use a **stable Sanctum with three named doors**; only the central face changes. A small circadian arc may explain the selected mode in daylight, but it is never the sole control.

```text
SanctumRoute
 ├─ Face: Sit | Tonight             explicit 2-position selector
 ├─ StudioRoute                    bottom-left text door, fixed position
 │   ├─ SequenceLibrary
 │   ├─ SequenceEditor(sequenceId)
 │   │   ├─ StageSheet(stageId)
 │   │   └─ WaveSculptor(stageId)
 │   └─ AcousticProfiles → FloorCalibration
 ├─ JournalRoute                   bottom-right text door, fixed position
 │   ├─ RecallDraft(nightToken)    first when unresolved and user chooses it
 │   ├─ NightTrace(nightId)
 │   ├─ SitTrace(sessionId)
 │   └─ CompareQuestion(filters)
 └─ InstrumentSheet               top-right, secondary, no filled tile
     ├─ Appearance / accessible contrast / gesture rehearsal
     ├─ Reliability / audio routing / privacy
     └─ Optional wrist / local sleep access

Begin → StartReview? → ActivePracticeRoute(token)
Arm   → NightContract → ActivePracticeRoute(token)
ActivePracticeRoute → RevealControls → CloseHold → Recall/QuietClosure
```

- Reuse feature navigation graphs. `HomeRoute` becomes Sanctum; old Sadhana/Liminal/Insights destinations redirect to the appropriate stable door, without breaking history/deep links.
- Active-practice recovery goes directly to its dark route before ordinary chrome renders. A plain launcher opening with an active night does not flash the Hub first.
- Sanctum face selector is a 56 dp segmented text control. Switch by tap; optional horizontal swipe starts only inside that control, travels ≥48 dp, and has horizontal displacement ≥1.5× vertical displacement. A whole-page swipe is not navigation.
- Studio and Journal are ordinary 56 dp text buttons, not a three-item persistent navigation bar. They disappear on nested and active routes; standard Back returns to the prior door.
- Start remains a tap when readiness is established. Arm night uses a 1.5 s hold because it commits an overnight output contract. Holds remain for Skip/End, not every routine action.
- No radial hidden settings menu, edge-swipe dependence, or device-tilt navigation. OS edge gestures remain OS-owned; Back interception must not imply ownership of Home, Power, notifications, or emergency access.

### 2.2 Entry resolver: deterministic, inspectable, non-intrusive

Priority: `activeRuntime > explicitRoute > unexpiredManualFace > userScheduleSuggestion > lastFace`.

- Optional user schedule seeds from existing 21:00–07:00 Night Amber behavior; schedule is editable for shift work. “Morning” is an owner's label, not detected Brahmamuhurta.
- Manual face choice lasts until the next configured schedule boundary. Once a route opens, time never changes its layout; apply a new suggestion only on a later cold/idle entry.
- An unfinished recall adds a single “Keep last night's recall” line on Sanctum; it does not hijack an intentional morning sit.
- `LightPolicy = DAY | NIGHT_SAFE | BLACK` is separate from `SanctumFace` and `PracticePhase`. A daytime night session still enters Night-safe and Black; a nocturnal editor remains Night-safe without moving controls.
- The Night-safe latch is released by “Use daytime light,” not by a clock tick, process restart, or the completion of a night.
- Settings diagnostics classify **blocking**, **degraded**, and **informational**. Missing reliable night scheduling blocks arming; unavailable optional HR does not. Muted audio offers a deliberate silent contract or Fix, never a fake ready badge.

### 2.3 One blind input arbiter

Implement a pure `BlindInputReducer` in `core/common`, driven by normalized pointer/key events; Compose/Wear adapters do hit testing and semantics only. Never layer independent `clickable`, swipe, two-finger, and hold detectors over the same black field.

| Input | Count sit | Other sit stage | Night | Shared exclusion |
|---|---|---|---|---|
| One tap, up within 220 ms, travel <12 dp | Bead, subject to existing stage refractory interval | No advance; optional controls peek via named action only | Untyped bookmark; WBTB_WAKE instead acknowledges wake | No synthesized click after any recognized multi-pointer gesture |
| One finger held ≥900 ms | Reveal controls, no bead | Reveal controls | Reveal controls, no tag | Reveal stays up until release, then 4 s of inactivity; touch freezes timeout |
| 1.5 s on visible Skip/End | Existing hold action | Same | End night | Must release the reveal gesture before starting a destructive hold |
| Two fingers held 400 ms | No recording | No recording | Existing opt-in voice capture | No bookmark on lift beyond the memo's own event; maximum 180 s |
| Directional glyph | Disabled | Disabled | F3 only, after rehearsal | Disabled during conditioning, wake acknowledgement, voice, reveal, or F2 touch witness |
| Volume Down key-down, repeatCount=0 | Existing count route | No remapping unless an explicit mode supplies one | Ordinary stream control; no covert glyph mapping | Only while the Activity owns input; do not promise delivery while locked/backgrounded |

Touch thresholds are in dp, converted once per gesture. Orientation locks at practice entry. Pointer cancellation, focus loss, or unexpected third pointer cancels recognition without an action. TalkBack uses named semantics actions instead of these raw gestures; do not steal its explore-by-touch navigation. [S11]

---

## 3. Surface, motion, canvas, acoustic, and haptic system

### 3.1 Surface and type: less furniture, more instrument

| Token / rule | Day / Studio | Night-safe preparation | Black operation |
|---|---|---|---|
| Background | Existing Obsidian `#121315`; optional existing light theme | `#000000` | `#000000` |
| Primary text | Existing high-contrast `onBackground` | `#E05A00`; contrast test against black required | None |
| Accent | Solar Amber; Indigo only for a second data dimension | `#C85A00`, with no blue anywhere | None |
| Hairline | Existing subdued neutral | `#6E3200` decorative only | None |
| Secondary readable text | Inter 15 sp / 22 sp | Same primary-text luminance; distinguish by size/weight, not unreadable dimness | Semantics only |
| Title | Space Grotesk Medium 28/34 sp | 24/30 sp, sentence case | None |
| Numeric focus | JetBrains Mono Regular 40/48 sp, `tnum` | 32/40 sp, one value at most | None |
| Instrument labels | Inter Medium 13/18 sp | 14/20 sp | Named accessibility actions |
| Spacing | 24 dp page gutter; 32–48 dp between groups | 28 dp gutter; 48–64 dp between groups | Full field |
| Controls | ≥48 dp target, normally 56 dp | ≥56 dp, primary 64 dp | Whole-field gestures; explicit accessible alternatives |

- Mono is for quantities, not every eyebrow. Stop capitalizing every label and presenting atmosphere as telemetry.
- Remove resting borders from top-level sections. Use a single 1 physical-pixel axis for diagrams; interactive slider tracks are ≥2 dp with an invisible 48 dp hit area. A hairline must never be the only focus indicator.
- Keep `InstrumentCard` for real contained objects in libraries and destructive summaries. Replace nested `RecessedWell` usage with whitespace and alignment. Do not eliminate useful grouping at 200% font scale.
- Night composition uses a closed palette. Disable dynamic color, default Material scrims, ripples, cursor/selection colors, overscroll glow, and white placeholder assets on app-owned night routes. Interpolate only between approved night colors once night is latched.
- Day → night switch is a 120 ms fade to black, token swap while black, then 180 ms reveal. Never interpolate through a white/dynamic theme. Respect reduced motion by performing the swap without animation.
- At 200% type, switch instrument canvases to a stacked label/value representation if needed; no horizontal scrolling for essential actions. Test text, focus rings, error labels, and chart legends, not just the base color table.

### 3.2 Light choreography and real power states

`PREPARED → ENTERING_BLACK → BLACK_TOUCH_READY ↔ REVEALED → FINISHED_BLACK`.

- Begin: 240 ms fade into black after a durable runtime save. No “success” ring. A prepared haptic confirms arming only after persistence.
- Sit veil: default 8 s idle before black; never while a finger is held. Respect existing configurable delay and keep-screen setting. No timer recomposition under a fully black veil.
- Night: status disappears after 4 s; thereafter **no drifting status pixel**. Keep touch-ready only by explicit selection; remove decorative frame callbacks and visual clock updates. This is not true display-off or AOD.
- `BLACK_SCREEN_OFF` is a separate, opt-in battery mode: display can sleep; alarms continue, but phone gestures do not. UI states “Use wake/unlock to capture.” Do not silently select this to improve battery results.
- Reveal: 180 ms bounded opacity appearance; 4 s after all pointers lift, fade back over 240 ms. End of a night remains black until explicit recall/reveal. Permission prompts happen during setup, never as a nocturnal surprise.
- Use `WindowInsetsControllerCompat` and existing token-owned `WindowRequests`. Ask for a suitable low-power display mode only if the device actually advertises it; do not set fictional 1 Hz IDs or assume a Compose frame loop controls LTPO. Record actual display behavior in QA. [S09]
- Watch ambient remains blank. Ambient touch may wake before input is delivered; never count the same physical touch as both an ambient wake and a bead unless the active Activity actually receives an intentional event.
- Security option: `FLAG_SECURE` for recall and live-night surfaces; no lock-screen memo text. This does not recolor the OS privacy indicator or prevent the user from operating system controls.

### 3.3 Sequence Score: replace the progress strip's false equivalence

`SequenceScore` is a vertical, left-aligned spine with four geometries:

- **Timed:** a ruled segment annotated with duration; within a time-only group, length can encode duration. Minimum visible length 24 dp.
- **Count:** bead marks plus explicit target, e.g. `24 counted`; no conversion into minutes unless the user explicitly views a labeled pace-based estimate.
- **OpenHorizon:** an open line after a minimum-time notch; never a closing progress arc or implied remaining total.
- **Repeat:** a bracket around its named steps plus `× rounds`; open one bracket to inspect/edit. Never expand 108 rounds into the visual list.

Tap a segment → its sheet. Press its drag handle for 300 ms → reorder, with one H1 detent per slot, no crossing animation through unrelated rows. TalkBack exposes Move earlier/later. Keep stable stage IDs and grouped Undo. Header says `18 min timed + 24 breaths + open rest`, not a dishonest exact total.

Depth selector shows three stops `Short · Daily · Deep`, not a continuous percentage. Selecting a stop previews changed fields as muted previous value → new value; Repeat stays unchanged under existing rules. Start snapshots it; it never mutates the saved sequence.

### 3.4 Session aperture: replace the concentric timer

- Timed: one 120° arc, 2 dp stroke, and optional remaining time when revealed. No outer session-completion ring and no decorative ticks.
- Count: one bead notch with a discreet `count / target` reveal; not 108 miniature dots competing for attention.
- OpenHorizon: a horizontal line with an open end; elapsed time appears only on request. Meeting the minimum produces the configured whisper, not a screen reward.
- Repeat: two plain lines, `Nabhi` and `Round 2 of 3`; show a phase notch only while revealed.
- Wave phase, if visible, reads the same monotonic phase used by audio/haptics. Delete the unrelated infinite breathing animation from this flow.

### 3.5 Wave Sculptor: edit a breath, not six anonymous sliders

Render one horizontal cycle: ascent, optional crown silence, descent, optional base silence. The vertical ordinate is **synthesis pitch**, explicitly `144–216 Hz`, not an anatomical measurement.

- Four movable time boundaries, each with a 48 dp hit area; 100 ms internal quantization, 0.5 s visible edit steps. Numeric sheets retain exact supported values and all existing bounds.
- Inhale/exhale retain saved ratio when “Link” is enabled; holds are separate and never inferred from sensors. F4 can suggest only the duration portion it actually observed.
- `Hear one cycle` is press-and-hold, starts at the current phase origin, stops with a 120 ms fade on release. Maximum 60 s; no preview auto-play on entering Studio.
- Lengthening sits behind `Evolution`, showing the existing every-six-cycles rule and cap. A ghost trace previews the cap; it is not a forecast of the body.
- Accessibly expose four adjustable ranges, link state, named presets, and preview Start/Stop. At large font size, use these controls as the primary layout, with the chart decorative.

### 3.6 Floor Finder: a threshold instrument, not a fake sound-level meter

Keep the existing calibrated listening ladder: 3 s silent lead, −54 to −6 dBFS in 3 dB steps, 2.8 s pulse spacing, and 700 ms reaction grace. `dBFS` is digital attenuation here, not measured room dBA or ear-level SPL. The microphone is not needed for this calibration.

- Setup shows output route, stream, stream step, tone identity, phone placement, and one `Begin listening` action.
- During listening, black full-screen “I hear it” target; no animated meter telling the listener when they ought to hear something.
- Captured result reveals one horizontal threshold notch. An optional second pass brackets perception at the prior step and captured step; label the result an audibility bracket, not a laboratory hearing threshold.
- Two passes differing by >6 dB cause `Room or placement changed—keep the quieter plan or retry`; never automatically raise output to compensate for uncertainty.
- Calibration identity includes route, sound/envelope version, system stream step, and placement. Changing any invalidates the match. `AudioDeviceCallback` invalidates on route changes; the actual player/routing callback confirms the selected route when available. [S12]

### 3.7 Night Trace and comparison canvas

Use aligned tracks, not a glowing hero chart:

1. **Practice:** preceding sit and explicitly selected carried tone; facts, not a causal arrow.
2. **Estimated sleep:** imported Awake/REM/Light/Deep steps with source label; Unknown/generic Sleeping get a separate hatched band. Leave gaps as gaps.
3. **Output:** attempted, accepted-by-device, skipped, and uncertain cue markers, each geometrically distinct.
4. **Recollection:** untyped/typed bookmarks and memos; self-reported episode duration as a translucent band when supplied.

One vertical cursor links the tracks. Tap selects the nearest event within 24 dp; drag pans only after 12 dp; pinch zoom is optional and always has `Whole night`, `Previous event`, `Next event` equivalents. Render a semantic event list beneath or instead of Canvas.

The comparison view asks one question, e.g. `Recorded recollections after an evening sit?` Show `4 of 9 nights` versus `2 of 8`, period, missing-data count, protocol mix, and whether notes were actually completed. Missing recall is not “no experience.” “REM overlap” is observed cue overlap with an imported label, not a hit-rate claim of causation or successful induction. The absence of an Awake label within 3 minutes does not prove the cue did not wake someone.

No correlations on the primary morning capture surface. No predictive score, ranked “best practice,” significance badge, or automatic ritual escalation from a tiny personal dataset.

### 3.8 A small haptic language, with explicit actuator limits

Centralize the grammar in `core/audio`, with device rendering adapters on phone and watch. Query `VibratorManager.defaultVibrator`, `hasVibrator()`, `hasAmplitudeControl()`, and `arePrimitivesSupported()`; use supported `VibrationEffect.Composition` primitives or `createWaveform(timings, amplitudes, -1)`. Primitive duration is hardware-defined; requested gap is not the primitive's total duration. Do not describe a primitive as an exact six-millisecond physical impulse. [S07, S08]

**Notation:** `T(scale)` is supported `PRIMITIVE_LOW_TICK`; waveform fallback is 8 ms with amplitude `round(255 × scale)`. `R(duration, peak)` and `F(duration, peak)` are 20 ms stepped half-cosine rise/fall envelopes, beginning/ending at zero; a two-sided swell has a 20 ms zero tail. Zero-amplitude segments are silence. Values are initial perceptual-tuning parameters, not actuator acceleration guarantees.

| ID | Meaning | Initial envelope | Acoustic equivalent / rule |
|---|---|---|---|
| H1 | Durable acceptance / one bead | `T(.35)` | None by default |
| H2 | Count milestone | `T(.35), 80 ms gap, T(.55)` | Existing optional milestone tick only |
| H3 | Armed / ready | `R(180 ms,.35), F(180 ms,.35)` | None at night; optional audition in rehearsal |
| H4 | Paused / shelter engaged | `T(.35), 180 ms gap, T(.35)` | No audio; different timing from milestone |
| H5 | Boundary through sealed ears | Preserve existing 2 s Jyoti-safe swell, peak 165/255 | Configured stage bowl; never triggered for a bookmark |
| H6 | Explicit action unavailable | `T(.45), 70 ms gap, T(.45), 70 ms gap, T(.45)` | No failure beep in the bedroom |
| H7 | Memo listening | `T(.25), 60 ms gap, T(.25)` | No recording tone; Android indicator remains possible |
| H8 | Memo retained | `T(.25)` | No replay; cannot imply speech transcription |
| H9 | End/Skip commitment | Progressive 1.5 s hold feedback, peak .40, cancel on release; H1 only on persisted commit | Configured final/transition sound, not an extra UI chime |
| H10 | Wrist Ghost pulse | `T(.12/.17/.22)` for permitted ladder steps | No sound in strict-silent contract; exact perceptibility must be calibrated |

- On unsupported amplitude control, do not turn feather cues into full-strength surprise pulses: strict-silent wrist cueing becomes unavailable. In explicit daytime rehearsal, users may choose a binary timing fallback.
- Keep the API 34-compatible Composition/waveform implementation as the baseline. Newer envelope/builders may be used behind verified runtime/SDK capability guards, but an uncalibrated platform fallback must never silently replace a strict-night feather cue. Primitive scale `0` is not a reliable silence instruction; omit the primitive for silence. [S07, S08]
- No haptic acknowledges persistence before it succeeds. Watch's pending state is not an acceptance tick. With haptics disabled, the named accessible/visible result remains authoritative.
- One `SensoryArbiter` serializes effects: user stop > capture acknowledgement > stage boundary > wave > preview. Capture suppresses Ghost output; stage-boundary swell suspends wave vibration then rejoins its actual phase, preserving existing behavior.
- Never queue an old feedback cue behind a long swell. Drop stale UI acknowledgement after 500 ms; show its result on reveal. Never count vibrations emitted by Zen as input to F4/F5.
- Use `VibrationAttributes.USAGE_TOUCH` for explicit interaction feedback and the chosen alarm/media policy for scheduled cues. An alarm usage is not permission to defeat DND, user vibration settings, or accessibility preferences.
- Haptic motifs are learned in setup and scoped to context. Five phenomenon signatures are an opt-in extension (§5), not a ten-pattern onboarding exam.

### 3.9 Acoustic language

- **Boundary:** existing ascending C3, E♭3, G3, B♭3 bowls; keep sound identity and strike counts. Ladder position encodes stage progression, not spiritual height.
- **Breath:** existing live fundamental `144 → 216 Hz` and fifth; holds remain silent. No layer of confirmation beeps over the breath.
- **Night invitation:** strike-free envelope, equal or gentler than the saved profile; all delivery bounded by calibration and F6's contract.
- **Input acceptance:** haptic only by default. Silent gestures must remain silent.
- **Interruption:** fade ongoing synthesis within 120 ms where possible, yield audio focus, and never replay the missed sound in a burst. On Android 15+ targeting 35+, focus requests require a foreground app or qualifying foreground service. [S13]
- Audio route and system stream are explicit. Do not change system volume, switch from Media to Alarm, bypass DND, or route a whisper calibrated for the speaker into newly connected earbuds.

---

## 4. Shared engineering contract for all six features

### 4.1 State, durability, and clock discipline

- Keep `SessionTimeline` and `LiminalTimeline` pure. All sensors yield timestamped evidence; only a controller reducer chooses actions. Rendering never advances the practice.
- Continue `elapsedRealtime` within a boot. Capture wall time + offset + boot count for historical presentation. Never compare watch elapsed time directly with phone elapsed time.
- Introduce a versioned `PracticeInput` envelope: `protocolVersion`, `practiceToken`, `stageInstanceId?`, `eventId(UUID)`, `inputKind`, `source`, `sourceSequence`, `sourceBootId`, `ageMs`, `payload`.
- Phone is authoritative. Validate token, stage, freshness, and vocabulary; serialize with existing controller mutex. Persist the new runtime **and its receipt/deduplication state in the same DataStore update**, then acknowledge. Persisted runtime events carry stable UUIDs into Room on completion.
- Bound pending watch requests to one per source. Use a per-token/source high-water sequence and stored last receipt; a retry uses the same ID/sequence. Out-of-order unseen inputs are rejected, not guessed into order. Long historical replay is not a live control path.
- Watch stamps a local input before send and transmits its local age, not an assumed synchronized timestamp. Bracket phone time using a recent ping/round-trip measurement; uncertainty >2 s makes timing `uncertain`. Counts older than 2 s cannot affect a new stage. Historical bookmarks can be retained as delayed recall with an uncertainty band, never backdated to cancel a cue already delivered.
- No global “exactly once” promise for physical sound. Persist an output claim before emitting; if death occurs between claim and effect, mark delivery uncertain on recovery and prefer omission over duplicate nocturnal stimulation.
- Room finalization is idempotent with a unique `practice_token` on finished sessions/nights, unique event UUIDs, and transactional insert/upsert. Retrying completion must not duplicate history. Active DataStore is cleared only after history commits.
- Keep legacy payload decoding. Missing new fields means legacy semantics, not inferred consent. Reboot ends the active practice as interrupted; force-stop is not ordinary process death and cannot be promised automatic recovery.
- Never perform sensing, sound completion, or network waits under a controller mutex or alarm receiver. Preserve the existing short receiver lifetime; file I/O/acknowledgement failures yield an honest pending/unavailable result, not a counterfeit success.

### 4.2 Power and permission policy

- No new permanent polling service. Reuse the legitimate active-practice services and existing exact-alarm abstraction; use WorkManager only for deferrable cleanup, not precise nocturnal cues. Verify `canScheduleExactAlarms()` at arming. [S17]
- A non-wakeup sensor plus a sleeping CPU can lose timely delivery. Choose bounded foreground sampling, supported batching, or a timed partial wake lock explicitly; unregister and release on every exit. Never infer “asleep” from missing sensor callbacks. [S14]
- `MeasureClient` is allowed only for explicit short foreground measurement in this design. Background wrist evidence must come through a platform-supported passive path with the correct per-OS permissions, and may be too stale to use. Do not start a fictitious exercise to obtain sleep HR. [S04, S05, S06]
- No sensor permissions for F1, F3, F6 phone operation. Accelerometer sampling does not need microphone access. Voice capture asks for `RECORD_AUDIO` only through opt-in setup; existing recordings remain usable when permission is revoked.
- Microphone capture stops on release, 180 s, activity backgrounding, privacy-switch failure, audio interruption, or night end. Do not add a background microphone service just to make the darkness claim more convenient.
- Battery numbers in §9 are release budgets to measure, not claims already achieved. When a budget or capability fails, disable only that experimental modality and preserve the deterministic phone instrument.

### 4.3 Privacy and accessibility are not premium modes

- No Internet permission in either merged release manifest; no upload/export action for telemetry; no telemetry SDK; no remote assets/fonts/models; sensitive files excluded from all backup/transfer domains.
- Raw sensor windows stay in bounded RAM and are discarded after producing explicitly consented aggregates. Default retention is only necessary settings, session events, and user recall; no hidden all-night sensor log.
- Accessible equivalents use labeled buttons, `stateDescription`, `CustomAccessibilityAction`, and a linear event list. Timed holds have a focusable action that opens a clear confirm/cancel pair for users who cannot sustain a hold. Never make accessibility require an unsafe low-contrast view.
- No automatic TalkBack live announcements on a silent night. User-invoked actions may speak through the user's chosen accessibility route; disclose that speech is OS/user-controlled and can disturb a shared bedroom. Do not disable TalkBack to preserve silence.
- In a strict shared-room contract, absence of a safe delivery channel means omission. Missing watch, Health Connect, sensor evidence, focus, or permission does not become permission to improvise a louder substitute.

---

## 5. Six flagship features

| ID | Feature | New capability—not an existing feature renamed |
|---|---|---|
| F1 | Resonance Carry | An explicit, versioned acoustic identity passes from a completed evening sit to a separately calibrated night invitation |
| F2 | Threshold Bracket | WBTB timing can reference an observed return-to-quiet anchor, with uncertainty and a deterministic timer fallback |
| F3 | Silent Glyphs | Five subjective phenomenon labels can be captured in darkness without voice, with event-level provenance |
| F4 | Somatic Arrival | A short, confidence-gated observation can propose a natural-cadence prelude without scoring absorption |
| F5 | Ground Key | The phone's accelerometer becomes an optional foot-operated input on a tested rigid surface, with stage-aware safe-boundary behavior |
| F6 | Silence Covenant | The night's contract treats silence as a protected output: acknowledgement creates shelter; unavailable wrist delivery never secretly becomes sound |

### F1. Resonance Carry

**Pitch:** Carry a tone from the end of an evening sit into the night—not a score, a familiar invitation.

#### Aha

Zen already knows exactly which bowl and synthesis parameters accompanied a sit. Its night cue currently belongs to another subsystem. A deliberately chosen acoustic identity can connect the two without claiming that longer practice predicts REM, or asking the practitioner to build a second ritual from scratch.

#### End-to-end interaction

1. **Eyes-open setup:** Sequence detail → `Night bridge` → `Carry closing tone`. Default off. Choose the last OpenHorizon entry bowl or an explicit existing ladder bowl. Show `Closing practice: G3 · Night version: strike-free G3`; audition requires a held button, never auto-plays.
2. **Consent boundary:** The owner calibrates that exact night version with Floor Finder. A previous Theta Shimmer floor is not silently reused for a new spectral envelope. Until calibrated, `Carry tonight` is unavailable but the ordinary night plan remains available.
3. **Eyes-closed sit:** No added sound, sensor, prompt, or end-screen interaction. The engine snapshots the actual tone identity when the selected boundary occurs. Completing a sit alone neither arms a night nor schedules new cues.
4. **Dusk handoff:** Quiet closure offers `Use this tone tonight` and `Not tonight`. A tap selects a bridge draft; H1 only after save. A single optional self-report, `Settled / Stirred / Leave unmarked`, is a note—not a classifier input. `Stirred` offers a cue-free night; it does not diagnose autonomic state.
5. **Night arming:** Night Contract names the source sit, tone, calibration, and unchanged timing. Arm requires 1.5 s. Conditioning uses the carried night version only if already opted in; no extra conditioning is added.
6. **Half-asleep execution:** The carried Ghost tone replaces, never layers on, the selected cue. No strike transient, no start/end beep, no hidden amplification. Haptics follow F6's delivery contract.
7. **Morning:** A thin link on Night Trace reads `Tone carried from 20:38 sit`. First-light raw recall precedes showing this association. “Was this familiar?” is optional self-report; no “anchor strength” score.

#### Mechanics and state machine

`OFF → OFFERABLE → SELECTED → CALIBRATED → ARMED_SNAPSHOT → CONSUMED`; any mismatch → `NEEDS_CALIBRATION`, not a guessed substitute.

- Eligibility is a selected completed sit ending within the preceding 8 hours; expiry is an organizational rule, not a biological memory claim. Interrupted sits require deliberate selection in Studio; no automatic offer.
- `ResonanceDescriptor` contains `version`, `sourceSoundId`, `fundamentalHz`, `partialRatios`, `partialGains`, `envelopeId`, `synthVersion`, and a canonical content hash. “Same resonance” means identical declared synthesis identity, not a recording of a room or body.
- Reuse offline `tools/bellsynth/bellsynth.py` for versioned strike-free variants. Initial envelope: 800 ms raised-cosine attack, 400 ms plateau, 1,600 ms release; fixed normalization, zero discontinuity at endpoints. Preserve the original boundary bell asset unchanged.
- Audio remains in `core/audio` through `BellPlayer`/the existing backend. The chosen `AudioAttributes` and stream step come from the matched calibration. No new microphone, sensor, network, or continuous process.
- Do not change WBTB wake, bridge duration, or REM windows based on sit length, depth label, or breath count. Such an inference is not established by this repository or the sources. F2 independently handles the return-to-quiet anchor.
- Night snapshot copies the descriptor and calibrated output; deleting the source sequence must not alter an already armed night. Deleting the source sit removes the personal provenance link, retaining only the generic selected sound needed for that night's record.
- Battery/Doze: no sensor cost; same number of scheduled outputs as the preexisting plan; no separate bridge alarm. Reuse `AlarmScheduler` and stale-boundary handling.

#### Edge cases, safety, accessibility, recovery

- Route/stream/sound-version change invalidates calibration; no nocturnal recalibration. Under a strict contract, skip and log. A sound fallback is allowed only if explicitly previewed and separately calibrated at arming.
- Use the existing single active-practice coordinator. A completed sit and an armed night cannot both own audio. Audio focus loss never causes an immediate replay on regain.
- DND/Alarm/Media follow the selected contract; no forced Alarm route. All held auditions have semantic Start/Stop alternatives and accessible exact pitch/tone labels.
- Persist the selected bridge before H1 and snapshot it before H3. On process recovery, restore immutable identity, not “most recent sit.” No history means no suggested bridge, not an error.
- Phone-only behavior is complete. Watch can deliver only the selected haptic modality if the sovereignty gate is satisfied; Health Connect is unnecessary.

#### Module and schema footprint

- `feature/sequences/domain`: attach the optional bridge candidate to the session plan and record the selected boundary's actual descriptor in `SessionRuntimeCodec` output.
- `feature/liminal/domain`: add `NightBridgeSelection`, calibration-match validation, and snapshot field in `LiminalConfig`/`NightRuntimeCodec`.
- `core/audio`: descriptor + deterministic variant catalog; `tools/bellsynth/`: assets and normalization/endpoint tests; `core/designsystem`: one bridge row and audition control, not a new card category.
- `core/database`: `resonance_links(id TEXT PK, source_session_id INTEGER NULL REFERENCES session_log ON DELETE SET NULL, descriptor_json TEXT NOT NULL, created_wall INTEGER NOT NULL, expires_wall INTEGER NOT NULL)`; add nullable `bridge_descriptor_json` and `bridge_source_session_id` to `liminal_sessions`.
- `liminal_profiles`: add `calibration_fingerprint_json TEXT NULL`; null means legacy/unverified for a carried variant. Existing profiles remain usable for their existing sound.
- DataStore: optional `bridgeDraftId`; active JSON stores descriptor/hash and matching calibration. `wear`: no required change. F1 ships without F2–F6.

### F2. Threshold Bracket

**Pitch:** Start the return-to-sleep schedule from observed quiet when available—and say plainly when it is only a timer.

#### Aha

“Eight minutes awake” and “now asleep” are different events. The fix is not to dress a weak sensor classifier as exact consciousness detection. It is to preserve the last intentional action, observe a bounded interval of quiet, and make the choice of scheduling anchor visible and recoverable.

#### End-to-end interaction

1. **Setup:** WBTB → `Return anchor`: `Preset bridge` (existing behavior) or `Observe quiet` (experimental). `Observe quiet` explicitly describes the uncertainty and allows `If uncertain: skip rebound cues` (default) or `Use preset bridge` (opt-in fallback).
2. **Optional touch witness:** A rehearsed `Rest a finger, then let go comfortably` mode records release. Hold ≥2 s to establish contact; no requirement to maintain effort or “catch” unconsciousness. Contact times out after 90 s. This gesture exists only in the explicitly entered witness substate and cannot simultaneously reveal controls or tag a phenomenon.
3. **WBTB wake:** A tap acknowledges the wake as today. During the configured bridge, the system is silent. The ordinary NOD sound is suppressed in Observe-quiet mode unless the owner separately enables it in setup; do not cue the crossing you are trying not to disturb.
4. **Return:** A touch release or `I'm returning` accessible action establishes the last interaction. Without either, observation starts at the configured bridge end and is labeled accordingly. One H1 may acknowledge the explicit action, then no more feedback or readiness pulses during observation.
5. **Execution:** If qualifying quiet appears, freeze the conservative anchor and schedule +20/+35/+50 minutes relative to that anchor. If it does not, apply the saved fallback. No screen asks for a decision at 04:45.
6. **Morning:** Show `Last touch 04:46; quiet evidence 04:47–04:50; cues referenced 04:50`. Underneath: `Sleep may have begun before or after this interval.` Never display `Asleep at 04:47:13`.

#### Mechanics and state machine

`WBTB_BRIDGE → OBSERVING → QUIET_CANDIDATE → ANCHOR_LOCKED → REM_WINDOWS`.
Alternative exits: `OBSERVING → UNKNOWN → PRESET_FALLBACK | NO_REBOUND`; explicit bookmark → `OBSERVING` restart only within the original observation deadline.

**Initial evidence rule, explicitly heuristic:**

- Observation deadline: 15 minutes after bridge end. Phone motion sensing: at most two 180 s blocks, at most 360 s total; never renewed by noisy sensor events indefinitely.
- Use `SensorManager.TYPE_ACCELEROMETER`, request 5 Hz (`samplingPeriodUs=200_000`); actual arrival timestamps determine gaps. First 30 s estimate stationary gravity using a low-pass filter with a 1 s time constant.
- Mattress-only quiet candidate: at least 120 s with ≥90% expected samples, 95th percentile dynamic acceleration <0.035 g, no impulse >0.12 g, and no app input. A callback gap >5 s invalidates that block. These thresholds describe detectable motion, not sleep.
- Nightstand placement supplies **no body-motion evidence**. Absence of nightstand movement must not produce a qualified candidate. Mattress evidence is optional and unreliable with a partner/pet; default uncertainty is preserved.
- A supported wrist can supply the motion candidate when the phone is on a nightstand: request accelerometer samples at 5 Hz in the same bounded 180 s block; require 120 s of ≥90% coverage, 95th percentile dynamic acceleration <0.05 g, no impulse >0.20 g, and fresh usable HR confirming that the watch is worn. These are separate wrist thresholds, not the mattress classifier reused unchanged. Send only an aggregate with timestamp/coverage and reject unqualified transport. No watch/no valid wrist evidence leaves the nightstand path manual or unknown.
- Watch evidence may annotate a candidate only if supported passive HR data actually covers the interval: ≥12 valid points spanning ≥120 s, newest point ≤30 s old at evaluation, no off-wrist/charging state, and median BPM at least `max(3 BPM, 5% of baseline)` below an explicit awake baseline. Missing data, no baseline, or background access denial is `UNKNOWN`, never zero BPM. This adds `HR_SETTLING_PRESENT`, not “REM confirmed.”
- Awake baseline, if requested, is an explicit ≤60 s foreground watch measurement during preparation; it does not start a long-lived `MeasureClient` stream. Passive results are often too sparse for this rule; that is an expected fallback, not a defect to conceal. [S04, S05, S06]
- `quietEvidenceStart` and `quietEvidenceEnd` are the observed bracket. They do **not** bound actual sleep onset. Use its upper endpoint as the scheduling anchor to avoid inventing an earlier crossing; evidence quality is `TOUCH_ONLY | MOTION_QUIET | MOTION_WITH_HR | UNKNOWN`, never a numeric clinical confidence.
- A qualified motion block can work phone-only. Touch-only data remains `UNKNOWN` for quiet inference; the user may choose it as an explicitly labeled manual timer anchor, never as physiological confirmation.
- Before the first cue, new intentional input cancels the candidate schedule and can reopen observation if the original 15-minute deadline has not elapsed. After first output, no retroactive re-anchoring; F6 shelter handles awake input.
- Pending boundaries retain `(token, transitionSeq)` protection. Anchor replacement cancels old alarms before new scheduling; no orphan +20-minute cue survives a re-anchor. A local deadline boundary handles timeout; no every-second polling alarm.

#### Power, safety, accessibility, recovery

- A timed partial wake lock is permitted only for each active non-wakeup sensor block, with a 190 s watchdog; release immediately on completion/cancel/background policy change. Persist consumed sensing budget before starting a block, so death cannot replenish it. [S14]
- The same two-block/360 s cap applies independently on the watch if wrist motion is used. Register passive HR only for the selected observation interval, clear it on completion/deadline, and reject batches outside that interval. Lack of timely passive data is an expected Unknown result; never substitute rapid background MeasureClient sampling.
- Do not place a charging/hot phone under bedding or the body. If safe mattress placement is unavailable, select nightstand/manual fallback. Any coupling from the partner makes uncertainty higher; there is no spouse-specific classifier.
- Process death discards incomplete raw evidence, preserves last interaction and spent budget, and reconstructs only a fully persisted anchor. Reboot ends the night; ordinary process death must not turn `UNKNOWN` into asleep.
- DND and audio focus affect output, not the evidence label. If sensors are unavailable, show a pre-sleep degraded status; never wake the owner to request body-sensor permission.
- TalkBack uses `Begin quiet observation`, `Record return time`, and `Use preset tonight`; touch witness is never mandatory. Enabling touch exploration disables its raw hold detector.
- Do not represent the existing BPM-spread `WristRemClassifier` as beat-to-beat HRV. No illness, medication, or autonomic diagnosis is inferred. There is no recommendation to deprive sleep to improve classifier performance.

#### Module and schema footprint

- `feature/liminal/domain`: new pure `ReturnAnchorReducer`, `QuietEvidence`, `ReturnAnchorPolicy`; add `OBSERVING_RETURN`/deadline boundaries without changing passive TLR semantics.
- `feature/liminal/session`: reuse bounded accelerometer source with explicit sampling budget; remove assumptions that every sensor silence is success; orchestrate optional passive evidence through `core/wrist`.
- `core/common`: source-quality/time-bracket types; `core/scheduling`: reuse interface, add no periodic worker. `core/designsystem`: evidence bracket and accessible anchor choice.
- `core/database`: `night_anchor_observations(id TEXT PK, night_id INTEGER NOT NULL REFERENCES liminal_sessions ON DELETE CASCADE, last_input_wall INTEGER NULL, evidence_start_wall INTEGER NULL, evidence_end_wall INTEGER NULL, chosen_anchor_wall INTEGER NULL, quality TEXT NOT NULL, fallback TEXT NOT NULL, algorithm_version INTEGER NOT NULL)`; no raw HR or accelerometer arrays.
- DataStore: active JSON adds policy, deadline, spent sensing milliseconds, anchor version, evidence provenance, and pending-alarm revision. Settings store default policy only after explicit consent.
- `wear`: short foreground baseline and optional supported passive summaries; permission denial cleanly removes the HR annotation. Health Connect has no real-time role.

### F3. Silent Glyphs

**Pitch:** Give an experience a private, tactile name before words or light are available.

#### Aha

A bookmark remembers *when*, but not *what*. Voice can wake a partner or be physically unavailable. A gesture relative to where a finger lands—not a tiny invisible button—can preserve a provisional category without asking for language.

#### End-to-end interaction and exact vocabulary

Setup offers a no-pressure 30-second rehearsal on a visible field. Each direction is announced visually/accessibly and demonstrated haptically; users may retain plain bookmarks forever. No mastery badge or score.

| Gesture from arbitrary interior contact | Stored provisional tag | Confirmation after durable save |
|---|---|---|
| Swipe left | `VIBRATIONS` | Three `T(.22)` with 45 ms gaps: flutter |
| Swipe right | `OBE_EXIT` | `R(120 ms,.30)` then `T(.30)`: lift |
| Swipe up | `LUCID_DREAM` | Two `T(.30)` with 100 ms gap: clear pair |
| Swipe down | `FALSE_AWAKENING` | `T(.30)` then `F(160 ms,.30)`: return |
| Stationary press, released at 300–550 ms | `VOID_OR_STILLNESS` | `R(120 ms,.25), F(120 ms,.25)`: soft enclosure |
| Ordinary tap ≤220 ms | No tag / `UNCLASSIFIED` | H1 |

- Display label for `VOID_OR_STILLNESS` is `Void / profound stillness (your description)`. A user may write “samadhi” in a note; the software does not authenticate spiritual attainment.
- Phone directional stroke: total displacement ≥24 dp and ≤96 dp, duration 80–450 ms, dominant axis ≥1.7× minor axis. Watch: ≥14 dp and ≤44 dp. Commit on release, not threshold crossing, so changing direction can cancel.
- Diagonal/too-short/too-long strokes yield an unclassified bookmark only if they meet the ordinary tap rule; otherwise no event. Never guess a category from an ambiguous gesture. Optional H6 occurs only during rehearsal, not every accidental night contact.
- Stationary travel <12 dp. Release at 221–299 or 551–899 ms produces no tag; a continuing ≥900 ms hold reveals controls. This deliberate dead band prevents a slow reveal from prematurely logging Void.
- Start within the app's interior field: reserve 24 dp from phone system-gesture edges and 12 dp from the watch's circular rim for directional recognition. Plain tap remains available in the safe content region. Do not promise control of OS bezel/edge gestures.
- At night, one gesture is enough; no visual reveal, modal, or spoken confirmation. Target recognition ≤450 ms and phone save-to-feedback p95 ≤100 ms. “About half a second” is a motor target, not a guarantee that a delayed wrist link confirms within 500 ms.
- Morning: show `You marked: Lucid` with `Change`, `Keep unclassified`, and `Add detail`. Preserve original tag and capture time separately from later interpretation.

#### Sensor and state mechanics

`IDLE → TRACKING_ONE → TAP | GLYPH | VOID_PRESS | REVEAL`; a second finger arriving before commit transfers exclusive ownership to `VOICE_CANDIDATE`; recognized voice produces one memo bookmark, not a duplicate glyph.

- Implement with Compose `awaitEachGesture`, pointer timestamps, and cancellation; recognition itself is pure and unit-testable. No accelerometer, HR, microphone, or background sampling is needed.
- Conditioning ignores night capture as currently documented. In `WBTB_WAKE`, the first intentional tap/gesture only acknowledges the wake; do not simultaneously tag an OBE. In F2 touch-witness mode, its contact owns the pointer until release.
- A new tagged bookmark cancels the current escalation immediately and, when enabled, creates F6 shelter. Storage failure must not prevent an in-memory emergency suppression of sound; it does prevent a success haptic and is reported on reveal.
- Repeated identical capture within 800 ms merges into one event. Generic and typed captures across devices referring to the same pending episode can merge by receipt/episode ID, not merely by wall-clock coincidence. Distinct deliberate later events remain distinct.
- Watch protocol v2 carries token, event UUID, tag, source sequence, and age; wait for durable phone receipt before acceptance haptic. Retry identical message at 250 ms and 750 ms, then keep as local pending recall; never claim it is saved to the phone. Strict sovereignty gate still applies.
- Phone and watch use their own haptic calibration. Temporal signature is preserved, strength is not assumed equal. With no reliable watch amplitude control, use a rehearsed time-only accessible alternative or plain bookmark mode.
- Battery/Doze: touch-ready display cost is already explicit; no added sensor/service. A watch message can wake an ordinarily killed phone via the existing listener path, but not promise recovery from force-stop or an unavailable transport.

#### Edge cases and accessibility

- Palm/third-pointer/cancel events produce no category. Never use pressure values as a universal physical force threshold; touchscreen pressure is not calibrated across devices.
- Wet glass, gloves, neuropathy, tremor, or unlearned signatures: retain full-field unclassified tap and accessible labeled category buttons in Reveal. The user may disable directional recognition independently of bookmarks.
- TalkBack custom actions expose each category and ordinary bookmark; swipe recognition is disabled under touch exploration. A Switch Access grid is available without timed gestures.
- No category implies truth about an external event. Store “self-reported experience,” not a sensor-confirmed OBE. No fear-inducing “failed exit” or “false consciousness” copy.
- Voice permission denial does not disable glyphs. DND can block haptics; no sound fallback. A failed haptic is not proof the event failed to save.

#### Module and schema footprint

- `core/common`: `BlindInputReducer`, `PhenomenonTag`, input receipts; `core/designsystem`: rehearsal, `BlindField`, named actions; `core/audio`: five opt-in motifs.
- `feature/liminal/ui/night/NightTouchTracker.kt`: adapt to the shared reducer; `NightRuntime`, `NightRuntimeCodec`, summary and history render provisional tags and edit history. `feature/sequences`: use shared arbiter without enabling taxonomy in sits.
- `core/database`: add to `liminal_events`: `event_uuid TEXT NULL` with unique index for non-null values, `phenomenon_tag TEXT NULL`, `original_tag TEXT NULL`, `input_source TEXT NOT NULL DEFAULT 'LEGACY'`, `capture_uncertainty_ms INTEGER NULL`, `edited_at_wall INTEGER NULL`.
- Preserve existing `tags_csv` as legacy night-level report. Do not fabricate event-level classifications from it. Backfill event UUIDs deterministically from legacy row IDs only during a tested migration; do not create duplicate anchors.
- DataStore active event JSON includes tag, original tag, UUID, source, and receipts. `wear`: extend protocol, local pending queue bounded to 32 captures, and explicit pending state; no Health Connect change.

### F4. Somatic Arrival

**Pitch:** Before the instrument asks for a rhythm, let it briefly listen for the rhythm already present.

#### Aha

A saved breath preset can be technically beautiful and wrong for the first minute of this morning. The missing interaction is an *arrival*, not an overnight biometric score: observe briefly, accept uncertainty, and offer a separate prelude that meets the body without rewriting the initiated practice.

#### End-to-end interaction

1. **Eyes-open setup:** Start sheet → `Arrive first` → `Observe resting rhythm`, `Tap my rhythm`, or `Use saved practice`. No default biometric obligation.
2. **Phone observation:** While awake and seated, rest the unplugged phone in a comfortable supported hand/lap position that moves gently with ordinary breathing; do not press it into the body. Observe for up to 90 s with the screen black. This is not a placement instruction for sleep and not a request to alter breathing.
3. **Manual alternative:** Tap five naturally occurring inhale starts. Use the median of four intervals; label it `Your marked rhythm`. No microphone, breath-holding challenge, or counted “performance.”
4. **Optional wrist observation:** A ≤60 s foreground watch check can show `Pulse settling / no clear change / insufficient reading`; it does not estimate breath from BPM. No raw BPM need appear on Sanctum.
5. **Preview:** Reveal `Observed cycle about 9 s; use a 60 s arrival?` with `Use`, `Adjust`, `Skip`. H1 on explicit selection. If confidence fails, say `No clear rhythm—use your own pace`, not “poor coherence.”
6. **Eyes-closed prelude:** Guide a maximum 60 s at the chosen natural cadence with zero holds. No autonomous lengthening. At its end, fall silent; the already approved practice begins after the existing prep boundary. If the transition would demand an abrupt pace change, show that difference in setup and let the owner skip the prelude.
7. **After sit:** Optional short check-in repeats the same posture/route. Review may show `Observed rhythm before / after` and coverage. Never “absorption 87,” a rank, or a longitudinal goal to lower HR.

#### Sensor and signal mechanics

`IDLE → OBSERVING → QUALITY_CHECK → SUGGESTION | INSUFFICIENT → ACCEPTED | DISCARDED`.

- Android `SensorManager.TYPE_ACCELEROMETER` at requested 25 Hz (`40_000 µs`), foreground, bounded 90 s. Use hardware timestamps; resample only short gaps ≤200 ms. Longer gaps invalidate affected windows.
- Remove gravity/drift; project onto the axis with strongest stable low-frequency energy. Filter candidate motion to 0.05–0.5 Hz; estimate cycle by autocorrelation over lags 4–20 s and verify time-domain peaks. Filter start/end transients are discarded, not treated as breaths.
- Initial quality gate: ≥4 complete cycles, peak autocorrelation ≥0.60, interval coefficient of variation ≤0.20, candidate-band SNR ≥6 dB against adjacent motion bands, and <10% contaminated samples. Gross motion >0.10 g, touch input, phone rotation >10°, and any Zen vibration invalidate their surrounding two seconds.
- These are **respiratory-motion candidates**, not airflow, tidal volume, CO₂ sensitivity, apnea detection, or medically validated respiration. A motionless rigid nightstand is insufficient. A vibrating floor or moving hand can spoof the signal; uncertain output must stay unavailable.
- Derive only cycle duration. Do not infer inhale/exhale/hold physiology from accelerometer direction. Preview uses the owner's chosen inhale/exhale ratio, zero holds, and existing allowable duration bounds; impossible ratios/durations produce no automatic suggestion.
- Raw sensor buffers never enter Room. Freeze the selected prelude before practice; later movement never automatically changes the sacred sequence or increments beads. The prelude is not counted toward Count targets.
- Optional HR settling: compare medians of the first and final 20 s of a short valid foreground sample; require ≥5 usable samples in each interval and a decrease of ≥3 BPM to label `lower in this observation`. Otherwise no clear change. Never present this as parasympathetic activation or practice quality.
- Optional post-sit measurement is explicit and separate; do not disturb OpenHorizon to obtain data. A saved manual baseline remains usable without watch, Health Connect, or phone respiratory-motion detection.

#### Battery, safety, accessibility, recovery

- Sensors stop at 90 s, screen exit, cancel, high-motion rejection timeout, or process death. No sampling across the whole sit or night. A ≤100 s timed wake lock is allowed only if black-touch-ready measurement otherwise loses samples; do not extend on retries.
- No microphone means no bedroom recording and no request for recording access. Audio preview uses the existing focus/stream settings and never plays automatically when quality passes.
- Preserve the user's initiated instructions. No inferred retention, breath restriction, or increasing depth. `Stop pacing` is always available; discomfort means stop the guide and return to natural breathing, not “push through.”
- Permission denial or off-wrist readings remove only the optional pulse comparison. Irregular readings do not generate a health warning or a diagnosis.
- TalkBack uses `Start observation`, `Mark inhale`, `Stop`, `Use suggestion`, `Skip`; a normal numeric cycle editor is an equal alternative. Haptic-only prelude remains available if audio is inaudible; no new metric is compulsory.
- Process death discards incomplete observations. Accepted prelude snapshots survive ordinary death; do not restart a finished prelude on restore.

#### Module and schema footprint

- `feature/sequences/domain`: `ArrivalObservation`, pure `ArrivalQualityGate`, `ArrivalPreludePlan`; `session/SessionRuntimeCodec`: accepted prelude and consumed boundary.
- `core/common`: bounded signal-processing utilities and quality enums; no generic “AI engine” module. `core/audio`: reuse Pranic Wave with fixed cadence and zero holds; no extra synth stack.
- `core/designsystem`: arrival curve/quality label and manual marking control. `feature/liminal`: may display the observation as context in Journal, but must not use it to infer night timing.
- `core/database`: `arrival_observations(id TEXT PK, session_id INTEGER NULL REFERENCES session_log ON DELETE CASCADE, kind TEXT NOT NULL, cycle_ms INTEGER NULL, source TEXT NOT NULL, quality TEXT NOT NULL, coverage_pct INTEGER NOT NULL, hr_change_bpm REAL NULL, algorithm_version INTEGER NOT NULL, captured_wall INTEGER NOT NULL)`; persist only after explicit `Keep with sit` consent, off by default.
- DataStore: per-start ephemeral suggestion; accepted prelude in active JSON; optional preference to offer Arrival, never automatic permission consent. `wear`: short foreground observation only; no new all-night sampling.

### F5. Ground Key

**Pitch:** When hands are occupied, let two gentle toe knocks become a deliberate key—not a guess that movement was a breath.

#### Aha

Zen already counts waveform cycles and accepts Volume Down. Neither gives a practitioner with hands in mudra an intentional *manual* input without touching glass or wearing a watch. A supported phone on the same rigid surface as a small foot movement can act as a contact microphone through its accelerometer, without recording audio. The genuinely new capability is stage-aware manual control, especially “finish this Repeat step, then wait.”

**Experimental feasibility boundary:** surface coupling may be too weak or too noisy on the target floor/case. This is not guaranteed by owning a Pixel. If ordinary gentle movement cannot pass calibration and false-trigger gates, ship the rest of Zen and leave Ground Key unavailable. Do not instruct harder stamping, phone placement under a foot, or changes to an instructed posture.

#### End-to-end interaction

1. **Setup:** Studio → `Hands occupied` → `Ground Key`. Place the unplugged phone securely, screen up, on a rigid stable surface near—not under—the foot; no glass-edge loading, unstable stand, mattress, charging cable underfoot, or proximity to water.
2. **Calibration:** 5 s quiet baseline, five paired gentle knocks, then 15 s ordinary non-command movement. Each successful example receives H1 only after its measurement window closes. Keep `Use taps/Volume Down instead` visible.
3. **Select exact semantics:** `Count my beads` for manual Count stages, or `Pause at the next boundary` for Repeat/Timed Wave work. Show a one-line description for every stage before Start. Do not make the same pair unpredictably mean both count and pause.
4. **Eyes-closed Count:** Two knocks separated by 140–300 ms count one bead on the second classified impact; obey `max(stage.minIntervalMs, 1,200 ms)` refractory guard. Feedback is H1 or H2 only after persistence.
5. **Repeat:** A pair requests `finish this step, then wait`; H4 confirms the request. Complete the current timed step, but do not start the next step/break or emit its bell. A later pair resumes at that boundary with H3 and exactly one configured next-step cue. A second pair before the boundary cancels the pending wait with H3.
6. **Timed Wave:** If this mode was selected, a pair pauses the wave and stage timer together; another pair resumes. No abrupt waveform restart from the wrong phase. Auto-counted wave stages use this clutch behavior, not additional manual beads.
7. **OpenHorizon:** Ground sensing is off by default; stillness is not a demand to monitor feet. Finish through existing phone/watch/accessible controls. This limitation is declared before Start, not discovered in mudra.
8. **After sit:** Quiet summary can show `Ground input used; 2 ambiguous pairs ignored` under Details, not as practice quality. Recalibrate only when case/surface changed; do not force repeated daily setup.

#### Sensor and classifier mechanics

`DISABLED → CALIBRATING → READY → LISTENING → PAIR_CANDIDATE → ACCEPTED | REJECTED`; interference → `MASKED`; repeated unreliable motion → `SUSPENDED`.

- `TYPE_ACCELEROMETER`, request 100 Hz (`10_000 µs`), active sit only. Actual effective rate must be ≥80 Hz and no callback gap >100 ms during a pair. Do not require `HIGH_SAMPLING_RATE_SENSORS` for this rate. Stop on any ineligible stage.
- High-pass dynamic acceleration at 8 Hz; detect short transients with 10–80 ms duration. Initial peak threshold `max(0.015 g, 6 × baseline MAD)`; require a calibrated command/noise amplitude separation ≥3× and consistent impulse shape across the five examples.
- Pair interval 140–300 ms, no third qualifying impact within 120 ms, and pair peak ratio between 0.4 and 2.5. Commit after that 120 ms disambiguation tail, not on every local peak.
- Reject sustained motion >400 ms, orientation change >8°, phone lift, simultaneous screen/key input, or poor sample coverage. Thresholds are an interaction recognizer, not a breathing classifier.
- Mask from 50 ms before scheduled app vibration/speaker output through 300 ms after its known end; extend for measured ringing during calibration. Mark these intervals from `SensoryArbiter`, not by assuming the sensor can distinguish Zen's own sounds.
- **Full-duplex refusal:** Ground Key is unavailable while continuous phone-speaker Pranic Wave or continuous phone vibration contaminates the sensor. If a quiet usable input interval cannot be guaranteed, do not enable clutch mode for that configuration. Supported alternatives are a silent/manual Count, a validated non-phone-speaker route, or existing keys/watch. This is a shipping boundary, not an invitation to an unvalidated echo canceller.
- `ManualGround` and `WaveAuto` are exclusive count authorities in the selected stage. A pair in WaveAuto is a clutch, never a bead. Phone/watch manual events still route through the same authority/refractory policy; simultaneous sources cannot double-count.
- Persist `pendingBoundaryHold` with the current logical Repeat block/round/step identity. Do not rely only on the index of expanded Timed stages when editing or recovering a plan.

#### Battery, safety, accessibility, recovery

- Active sensing budget is 60 minutes per explicitly armed sit; preflight announces this limit. A timed wake lock is held only for listening if non-wakeup delivery requires it, with cumulative budget persisted; no overnight reuse. If the estimate exceeds budget, offer ordinary controls rather than silently exhausting mid-practice.
- Unregister during pause except the minimal explicit resume-listening period selected in setup, capped at 5 minutes and included in the same budget. If it expires, resume requires ordinary controls; announce this in setup, not by a loud timeout alarm.
- End/Skip never come from foot impacts. No destructive or protocol-changing action is inferred from floor noise. Interference suspends sensing and is visible on the next reveal; optional single H6 only if it will not surprise the owner.
- DND can suppress feedback; acceptance still lives in the runtime. Speaker changes invalidate the calibrated interference assumptions. A call pauses Ground listening alongside session interruption handling.
- After process death, restore the count and pending boundary hold, but require a 2 s quiet re-acquisition before accepting Ground input. If no reliable baseline returns, disable this modality rather than generate catch-up knocks.
- Users unable or unwilling to move a foot have identical core functionality through tap, Volume Down, existing wave auto-count, watch when supported, TalkBack, or Switch Access. No mandatory body gesture and no promise that feet are compatible with every mudra/posture.

#### Module and schema footprint

- `feature/sequences/domain`: pure `GroundKeyRecognizer`, `InputAuthority`, `BoundaryHold`; retain Repeat's logical source mapping in expanded plans. `SessionTimeline`: explicit wait-at-boundary state and phase-preserving resume.
- `feature/sequences/session`: bounded accelerometer adapter and shared input reduction; no microphone. `core/audio`: expose known output/masking intervals; `core/designsystem`: calibration/rehearsal and unavailable-state explanation.
- `core/database`: nullable `input_policy_json` on `stages` for stage intent only; `ground_key_profiles(id TEXT PK, name TEXT NOT NULL, config_json TEXT NOT NULL, algorithm_version INTEGER NOT NULL, calibrated_wall INTEGER NOT NULL)`, storing robust aggregate parameters, never raw traces.
- DataStore active JSON: selected profile hash, authority, consumed sensing budget, pending boundary hold, and last accepted input receipt. `core/wrist`: honor authority in existing bead route; `wear`: no sensor changes. `feature/liminal`: explicit prohibition on Ground Key during a night.

### F6. Silence Covenant

**Pitch:** An acknowledged experience buys silence; a missing delivery channel buys silence too.

#### Aha

The most valuable response to a nocturnal cue is often not another cue. An unambiguous bookmark may mean “I am here—do not pull me out.” Meanwhile, “wrist only” is not truly silent if a failed watch handoff becomes a speaker alarm. Make the absence of stimulation a durable, intentional state rather than an accident.

#### End-to-end interaction

1. **Eyes-open setup:** Night Contract asks `What may make a sound?` Choices: `Calibrated sound`, `Sound + wrist`, `Strict silent wrist`, `Capture only`. Show conditioning, WBTB wake, return cue, and Ghost outputs separately—do not hide audible exceptions inside “wrist only.”
2. **Strict-silent rule:** WBTB/conditioning sounds are off. If a wrist wake cannot be safely supported, choose Passive or Capture-only; never secretly retain the current audible wake bowl. Initial release may offer strict-silent only for Passive/Capture-only until wrist-wake reliability passes QA.
3. **Budget:** Default proposal is at most 3 Ghost windows, 1 pulse each; users may explicitly retain up to 3 calibrated pulses per window. Maximum 9 Ghost pulses, total Ghost audio ≤30 s, no output after a selected morning cutoff. The contract previews the total, not just per-cue settings.
4. **Eyes-closed shelter:** An accepted bookmark or F3 glyph cancels the current ladder and creates 12 minutes of protected silence. The normal acceptance motif confirms the capture; no extra “shelter” pulse is layered onto it.
5. **Need more quiet:** Reveal → `Quiet until morning` is a normal 56 dp action. It stops future experimental cues, keeps capture active, and confirms H4 after persistence. A second explicit action is required to resume; accidental tap never re-arms.
6. **Memo:** Voice recording suppresses outputs before microphone start and throughout recording, plus the same 12-minute shelter after stop. Permission failure still keeps the bookmark's shelter. External alarms/calls remain outside Zen's control.
7. **Morning:** First capture, then a factual trace: `3 planned; 1 emitted; 1 sheltered; 1 unavailable`. Never “2 missed opportunities.” A quiet night is not a failure.

#### Policy and delivery state machines

`ARMED → ELIGIBLE → CLAIMED → EMITTED | DELIVERY_UNCERTAIN | SKIPPED`.
Orthogonal safety state: `CLEAR | SHELTERED(untilElapsed) | QUIET_UNTIL_END`.

- Pure `NightOutputPolicy` evaluates, in order: night still active → user quiet/shelter → cutoff → route/calibration match → per-night budget → modality availability → sensor gate → current cue freshness. A later rule cannot override an earlier silence decision.
- Shelter skips overlapping cues permanently; it does not defer them into a compressed burst at shelter expiry. A new bookmark extends to `max(existingUntil, now+12 min)`. Repeated inputs cannot extend the night past its selected end.
- In strict-silent mode, a missing/off-wrist/charging/unacknowledged watch means `SKIPPED_UNAVAILABLE`. No phone haptic assumed inaudible on a hard bedside table; no phone sound fallback. If no watch was available at arming, offer Capture-only explicitly.
- When sound fallback is desired in other modes, require an explicit checkbox naming its already calibrated route and ceiling. It never exceeds the saved profile limit. F1 carried sound needs a matching calibration too.
- Phone→watch command: stable `cueId`, practice token, delivery deadline, modality, pulse strength, and protocol version. Watch journals accepted IDs before attempting vibration and returns `ACCEPTED_FOR_DELIVERY`, `DECLINED`, or `UNKNOWN`; no claim that a human felt it.
- Retry a cue command once at 300 ms with the same ID. If no application receipt by 1,000 ms, delivery is uncertain; do not issue a compensating sound in strict mode. Watch rejects cues arriving after the deadline, when charging, or with mismatched token. Duplicate IDs return the stored receipt without repeating the effect.
- A watch crash after acceptance but before vibration is an omission, not permission to replay the pulse. Keep finite cue receipts until the night ends and reject tokens outside the active/recent receipt horizon.
- Do not raise amplitude based on a missing bookmark, imported REM label, stillness, or a supposed “deeper” state. Lack of response is not evidence of insufficient stimulation.
- Health Connect may annotate estimated overlap afterward. It cannot retrospectively prove delivery or interruption and never overrides tonight's explicit limits.

#### Battery, edge cases, accessibility, recovery

- Policy itself adds no sensors; it usually removes output. Reuse one next-boundary alarm; cancel pending output and irrelevant sensing immediately on Quiet-until-end. Maintain capture with no unnecessary audio focus held.
- Persist shelter, spent/claimed budget, delivery receipts, and cutoff before confirming. Process death does not reset the budget, forget silence, or replay claimed outputs. Boot change ends the night as interrupted.
- No absolute wall-clock assumption around DST: store original cutoff instant and chosen zone for review; active within-boot shelter is monotonic. A manual clock shift must not add cues.
- DND: respect OS policy. Never use an alarm channel solely to bypass a deliberate quiet setting. Show `Alarm policies may suppress this` in preparation; there is no reliable API acknowledgement that a vibration was perceived.
- TalkBack has `Bookmark`, `Quiet until morning`, `Resume experimental cues`, and `Explain tonight's outputs` actions. No mandatory hold for choosing more silence; destructive night end remains protected.
- Privacy/sovereignty blockers on the watch turn the strict-silent plan into an offered Capture-only plan, never an unauthorized network route. Phone-only calibrated sound/capture plans are fully supported.

#### Module and schema footprint

- `feature/liminal/domain`: `NightOutputPolicy`, `SilenceContract`, structured skip reasons, receipt state and shelter in `NightRuntime`/codec; cancel rather than globally defer sheltered cues.
- `core/audio`: shared arbiter cancels pending Ghost audio before memo/capture; leave external alarms untouched. `core/scheduling`: cancel/reschedule existing boundary namespace, no second scheduling engine.
- `core/wrist` and `wear`: versioned cue IDs, deadline validation, journaled receipt semantics, and explicit decline reasons; strict transport gate applies before any send.
- `core/database`: `liminal_sessions.output_contract_json TEXT NULL`; event columns `delivery_status TEXT NULL`, `suppression_reason TEXT NULL`, `cue_uuid TEXT NULL`; a unique cue/event identity where appropriate. Legacy “fired” events remain `LEGACY_ATTEMPT`, not retroactively confirmed delivery.
- DataStore: immutable per-night contract, shelter deadline, claimed pulse/audio budget, cue receipts, cutoff; default contract chosen explicitly. `feature/sequences`: only shared arbiter integration, not a new automatic sadhana silence policy.

---

## 6. Screen-by-screen wire specifications

Wireframes show structure, not literal boxes to render. Brackets denote controls, not a mandate for bordered cards. Examples contain illustrative values, not derived facts about this owner.

### 6.1 Sanctum: day / morning sit

```text
┌─────────────────────────────────────────┐
│ Zen                         [Instrument]│  quiet title/menu
│                                         │
│              [ Sit | Tonight ]          │  stable face selector
│                                         │
│ Your practice                           │  Inter, not ALL CAPS
│ Kriya Sadhana                            │  Space Grotesk 28
│                                         │
│  ┃  Prepare                       2 min │
│  ·  Spinal breath             24 breaths│  mixed-unit score
│  ┃  Repeat                       3 rounds│
│  └─ Paravastha                   open   │
│                                         │
│        Short    Daily    Deep           │  3 discrete stops
│                                         │
│             [ Begin ]                   │  64 dp target
│         [Adjust this practice]          │  secondary
│                                         │
│ [Studio]                       [Journal]│  stable doors
└─────────────────────────────────────────┘
```

Hierarchy: `SanctumScaffold → QuietHeader → FaceSelector → PinnedPractice → SequenceScore → DepthStops → PrimaryAction → DoorRow`.

- No redundant Mala card. If a Count stage exists, its bead target is already in the score.
- A blocking exception inserts one plain line immediately above Begin: `Bells cannot be scheduled reliably. [Fix]`; a healthy diagnostic panel is absent.
- First run with no pinned sequence: `Choose a familiar practice` opens existing templates/library; no health questionnaire, streak setup, or automatic starter pranayama instruction.
- Active practice replaces this entire route with direct recovery; a deliberate escape to Studio keeps a single Return action, not a second Start.

### 6.2 Sanctum: pre-sleep Night Amber

```text
┌─────────────────────────────────────────┐
│ Zen                         [Instrument]│  amber on true black
│                                         │
│              [ Sit | Tonight ]          │
│                                         │
│ Tonight                                 │
│ Passive invitations                     │
│                                         │
│ G3 carried from evening practice        │  only if F1 selected
│ One calibrated sound · three windows    │  output contract, not gauges
│ Stop by 06:30                           │
│                                         │
│       [ Hold 1.5 s to arm ]              │
│           [Review tonight]              │
│                                         │
│ [Studio]                       [Journal]│
└─────────────────────────────────────────┘

Review tonight → full-height NightContract
  Protocol       Passive / WBTB / Capture only
  Output         Sound / Sound + wrist / Strict silent / Capture only
  Identity       Tone + calibration match / needs attention
  Return anchor  Preset / Observe quiet, when WBTB
  Capture        Tap / Glyphs / optional Voice
  Cutoff         chosen time + next-day date if needed
  Readiness      exceptions only
```

- A feature that has not shipped is absent, not a disabled teaser. Watch-unavailable choices state why and expose a phone-only equivalent.
- “Calibrated” appears only when fingerprint matches the current route and stream step. A mute/focus exception cannot be hidden in a folded accordion.
- Hold completion persists the night before H3, then goes black. A failure stays in this safe palette with an explicit explanation and no false armed confirmation.

### 6.3 Sequence Studio and Depth/Wave Sculptor

```text
┌─────────────────────────────────────────┐
│ [Back]  Kriya Sadhana             [Undo]│
│ 18 min timed + 24 breaths + open rest   │  truthful summary
│                                         │
│  ║ Preparation           2 min          │
│  ● Spinal breath        24 breaths   >  │
│  ┌ Vishuddhi 10 s                      │
│  │ Nabhi 30 s             ×3        >  │
│  └ Break 5 s                           │
│  ── Paravastha minimum 5 min → open    │
│                                         │
│ [+ Stage]      [Sequence settings]      │
│                                         │
│ Preview depth   Short [Daily] Deep      │
│ [Begin with these values]              │
└─────────────────────────────────────────┘

Stage sheet → WaveSculptor
┌─────────────────────────────────────────┐
│ Spinal breath              [Done][Undo]│
│                                         │
│ 216 Hz       ╭────╮                    │
│             ╱      ╲                   │
│ 144 Hz ────╯        ╰────               │
│        inhale  poise  exhale  rest      │
│          8 s    0 s     8 s    0 s      │
│                                         │
│ [Link inhale/exhale] [Exact values]     │
│ [Hold to hear one cycle]               │
│ [Evolution]      [Arrival, optional]    │
│ Count authority   Manual / Wave        │
└─────────────────────────────────────────┘
```

- `LazyColumn` with stable keys, a single `SequenceScore` axis, ordinary Compose text/control nodes; Canvas does not own editable text.
- `Short/Daily/Deep` preview is separate from editor persistence. Every stage sheet displays `Editing saved practice` versus `Previewing Deep` without relying on color.
- Do not change existing 500 ms autosave or Undo grouping. A preview is ephemeral, stopped on navigation/focus loss. Repeat limits remain 108 rounds and existing 1,000 expanded-item safety cap.
- At ≥600 dp width, stage details can appear alongside the score; on the Pixel portrait layout, use one full-height sheet. Never stack a modal on a modal for wave values.

### 6.4 Eyes-closed sit and Night Veil

```text
BLACK_TOUCH_READY — no rendered outlines/text
┌─────────────────────────────────────────┐
│  OS edge reserve                        │
│   ┌─────────────────────────────────┐   │
│   │                                 │   │
│   │      ONE SHARED BLIND FIELD     │   │
│   │                                 │   │
│   │  Count: tap → bead              │   │
│   │  Night: tap → bookmark          │   │
│   │  Night opt-in: relative glyph   │   │
│   │  Night opt-in: 2 fingers 400 ms  │   │
│   │                                 │   │
│   │  Hold 900 ms → reveal only      │   │
│   └─────────────────────────────────┘   │
│  OS edge reserve                        │
└─────────────────────────────────────────┘

REVEALED — app-owned amber, no white scrim
┌─────────────────────────────────────────┐
│                                         │
│             Paravastha                  │
│           minimum complete              │  no completion score
│             ─────────                   │
│                                         │
│ [Pause]  [Skip: hold 1.5 s]              │  sit only
│ [Quiet until morning]                   │  night only
│ [End: hold 1.5 s]                       │  separate deliberate action
│ [Return to darkness]                    │
└─────────────────────────────────────────┘
```

- Geometry shown above is instructional only; no visible zones render while black. Glyphs are origin-relative, not “tap the north quadrant.”
- `Box → BlackBackground → BlindField` is the only active interactive surface while veiled. Hidden controls leave the semantics tree; named veil actions remain. There is no transparent clickable End button under the black overlay.
- Reveal timeout pauses on contact/focus. Semantic focus must not disappear while an accessibility user is operating controls; accessible mode hides only on explicit Return or safe idle without focus interaction.
- Record state has no app-owned light. Capturing one memo suppresses other gesture recognizers and Ghost playback. If OS privacy indication is unacceptable, use glyph mode rather than claiming an invisible microphone.
- First frame after process restoration is black; rebuilding runtime must not briefly expose the day theme or permission rationale.

### 6.5 First-light capture, Night Trace, and integration

```text
FIRST LIGHT — before imported stages or associations
┌─────────────────────────────────────────┐
│ What remains?                           │
│                                         │
│ [Write a few words]                     │
│ [Keep existing recordings]              │
│                                         │
│ [Save and open the night]       [Later] │
│                         [Daytime light] │  deliberate light release
└─────────────────────────────────────────┘

NIGHT TRACE — after Save / Later / explicit Show evidence
┌─────────────────────────────────────────┐
│ [Back]  Last night             [Details]│
│ Your recall                             │
│ "A doorway, then a return..." [Edit]   │
│                                         │
│   21:30    00:00    03:00    06:30       │
│ Sit    ━━                               │
│ Sleep       _──__   ───__               │  estimated; gaps stay empty
│ Quiet                      [---]        │  F2 evidence bracket
│ Cues         │       ×       ?          │  emitted / skipped / unknown
│ Recall                 ◇  ◇             │  typed self-reports
│                         ↑ cursor        │
│ 04:52 · You marked Vibrations           │
│ [Memo: play] [Add detail] [Change tag]   │
│                                         │
│ [Previous]  [Whole night]  [Next]        │
│ [Compare a question]                    │
└─────────────────────────────────────────┘
```

- No autoplay on opening a memo, chart, or carried tone. Show route/stream before user-requested playback; stop on focus loss.
- Raw recall drafts autosave locally after 500 ms and on explicit Save; only Save confirms durability. Preserve a draft across ordinary death. A keyboard is an OS/user-selected component: recommend a trusted offline keyboard for an end-to-end offline environment; Zen must not invoke cloud dictation or generic network-backed speech recognition.
- Unclassified capture is valid. No required taxonomy/experience report to finish a night. `Later` preserves the draft and avoids a guilt reminder.
- Health Connect action says `Read sleep already on this device`, not `Sync Fitbit`. Show source, read time, and `No stages available` honestly. Read only sleep with the existing framework client; no new HR read permission on the phone for this redesign.
- Comparison defaults to denominators and actual observations. Distinguish `No recollection reported`, `Recall not completed`, and `No bookmark`; they are not interchangeable negative outcomes.

**Deterministic integration rules:**

- Select one user-preferred Health Connect data origin for a night. Deduplicate by origin plus record ID, favor its newest modification, clip to the night's interval, and do not splice competing providers into a falsely continuous sleep trace. Unresolved overlapping stage contradictions render Unknown; a source chooser exposes alternatives.
- `REM overlap = emitted Ghost pulses whose known emission time falls in imported REM / emitted Ghost pulses with known emission time and a known imported stage`. Exclude skipped, uncertain-delivery, and unknown-stage intervals from the denominator and show their counts. Deduplicate pulse IDs. The fraction describes labels at emission, not perception or induction.
- Separately show `Awake label within 3 minutes` only for pulses with a fully covered 3-minute follow-up; overlapping follow-up windows remain event annotations, not independent causal trials. No inferred “did not wake you” from missing labels.
- Comparisons retain the existing ≥5-minute sit and preceding-8-hour pairing rule. Group by night, not by pulse; a night with multiple preceding sits remains one observation. Explicitly completed recall provides the self-report denominator. `UNKNOWN`/`LATER` recall is excluded from experience-rate denominators, with exclusions visible.
- Preserve the existing five-synced-night minimum for an optional median-window suggestion, but show source/sample count, proposed offset versus current offset, and an Undo/Reset. Never apply it to an already armed night or let it bypass a selected cutoff/contract.

### 6.6 Pixel Watch companion flows

The visible surface is `WristActivity` opened by the app/ongoing-activity chip, not a new custom system watch face. Watch-face complications/tiles are optional later entry points, not prerequisites for the interaction.

```text
DAY PREPARATION                 ACTIVE COUNT
      _________                    _________
    /           \                /           \
   | Zen         |              |             |
   | [Prepare]   |  Start sit →  |   BLACK     |
   | [Rehearse]  |              | tap → bead  |  diagram only
    \___________/                \___________/

NIGHT PREPARATION               ACTIVE NIGHT
      _________                    _________
    /           \                /           \
   | Tonight     |              |             |
   | Local link? |   Arm →      |   BLACK     |
   | [Arm]       |              | tap / glyph |
    \___________/                \___________/

INPUT: local pending → phone persists → acceptance haptic
                     ↘ timeout → pending, never a false tick

Hold 900 ms → small amber reveal:
  Count: current stage / accepted count / Return
  Night: saved / pending capture / Quiet / Return
Hold explicit Disarm 1.5 s → stop optional wrist service
```

- Round-safe content inset uses the existing radius-aware layout; no chips at clipped corners. Fonts ≥14 sp, main target ≥48 dp; full face accepts the primary action when active.
- Default information fades after 4 s. No always-on clock, burn-in-drifting amber message, or watch battery ring. Ambient is black and has no “tap guaranteed counted” promise.
- Arming HR and arming capture are different capabilities. A denied HR permission must not disable a supported local tap transport; a prohibited transport disables both regardless of sensor permission.
- Connection loss does not switch a watch tap into a different action. Pending captures remain clearly local; stale Count inputs are discarded rather than replayed into a later stage. First newly received input after waking is interpreted only after a current token/stage handshake.
- On stock Data Layer configurations without an enforceable offline guarantee, show `Companion link unavailable in strict-offline mode`; retain rehearsal/local-only screen, and direct the owner to phone controls. Do not quietly ship cloud-capable transport under a Bluetooth badge.

---

## 7. Data architecture, migration, and capability contracts

### 7.1 Keep the module graph recognizable

```text
app                         intent/light resolver + navigation + capability composition
core/designsystem           surfaces, canvases, semantics, reduced-motion/light policy
core/common                 pure input/time/evidence value types and reducers
core/audio                  synthesis identity + sensory arbitration + haptic rendering
core/scheduling             existing alarm API and bounded wake-lock utilities
core/datastore              immutable active snapshots, receipts, preferences, recall drafts
core/database               history, optional aggregates, migration/exported schemas
core/wrist                  versioned bounded protocol; no feature-to-feature dependencies
feature/sequences           score/editor + arrival + Ground input + bridge candidate
feature/liminal             anchor/capture/contract + night trace + local observations
wear                        companion Activity + permission adapters + optional sensing
```

No `feature:sequences → feature:liminal` dependency. Shared resonance/evidence contracts live in core; the app or injected repository coordinates cross-feature selection. Do not add a generic ML/AI framework, new backend, or subscription architecture.

### 7.2 Room and DataStore ownership

Nominal schema sequence below assumes U1–U4, then F1–F6. If implementation order changes, allocate the next Room version at merge time; do not fork incompatible migrations with the same number.

| Milestone | Room version, nominal | Additive ownership |
|---|---|---|
| U1, U2 | Keep v6 | Privacy/config and UI changes; no history schema needed |
| U3 | v6 → v7 | Nullable unique `practice_token` on `session_log` and `liminal_sessions`; `liminal_sessions.recall_status TEXT NOT NULL DEFAULT 'UNKNOWN'` ready for U4; active receipts stay in versioned DataStore payloads |
| U4 | Keep v7 | Recall draft in non-backed-up DataStore; committed note uses existing night notes; status becomes `COMPLETE` or `LATER` only by explicit action; no counterfeit sleep-stage table |
| F1 | v7 → v8 | Resonance links, immutable night bridge snapshot, calibration fingerprint |
| F2 | v8 → v9 | Anchor observations and provenance |
| F3 | v9 → v10 | Typed event capture, UUIDs, source/edit provenance |
| F4 | v10 → v11 | Optional arrival aggregates; explicit keep consent |
| F5 | v11 → v12 | Ground profile aggregates and per-stage input policy |
| F6 | v12 → v13 | Output contract and structured delivery/suppression evidence |

- Every new FK gets an index. Required strings have explicit safe defaults for migration. JSON includes a schema version and bounded sizes; enums decode unknown values to safe unavailable/legacy behavior.
- No destructive migration fallback. Commit Room schema JSON and test v6→latest plus every adjacent step, retaining old event tags, memo filenames, sequence order, Repeat definitions, and 500 ms editor buffers' persisted results.
- Active DataStore JSON changes are backward-readable; never mark unknown future payloads as a fresh empty session. Offer safe stop/recovery with darkness preserved.
- Finishing runtime→Room must be retryable by stable token. Removing a night cascades its new children; removing a source sit nulls only the provenance FK, not unrelated night history.
- Preserve existing delayed memo-file deletion/Undo semantics. Add bridge/observation cleanup to the same lifecycle. Deleting a memo does not erase its event; deleting all personal records clears drafts, receipt queues, and aggregates too.
- Store local observations as nullable fields; `null` is not `0`. Neither no-HR nor no-Health-Connect is evidence of calmness, wakefulness, or absence of experience.
- No feature stores raw accelerometer/HR arrays by default. Development trace fixtures are synthetic; if the owner explicitly captures a local engineering trace, keep it separate, time-bounded, and never introduce an app export/upload path.

### 7.3 Capability matrix and permission requests

| Capability | API / requirement | Request timing | Degraded mode |
|---|---|---|---|
| Precise night boundary | Existing `AlarmManager.setAlarmClock` abstraction; `canScheduleExactAlarms()` | Preflight, never during a night | Block reliable arming or offer Capture-only; do not claim ordinary delayed work is equivalent |
| Phone haptics | `VibratorManager`, supported primitives/amplitude | No new runtime consent dialog; user preference honored | Visible/semantic feedback; no full-strength feather fallback |
| Motion | `SensorManager` accelerometer, runtime availability/rate check | Explicit F2/F4/F5 setup | Preset timer / manual cadence / ordinary count controls |
| Foreground wrist HR | `HealthServices.getClient(...).measureClient`; type availability | Separate explicit short check | No pulse observation |
| Background wrist HR | `PassiveMonitoringClient` + `PassiveListenerService`; per-version permission | Separate opt-in, only if supported | `UNKNOWN`; phone gate/manual anchor |
| Voice | `MediaRecorder`, `RECORD_AUDIO`, app foreground | Setup when Voice is enabled | Silent Glyphs/plain bookmark; existing local playback remains |
| Local sleep import | Framework `HealthConnectManager`, `HealthPermissions.READ_SLEEP`, `SleepSessionRecord` | Journal, explicitly initiated | Event-only trace; no phantom hypnogram |
| Wrist transport | Same package/signature + qualified local transport policy | Preparation; failed sovereignty gate disables all sends | Full phone operation |

For wrist HR, use `BODY_SENSORS` on supported older OS levels and `android.permission.health.READ_HEART_RATE` on API 36+; background access additionally needs `BODY_SENSORS_BACKGROUND` on API 33–35 or `android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND` on API 36+. Request foreground/background separately where required and test sideload installer restrictions. A started service is not permission to disregard while-in-use restrictions. Inspect the installed Pixel Watch's actual API/capabilities rather than assuming it runs the phone's API 36. [S06, S18]

---

## 8. Implementation roadmap: small, independently shippable milestones

All checkboxes are intentionally unchecked. This plan is not inserted into the approved execution queue merely by being written. When approved, add milestones to `docs/plans/README.md` and create `0004-deviations.md` for implementation discoveries. No automatic commits are authorized by this document-writing task.

**Sequencing:** U1 → U2 → U3 → U4 establishes the instrument. F1–F6 each ship behind their own local opt-in; each depends on that foundation, not on all other flagship features. Inter-feature enhancements activate only when both are present. F6 can be prioritized before the others by allocating migrations in actual merge order.

### U1 — Sovereign light and visual foundation

- [x] **U1.1 Privacy boundary:** audit both merged manifests, disable app backup, exclude all sensitive database/file/preference/device-protected domains from backup and transfer; extend releasecheck assertions. Block non-qualified Data Layer transmissions in one shared adapter, including replies and existing legacy paths.
- [x] **U1.2 Closed light policy:** add `LightPolicy`, durable Night-safe latch, closed night palette, black startup surface, typography/spacing tokens, contrast and raster tests. Preserve existing theme preferences outside protected routes.
- [x] **U1.3 Primitive pilot:** introduce `QuietHeader`, `PrimaryAction`, `InstrumentAxis`, and `NightSafeSheet` on one screen; verify fallback sizes before replacing anything broadly.

**Independent release:** existing four-tab app remains operable, with honest sovereignty and safe light behavior; no new sensor feature required.

**Verification gate:** design-system/app unit and Robolectric tests, merged release manifests, backup-rule fixtures, 200% text, TalkBack, day→night frame capture. On Pixel 9 Pro XL: no app-owned white flash on cold launch/recovery/theme transition; check mic/system exceptions separately. On watch: no blocked-link payload/reply; no white app splash. Full common gates in §9.

### U2 — Sanctum and sequence instrument

- [x] **U2.1 Stable topology:** add Sanctum face resolver, fixed Studio/Journal doors, exception-only readiness; preserve old route redirects and active-practice precedence.
- [x] **U2.2 Sequence Score:** replace primary strip/ring usage with truthful stage geometry and aperture; preserve Repeat logical identity, limits, depth scaling, Start behavior, autosave, and Undo.
- [x] **U2.3 Wave and Floor:** phase-linked Wave Sculptor and accessible numeric alternatives; Floor Finder route/fingerprint presentation without changing validated ladder timing.

**Independent release:** a substantially calmer phone UI over existing practice engines. No automatic physiology or new night protocols.

**Verification gate:** navigation/back-stack tests; route restore at 06:59→07:00; duplicate start prevention; Short/Deep snapshots never mutate saved data; Count/OpenHorizon never show fabricated time. Robolectric/Compose tests for 200% type, accessibility actions and reorder. Pixel: Begin from pinned sit in ≤2 deliberate actions, no unrelated diagnostics; watch existing Count behavior unchanged or honestly unavailable under transport policy.

### U3 — Blind interaction and durable sensory runtime

- [x] **U3.1 Input arbiter:** implement exclusive tap/hold/memo ownership, reveal→release→destructive-hold ordering, named accessible actions, and no hidden focus targets.
- [x] **U3.2 Sensory/durability core:** central priority arbitration, acknowledgement-after-save, stable practice tokens, idempotent Room finalization, receipt high-water marks, no duplicate effect replay on recovery; v7 migration.
- [x] **U3.3 Wrist/platform audit:** v2 transport handshake, unsupported-version refusal, correct short foreground HR/passive separation, permissions and stale-data handling; keep strict-unqualified transport disabled.

**Independent release:** reliable black operation using existing plain tap/memo and existing sequence behavior. UI acceptance feedback no longer competes with the wave. F3 taxonomy and F6 extended shelter are not required.

**Verification gate:** thousands of generated pointer/cancel/key traces; process kill at each persistence/effect boundary; duplicate alarms/messages and watch acknowledgements; same-boot restore, reboot interruption, force-stop disclosure. Pixel: eyes-closed Count and 1.5 s holds with sealed ears in the actual intended posture; zero false End. Watch: ambient wake is not a bead, haptic support and denied-HR paths verified. No claim of physiological REM accuracy is needed to pass.

### U4 — Recall-first Journal and uncertainty canvas

- [ ] **U4.1 Recall first:** black/night-safe finish, local draft capture, Save/Later, deliberate daylight release; no chart before raw recall unless explicitly requested.
- [ ] **U4.2 Night Trace:** aligned practice/sleep/output/recall tracks and equivalent event list; gaps/Unknown separate from Light; accessible cursor navigation.
- [ ] **U4.3 Comparison questions:** denominators, missing recall and provider provenance, protocol filters, no causal/ranked claims; retain existing REM tuning as an explicitly reviewed recommendation, never automatic arming changes.

**Independent release:** better integration of already collected data, including phone-only nights. No new continuous recording or cloud dependency.

**Verification gate:** fixture timelines with no Health Connect, late provider import, overlapping providers, missing stages, DST, cross-midnight, denied/revoked access, empty notes, voice-file Undo. On Pixel: capture before analysis with one primary action; no autoplay; app death preserves saved draft. On watch: locally pending captures are distinguished from phone-saved records.

The engineering for U4.1–U4.3 is on the U4 branch. These boxes stay open until the physical pass in [`0004-deviations.md`](0004-deviations.md#u4--recall-first-journal-and-uncertainty-canvas) is recorded. Room stays at v7.

### F1 — Ship Resonance Carry

- [x] Descriptor + deterministic strike-free assets and matched floor fingerprint.
- [x] Completed-sit offer, explicit selection, immutable night snapshot and v8 migration.
- [x] Trace provenance, deletion semantics, invalid-calibration refusal.

Implementation details and pending physical checks are in [F1 engineering notes](0004-deviations.md#f1--resonance-carry).

**Gate:** synth endpoint/normalization tests; snapshot/hash determinism; calibration does not cross routes/sounds; no extra output count; source deletion and process death tests. Physical Pixel listening at approved levels: no transient strike/click or unexpected gain; F1 works with watch and Health Connect absent. Handoff alone never arms a night.

### F2 — Ship Threshold Bracket, not a sleep detector

- [x] Pure observation reducer, deterministic deadline/budget, existing-preset compatibility and v9 migration.
- [x] Bounded phone quiet sensing, optional explicit touch witness, optional supported passive wrist evidence.
- [x] Honest bracket rendering and uncertainty/fallback paths.

**Gate:** synthetic quiet/movement/partner/no-sample/clock-reset traces; stale passive batches never qualify; spent budget survives kills; old alarms cannot survive re-anchor. On Pixel/Watch: run coached quiet-wake, intentional release, motion, phone-on-nightstand, charging/off-wrist, and naturally sparse-HR sessions. Those tests verify behavior, not sleep accuracy. Without independent sleep validation, labels remain quiet evidence; if users cannot understand that distinction, keep the experimental switch unavailable.

### F3 — Ship Silent Glyphs

- [x] Five opt-in gestures + rehearsal + event-level original/current tag; v10 migration.
- [x] Phone/watch receipt/retry handling and no ghost tap after memo/reveal.
- [x] Morning correction and accessible non-gesture equivalents.

**Gate:** all timing/displacement boundary pairs, 220/300/550/900/400 ms conflicts, third pointer/cancel, wrong stage, stale token, duplicate send and delayed receipt. Pixel/watch blind rehearsal: ≥95% intended-label accuracy over 100 randomized trials for the owner, zero accidental End, and accepted ambiguous events never assigned a guessed label. Failing a gesture disables that optional glyph set, not plain bookmarking. Test in a shared-room silence configuration; no audio acknowledgement.

### F4 — Ship Somatic Arrival

- [x] Bounded local estimator plus equally capable manual five-tap entry.
- [x] Confidence refusal, separate zero-hold prelude and immutable saved practice.
- [x] Optional retained aggregates with consent and v11 migration.

**Gate:** synthetic frequency/motion/gap/low-SNR tests; no estimate on rigid stationary surfaces; no automatic holds/lengthening; no raw sensor data stored. Physical Pixel tests in comfortable awake placements, phone case variants, and deliberate hand motion; watch short foreground sample and permission denial. Preliminary cycle estimates must agree with manually marked cycles within 10% on ≥90% of accepted trials, with refusal rate reported. This validates an interaction estimate, not a clinical respiration claim; otherwise ship manual Arrival only.

### F5 — Ship Ground Key only if physical coupling earns it

- [x] Calibration/rejection prototype before editor integration; keep initially developer-only.
- [x] Stage-specific authority, safe-boundary holds, vibration/audio masking, persisted budget and v12 migration.
- [x] Accessible fallback and actual-posture rehearsal.

**Gate:** 100 deliberate pairs per supported case/surface, ≥98 accepted, zero extra beads; two hours of non-command movement/sound/vibration fixtures with zero false accepted input. Record that this is an acceptance sample, not a population false-positive guarantee. Repeat boundary pause/resume emits each boundary once. Feedback must also be perceptible in the owner's actual mudra without looking; if sensing works but confirmation does not, the configuration fails. No harder movement to make tests pass. Power and full-duplex interference gates must pass; otherwise do not ship Ground Key.

### F6 — Ship Silence Covenant

- [x] Explicit all-output contract including wake/conditioning; versioned budget/shelter/receipt reducer.
- [ ] Strict-silent fail-closed delivery and Quiet-until-morning; v13 migration.
- [x] Factual attempted/emitted/uncertain/skipped trace and claim-before-effect recovery.

The [phone implementation](0004-deviations.md#f6--silence-covenant) includes Quiet until morning and Room v13. Both wrist choices remain unavailable pending transport approval and hardware trials.

**Gate:** state-space tests for nine-pulse ceiling, total duration, cutoff, repeated shelter, recording, source changes, DND, mute, receipt loss, watch charging, and death on each send/ack boundary. Physical shared-room test: disconnect/watch power-off at each pulse; strict-silent never produces phone sound or substitutes a phone buzz. Silence survives phone/watch restart; no deferred cue burst. If wrist release is still blocked, ship phone sound budgets/capture shelter and Capture-only; keep wrist options unavailable.

---

## 9. Verification, performance budgets, and acceptance evidence

### 9.1 Common engineering gates

Run narrow tests first, then the repository's existing complete gate. These commands are implementation instructions; **they were not run for this documentation-only change**. Do not run a repo-wide formatter over someone else's uncommitted implementation during design work.

```bash
./gradlew :core:designsystem:testDebugUnitTest :app:testDebugUnitTest
./gradlew :feature:sequences:testDebugUnitTest :feature:liminal:testDebugUnitTest
./gradlew :core:database:testDebugUnitTest :core:datastore:testDebugUnitTest
./gradlew :core:audio:testDebugUnitTest :core:wrist:testDebugUnitTest :wear:testDebugUnitTest
./gradlew spotlessApply testDebugUnitTest lintDebug
./gradlew :app:assembleRelease :wear:assembleRelease
python3 tools/releasecheck/check_release.py
```

- Extend existing JUnit 4, Robolectric, Compose, Room migration, and fake-controller patterns; do not introduce a second testing framework. Use instrumentation when OS/hardware behavior cannot be represented by Robolectric.
- Add contract tests alongside existing `SessionTimelineTest`, `LiminalTimelineTest`, `NightTouchTrackerTest`, `FocusChangeTest`, `WristProtocolTest`, `ZenMigrationsTest`, `SessionScreenAccessibilityTest`, and `WristScreenTest` suites.
- Compose semantic tests verify action names, focus order, state descriptions, empty/disabled states, minimum targets, accessible confirm/cancel paths, and removal of under-veil controls. Where supported, run accessibility checks in the device test harness; TalkBack/Switch Access manual QA is still mandatory.
- Raster checks verify every app-owned Night-safe frame has `B == 0`, `G <= 90`; fully black frames have all RGB channels zero. Account for composited alpha, text anti-aliasing, selected state, cursor, focus, snackbars, and transition frames—not just token constants.
- Contrast checks apply ≥4.5:1 for normal text and ≥3:1 for large text/essential graphical controls where appropriate. Decorative night hairlines may be dim only when information is also communicated accessibly. Never claim that setting screen brightness to 1% preserves legibility for everyone.
- Accessibility, raw recognizers, and waveform tests are deterministic; subjective perceptibility and light spill require physical QA, not a green unit-test result.

### 9.2 Performance budgets to measure, not assume

| Area | Initial acceptance budget | Measurement / response if exceeded |
|---|---|---|
| Black veil rendering | No periodic visual frame invalidation while idle | Perfetto/frame tracing; remove clocks, infinite animations, and hidden Canvas loops |
| Visible Studio input | p95 main-thread frame work within 16.7 ms at 60 Hz | Profile release build; keep editing independent of synthesis/sensor work |
| Phone capture feedback | p95 durable-save→haptic-start ≤100 ms under normal storage | Instrument monotonic timestamps; never replace durable save with optimistic success |
| Pointer decision | Glyph commits by release; no wait for a 900 ms reveal timeout | Pure reducer traces + device timing; measure separately from network/save delay |
| Night idle CPU | No new continuous polling or permanently held wake lock | `dumpsys power`, alarm, sensorservice, batterystats; exception only for bounded declared sampling |
| F2 extra phone sensing | ≤360 s/night, two bounded blocks | Persisted counters and watchdog; unknown fallback if budget exhausted |
| F4 sensing | ≤90 s phone / ≤60 s watch per explicit observation | Lifecycle tests and battery traces; stop on cancellation |
| F5 sensing | ≤60 min per explicitly armed sit, including ≤5 min pause-resume listening | Per-session budget, foreground QA; no automatic reset on death |
| Incremental phone overnight drain | Target ≤5 battery percentage points over 8 h above a matched baseline in the same display mode | At least three unplugged matched night pairs; record OS/build/brightness/radios/temperature; gate features rather than promise a universal number |
| Incremental watch overnight drain | Target ≤8 battery percentage points over 8 h above matching normal watch use | Target Pixel Watch 1st Gen battery health documented; passive-only sensing; failures disable optional wrist sensing |
| Cold alarm response | Preserve existing target ±1 s, never intentionally replay >3 s stale audio | Release APK on unplugged Pixel, real Doze and ordinary process kill; trace output, not just receiver time |

Percent-point budgets include display overhead when touch-ready is selected; never compare a touch-ready experiment with a display-off baseline and call the difference free. Do not claim 1 Hz or “zero power” from a black screenshot. Bench power measurement may supplement battery statistics.

### 9.3 Physical QA matrix

Every milestone records device model, OS/API, build fingerprint, app commit, calibration route, permissions, and whether the radios were WAN-isolated. Keep the log local under the plan's eventual deviations/QA record.

| Scenario | Pixel 9 Pro XL acceptance | Pixel Watch 1st Gen acceptance |
|---|---|---|
| Dark-adapted start | No app-owned non-night frame; black active route restored directly | Black launch/ambient; no compass/white splash leak |
| Eyes closed, ears sealed | Boundary swell distinguishable from bead/hold in actual placement; no requirement to inspect a timer | Contextual motifs recognizable at personally calibrated strength |
| Input conflict | Tap never becomes End; memo never adds stray bead/glyph; reveal cannot chain into End | Ambient wake not counted; pending input not falsely acknowledged |
| Permission revoke | Audio/mic/sensors/HC degrade independently with no nocturnal prompt | Denied/off-wrist HR becomes Unknown; capture not misrepresented as sensor-ready |
| Route/volume changes | Speaker→earbud/stream-step change invalidates acoustic match; no surprise playback | Strict-silent never falls back to phone sound |
| Audio interruption | Calls/assistant/external media suppress or pause according to existing policy; no catch-up burst | User vibration/Bedtime/DND policy respected; acceptance not equated with perception |
| Ordinary process death | Saved input, silence budget and timing restore; final history not duplicated | Receipt/dedup survives restart; expired pending bead discarded |
| Reboot / force-stop | Reboot logged interrupted; force-stop limitation disclosed, not a broken promise | No stale-token replay into a newly started night |
| Sleep / battery | Unplugged Doze test with actual alarms and bounded sample windows | No all-night rapid `MeasureClient` registration; real passive batch sparsity tested |
| Sovereignty | Merged manifest has no Internet; backups/transfer exclude records; blocked transport sends nothing | No remote-node payloads; no device data leaves via an unqualified Data Layer path |
| No optional hardware | Complete sit, night setup, bookmarks, notes, and Journal | Phone never waits indefinitely for watch or provider |
| Accessibility | 200% fonts; TalkBack and Switch Access complete Start/Count/Quiet/End/Recall without hidden gestures | Round-screen focusable actions fit; no center-only tiny controls |
| Morning interpretation | Raw recall survives; Unknown not drawn as Light; rates show denominators | Delayed local capture clearly marked, not falsely precise |

### 9.4 Failure states worth designing as carefully as success

- **Nothing running:** watch does not vibrate as if a bead landed; offers preparation on reveal.
- **Something running elsewhere:** return to the existing practice; never replace it with a new Start.
- **No useful sensor evidence:** run the selected fallback; no apology dashboard or manufactured certainty.
- **Storage full:** suppress cue when the user asks for quiet, report capture unsaved, retain bounded in-memory draft where possible, and never claim durability.
- **Unknown output after a crash:** mark uncertain and do not replay; a conservative omission is preferable to an unexplained night stimulus.
- **No recall:** valid completed workflow. No badge, disappointment copy, outcome target, or reminder campaign.
- **Exploration feels disruptive:** one action turns the plan into Capture-only/Quiet-until-morning. Zen never encourages sacrificing more sleep to improve its results.

---

## 10. Primary-source ledger and engineering limits

Platform references checked on **2026-12-13**. Re-check against the installed OS and pinned SDK during implementation; this proposal does not require dependency upgrades. URLs are included as source identifiers for offline engineering handoff, not as runtime dependencies.

| ID | Primary source | What it establishes for this plan |
|---|---|---|
| S01 | Android Developers, Overview of Data Layer API — `https://developer.android.com/training/wearables/data/overview` | Data Layer may route via Bluetooth or Google-hosted network nodes; a blanket Bluetooth-only claim is not justified |
| S02 | Google Play services, `MessageClient` reference — `https://developers.google.com/android/reference/com/google/android/gms/wearable/MessageClient` | Send success is queued delivery to a connected node, not durable acceptance or user perception |
| S03 | Android Developers, Auto Backup — `https://developer.android.com/identity/data/autobackup` | App data can be backed up by the system; explicit exclusion/disable policy is needed |
| S04 | Android Developers, Health Services on Wear OS — `https://developer.android.com/health-and-fitness/health-services` | MeasureClient is for short-lived active experiences, not background capture; clients have different intended lifecycles |
| S05 | Android Developers, Monitor data in the background — `https://developer.android.com/health-and-fitness/health-services/monitor-background` | Passive client/service capability checks and batched background delivery |
| S06 | Android Developers, Declare appropriate permissions; background body sensors — `https://developer.android.com/health-and-fitness/health-services/permissions`; `https://developer.android.com/health-and-fitness/health-services/background-body-sensors` | Foreground/background HR access and version-specific permission requirements; background grants are not automatic |
| S07 | Android Developers, Android haptics API reference — `https://developer.android.com/develop/ui/views/haptics/haptics-apis` | Haptic capability checks and supported effect APIs |
| S08 | Android Developers, Create custom haptic effects — `https://developer.android.com/develop/ui/views/haptics/custom-haptic-effects` | Compositions, primitive availability, waveform/amplitude limitations and fallbacks |
| S09 | Android Developers, Frame rate — `https://developer.android.com/media/optimize/performance/frame-rate` | App frame-rate intent does not guarantee a particular hardware refresh choice |
| S10 | Android Developers, Android 12 behavior changes for all apps — `https://developer.android.com/about/versions/12/behavior-changes-all` | System splash and microphone/camera indicators are platform behavior, not app-owned night pixels |
| S11 | Android Developers, Compose semantics — `https://developer.android.com/develop/ui/compose/accessibility/semantics` | Named roles/state/actions and semantic representations for custom controls |
| S12 | Android API reference, `AudioDeviceCallback` — `https://developer.android.com/reference/android/media/AudioDeviceCallback` | Detect device additions/removals; actual selected playback route must also be checked, not inferred from availability alone |
| S13 | Android Developers, Manage audio focus — `https://developer.android.com/media/optimize/audio-focus` | Focus loss behavior and foreground eligibility restrictions on newer Android targets |
| S14 | Android Developers, Sensors Overview — `https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview`; AOSP, Sensor batching — `https://source.android.com/docs/core/interaction/sensors/batching` | Sensor capability/rate/lifecycle and wakeup versus non-wakeup delivery constraints |
| S15 | Android framework reference, `SleepSessionRecord` — `https://developer.android.com/reference/android/health/connect/datatypes/SleepSessionRecord`; Health Connect sleep guide — `https://developer.android.com/health-and-fitness/health-connect/features/sleep-sessions` | Local record/stage representation; stage gaps and absent stage detail must remain distinguishable |
| S16 | Marino et al., *Measuring Sleep: Accuracy, Sensitivity, and Specificity of Wrist Actigraphy Compared to Polysomnography*, Sleep 36(11), 2013, DOI 10.5665/sleep.3142 — `https://pmc.ncbi.nlm.nih.gov/articles/PMC3792393/`; consulted CDC-hosted full-text copy at `https://stacks.cdc.gov/view/cdc/200400/cdc_200400_DS1.pdf` | Original validation research identifies wake/sleep specificity limitations; it does not validate Zen's proposed classifier |
| S17 | Android Developers, Schedule alarms — `https://developer.android.com/develop/background-work/services/alarms` | Exact-alarm capability, scheduling restrictions, and distinction from inexact background work |
| S18 | Android Developers, Foreground service types — `https://developer.android.com/develop/background-work/services/fgs/service-types` | Type-specific permissions and while-in-use restrictions; an FGS label is not unrestricted access to sensors/microphone |

### Decisions explicitly rejected

- A prettier four-tab cockpit with the same cognitive load.
- A decorative circadian dial that replaces discoverable navigation with an invisible spatial puzzle.
- Exact sleep-onset, REM, HRV, or samadhi claims from the available heuristics.
- Silent modes that ring when a watch fails, or “offline” modes that accept cloud transport because the app lacks Internet permission.
- Automatic breath retention, automatic deeper practice, or increased nocturnal stimulation based on inferred spiritual/physiological readiness.
- All-night microphone analysis, cloud speech recognition, online generative insights, or exported intimate telemetry.
- A physiology score, streak, successful-exit badge, rank, or “better than last night” message.
- A flagship feature whose weak physical feasibility is hidden behind an attractive animation.

**The final instrument should look almost unfinished when it is doing its most important work: a black surface, a trustworthy gesture, a precise invitation—and permission for nothing else to happen.**
