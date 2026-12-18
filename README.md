# Zen

A personal, strictly offline Android 14+ (`minSdk = 34`) instrument for **initiated Kriya Yoga sadhana**, **meditation**, and **liminal Out-of-Body Experience (OBE) / REM sleep exploration**. Tuned for the **Google Pixel 9 Pro XL** (`1 Hz` LTPO OLED zero-photon veil, linear haptic primitives, bedside dB calibration), **Fitbit (`Health Connect`)**, and **Pixel Watch 1st Gen**, and sideloaded directly (`dev.zen.app`).

## Status

**All 16 foundation milestones built** (`M0`–`M6`, `L1`–`L4`, `K1`–`K5`), plus `R1` (**Repeat** stages) and **`v2` Redesign Milestones `U1`–`U3`**. Plan [`0006`](docs/plans/0006-zen-redesign.md) adds one delivery ledger, the vertical night stave, post-bell afterglow, the face-down shield, cadence drift, fit-rounds, the mala whisper, a late-REM single chime, harmonic lock, bed-turn and room-floor checks, dream-fragment tables, and a sealed `.zencapsule`. Hardware checks remain open ([deviations](docs/plans/0006-deviations.md)).

To keep building with an AI coding agent, start at **[`docs/plans/README.md`](docs/plans/README.md)** (*"Implement the next unchecked milestone in `docs/plans/README.md`"*):

1. **[`docs/plans/0001-meditation-interval-timer.md`](docs/plans/0001-meditation-interval-timer.md)** (`M0`–`M6`, `P0`, **done**): Multi-module foundation, shared exact-alarm & synthesized-audio cores, and **Kriya & Meditation Sequences**.
2. **[`docs/plans/0002-liminal-obe-rem.md`](docs/plans/0002-liminal-obe-rem.md)** (`L1`–`L4`, `P1`–`P2`, **done**): **Liminal OBE & REM Lab**.
3. **[`docs/plans/0003-kriya-pacer-and-mastery.md`](docs/plans/0003-kriya-pacer-and-mastery.md)** (`K1`–`K5`, `P2`–`P3`, **done**): Pranic Wave pacer, Sadhana Depth Dial, dark-screen voice recall, Sadhana ↔ OBE correlation with an optional `Health Connect` REM overlay, and an optional Pixel Watch companion.
4. **[`docs/plans/0004-the-disappearing-instrument.md`](docs/plans/0004-the-disappearing-instrument.md)** (`U1`–`U3` **done**; `U4` engineered and awaiting physical QA and review; `F1`–`F6` queued on `v2`): Sovereign privacy/backup boundary, closed `LightPolicy` & Night-safe latch, circadian Sanctum & Sequence Score redesign, pure blind-input & durable Room v7 runtime, recall-first journal, and six flagship capabilities.

Implementation differences from each plan are logged in `docs/plans/000N-deviations.md`.

**Review fixes:** all four batches of the [2026-12-01 full codebase review](docs/reviews/2026-12-01-full-codebase-review-recommendations.md) are done in code: 1 (correctness and data safety), 2 (overnight and eyes-closed reliability), 3 (UX, calibration, discoverability, accessibility and release verification) and 4 (the follow-ups deferred from the first three). Each finished item there names its commit. Batches 3 and 4 have been checked by unit, Robolectric and release-build tests only, not yet on the phone or the watch.

**On-device QA** (plan 0001 §10, Pixel 9 Pro XL): exact bells with the screen off and after the app's process is killed, blind Count taps and Volume-Down, the horizon whisper, the 1.5 s Skip/End holds and the black veil all passed. The *Jyoti-Safe* swell and a dark-room look at Night Amber are still to be checked by hand. Results are in [`docs/adr/0001-session-timing.md`](docs/adr/0001-session-timing.md).

## Features

Everything works offline. The app has no `INTERNET` permission.

### Sanctum, Blind Input & Durable Runtime (`U1`–`U3`)
- **Blind-surface arbiter & durable sensory runtime (`U3`):** Exclusive `BlindInputReducer` pointer/key/focus arbiter (`220 ms` / `< 12 dp` tap vs. `900 ms` single-finger reveal hold vs. `400 ms` two-finger memo hold on `NIGHT_ACTIVE`, `4 s` reveal auto-hide frozen on touch or accessibility focus, and release-before-destructive-hold gating), central `SensoryArbiter` haptic/audio serialization, ack-after-save `PracticeInput` receipts with monotonic `claimedOutputSeq` replay protection, idempotent Room `v7` (`MIGRATION_6_7`) finalization keyed by `practice_token`, and Wear OS v2 handshake / `60 s` foreground HR cap / `350 ms` ambient wake guard / feather-haptic capability checks.
- **Stable Sanctum topology (`U2`):** Retires the 4-tab cockpit in favor of one Sanctum (`Sit | Tonight` `56 dp` selector supporting tap and gated horizontal swipe) with fixed `Studio` (Sequence library, Editor, Wave Sculptor, Acoustic Profiles → Floor Finder) and `Journal` (Sit history, Night history, Sleep & correlations) doors and a quiet top-right *Instrument* menu. A deterministic `SanctumFaceResolver` follows `activeRuntime > explicitRoute > unexpiredManualFace > userScheduleSuggestion > lastFace` with an editable circadian night window (default `21:00–07:00`) and never rearranges an open screen on clock ticks. Only actionable blocking/degraded exceptions appear above `Begin` or `Hold 1.5 s to arm`; healthy diagnostics stay in Instrument.
- **Truthful Sequence Score & Session Aperture (`U2`):** Replaces false-equivalence duration strips and concentric timer rings with a vertical left-aligned `SequenceScore` (distinct Timed, Count, OpenHorizon, and Repeat geometries plus truthful mixed-unit summaries like `9 min timed + 24 breaths + open rest`), non-destructive `Short · Daily · Deep` previews in Sanctum and the editor, and a stage-honest `SessionAperture` driven by monotonic `PranicWaveMath` phase tracking (with no unrelated 4-second decorative glow).
- **Phase-linked Wave Sculptor & Floor Finder (`U2`):** Single-cycle `144–216 Hz` synthesis-pitch canvas with four movable `48 dp` boundaries, inhale/exhale ratio linking, press-and-hold (plus accessible Start/Stop) one-cycle preview with `120 ms` fade-out, and an Evolution cap ghost trace. Floor Finder preserves the validated `3 s` / `-54..-6 dBFS` / `2.8 s` / `700 ms` ladder while binding calibrations to live audio route (`AudioDeviceCallback`), stream step, tone, and placement, with an optional second-pass audibility bracket that retains the quieter floor on `> 6 dB` divergence.
- **Appearance & closed `LightPolicy` (`U1`):** Calm Dark, Night Amber, System or Dynamic theme outside protected nocturnal routes. *Auto Night Amber* switches to the closed Night-safe palette (`#E05A00` / `#C85A00` / `#6E3200` on `#000000`, strictly `B = 0`, `G <= 90`, `>= 4.5:1` text contrast) from 21:00 to 07:00 via a `120 ms` fade-to-black and `180 ms` reveal; toggling Night Amber from the top bar during the day keeps *Auto Night Amber* intact and restores your prior theme when turned back off. Active Liminal nights and the manual Night-safe latch hold Night-safe light across `07:00`, restarts, and night completion until **Use daytime light** is chosen.
- **Recall-first journal (`U4`, not closed):** A finished night opens on words and kept recordings. Save commits the note and marks the recall complete. Later keeps the draft and does not replace the committed note. Use daytime light releases the Night-safe latch and does not change the theme. The chart stays hidden until Save, Later, or Show evidence. Unknown sleep is outlined, not drawn as Light. Comparison questions show denominators and do not retune an armed night. Drafts live in the non-backed-up `recall_drafts` file. Room stays at v7.
- **Privacy & backup sovereignty (`U1`):** No network permissions in `:app` or `:wear`, `android:allowBackup="false"`, and all nine storage domains (`root`, `database`, `file`, `sharedpref`, `external`, `device_*`) excluded from cloud backup and device-to-device transfer. Settings (`QuietHeader`, `PrimaryAction`, `InstrumentAxis`, and `NightSafeSheet` pilot) explains how to review or delete any backups created by older versions in Android system backup / Google Drive.
- **Session screen:** optional *Keep Screen On*, and a *Zero-Photon Veil* that fades the session screen to true OLED black after a delay you choose (offered only while the veil is on). Both are for sits: a Liminal night always keeps its black screen on. It never falls while a finger is on the screen, such as during a hold on *Skip* or *End*. While it is down, TalkBack finds only the veil (a tap counts a breath or wakes the screen, a long press shows the controls), not the hidden controls under it.
- **Audio & Haptics** (for Sequences; a Liminal night uses its acoustic profile's own stream and level): bell volume from 1 % to 100 % (perceptual), Alarm or Media output, and *Vibrate with Bell*. When that stream is muted, Settings, the sequence list, the editor and the Start sheet warn that bells will be silent, and while the warning shows the volume keys raise that stream; a running sit shows it as a dim line under its title.
- **Pixel Watch:** a Settings section says what the optional watch does in a sit and in a night, and leads to tonight's plan, where it is set up.
- **Background reliability:** one panel checks exact alarms, unrestricted battery use and the session notification, each with a *Fix* button. Optionally, a gentle notification when a sit completes.

### Kriya & Meditation Sequences (`M2`–`M6`, `K1`–`K2`, `R1`)
- **Four stage types:**
  - **Timed:** 5 s to 4 h.
  - **Count:** the *Zero-Look Mala*. It advances on the Nth breath, counted by a tap anywhere on the black screen or a Volume Down press. A refractory guard blocks double taps, and an optional milestone tick sounds every N breaths.
  - **OpenHorizon:** *Paravastha*. A whisper bell sounds after a minimum time, then the stage counts up until you bow out.
  - **Repeat (`R1`):** a block of short timed steps played for 1–108 rounds, with an optional break between rounds (none after the last). For example: *Vishuddhi* 10 s, *Nabhi* 30 s, 5 s break, × 3. Each step has its own name and length (1 s to 1 h, up to 8 steps), set with quick chips or a stepper that moves by 1 s under 10 s and by larger steps as lengths grow; breaks have quick chips too, and the step bell can be previewed. A chosen *bell at each change* marks every step and break; the stage's own bell rings once after the last round. The session shows *Vishuddhi 2/3*, *Nabhi 2/3* and *Break*. Repeat blocks play as saved at every Sadhana Depth. A sit plays at most 1,000 steps, breaks and stages in all; the editor stops a Repeat block from growing past that and says so, and a sequence saved over it earlier will not start until a Repeat block is shortened.
- **Templates:** *Kriya Sadhana*, *Quick Calm*, *Classic Sit* and *Body Scan*. Sequences can be duplicated, renamed and deleted (with Undo). While a sit runs, the list shows a banner that leads back to it.
- **Editor:**
  - Drag-to-reorder stages, with the duration shown as a stage strip.
  - Per-stage bells: sound, 1–3 strikes, vibration and the *Jyoti-safe* haptic swell (felt with the ears sealed).
  - Prep countdown, optional start bell, final bell, and a live preview of each bell. The last stage's bell chip is the final bell, whatever the stage's kind (a closing *Paravastha* included), since that is the bell that rings when it ends.
  - Autosaves 500 ms after each edit.
  - **Undo** in the top bar and in the stage sheet; a burst of typing or stepping one field, or a whole drag, undoes as one step. The stage sheet's Undo only undoes that stage.
- **Synthesized bells:** soft and bright singing bowls, temple gong, wood chime, tingsha, and four tuned *ladder bowls* (C3 · E♭3 · G3 · B♭3). All are generated offline by `tools/bellsynth/bellsynth.py`, released as CC0 and loudness-matched.
- **Ascending stage bowls (`K2`):** an optional per-sequence switch. Each stage opens one bowl higher (C → E♭ → G → B♭, then holding at B♭), so you know which stage began by pitch alone. Strikes and haptics stay as configured.
- **Sadhana Depth Dial (`K2`):** pick `Short · Daily · Deep` on the Start sheet. Nothing saved is changed.
  - **Short** shortens stages of 3 min or more and the Paravastha minimum to 0.65× (to the nearest 30 s, never below 1 min). It also cuts breath counts of 12 or more to half, at least 12.
  - **Deep** lengthens the same stages 1.5× and doubles the counts.
  - Each Count stage can set its own Short and Deep targets in the editor.
  - The ▶ on a card is the one-tap *Daily* start. The tune button and the editor's Start open the sheet, which previews every stage that changes.
  - *Repeat* on the summary keeps the depth.
- **Organic Pranic Wave pacer (`K1`):** an optional spinal-breath guide for Timed and Count stages.
  - The sound is a warm tone with its fifth, synthesized live: it glides 144 → 216 Hz on the inhale and back on the exhale, with silent holds at the crown and the base.
  - The breath lengthens a little every 6 cycles, up to a cap.
  - Presets are *Gentle*, *Kriya* and *Deep*. It can play as tone, vibration or both.
  - On Count stages, *Count beads from the wave* counts one breath per completed wave cycle, so your hands can stay in mudra.
  - A call or voice assistant silences the tone until it ends. If another app starts playing, the tone stays off until the next stage or *Resume*. Vibration keeps pacing.
  - A vibrating wave that starts with a bell waits until the bell's *Jyoti-safe* swell and strike pulses have played, then joins the breath already under way, so the two never cut each other off.
- **Eyes-closed session:**
  - The screen is immersive and `#000000`. *Skip stage* and *End* use a 1.5 s press-and-hold instead of a confirmation dialog. System Back and edge swipes do nothing while a sit runs.
  - A silent notification has Pause and End.
  - Bells are driven by exact alarms, so they ring on time with the screen off, through Doze and after the app is killed. A sit survives process death, and a reboot ends it as *interrupted*.
- **Summary & History:** time meditated, breaths counted, stages completed and skipped, and a history of every sit. Swipe a sit left (or long-press it, or use the TalkBack *Delete* action) to delete it; *Undo* in the snackbar brings it back.
- **Accessibility:** TalkBack labels and state descriptions throughout, layouts that hold up at 200 % font size, and large touch targets.

### Liminal OBE & REM Lab (`L1`–`L4`, `K3`–`K5`)
- **Acoustic profiles & whisper-floor calibration:** lie where the phone will sleep, and tap the moment you first hear tones rising from −54 dB. Ghost Chimes then play just above that floor. Deleting a profile asks first. You get a warning if the system volume step has changed since calibration. On the profile and calibration screens the volume keys move the profile's own stream (Alarm or Media), and the step shown follows them as you press. Before a night starts, the setup screen warns if that stream is off (the chimes would be silent) or not at its calibrated step, and its volume keys move that stream too.
- **Totems:** *Theta shimmer*, *Crystal drop* and *Distant bowl*. They have no strike: each swells in and fades out on its own, so you never move to dismiss it.
- **Two night protocols:**
  - **Passive TLR:** whisper-level Ghost Chimes in the late-REM window, 4 h 45 to 6 h 45 after lights-out.
  - **WBTB + CANWILD:** a soft wake bowl at 5 h and 8 minutes awake at Kutastha. Ghost Chimes follow 20, 35 and 50 minutes after you nod off.
- **Bedtime conditioning:** three minutes of totems at an audible level, pairing the sound with "am I dreaming?".
- **Night screen:** `#000000` with 590 nm amber. One blind tap anywhere bookmarks a phenomenon and cancels the rest of that chime's escalation (taps, on the phone or the watch, are ignored during the 3-minute bedtime conditioning). *End night* uses a 1.5 s hold, and system Back does nothing until the night is over.
- **2-finger voice recall** (opt-in on the night setup screen, asks for the microphone only then): hold two fingers on the dark night screen for 0.4 s. A soft double pulse means it is bookmarking and listening. Speak, then lift your fingers; one soft tick means the memo was kept. (A single tick straight after the hold means the bookmark was kept but the microphone could not start.) Ghost Chimes stay silent while you record. Memos stop by themselves at 3 minutes, when the night ends, or when you leave the night screen, never change the screen's light, and stay in the app's private storage (not backed up, never sent anywhere).
- **Mattress stillness gate:** for phones next to the pillow or on the mattress. The accelerometer is sampled at low power for 6 minutes before each window, and a Ghost Chime waits 10 minutes if you are tossing and turning. There is a charging-safety warning for bedding placement, which comes and goes as you plug in or unplug on the setup screen.
- **Morning summary & night history:** a timeline of chimes, deferrals and bookmarks, with *sweet spots* (a Ghost Chime in the 10 minutes before a bookmark). Voice memos play inline with a play/pause button and a scrubber; a memo pauses where it stopped when you leave the app or another app (a call, an alarm) takes the audio. A memo's delete button removes the recording and keeps its bookmark, with *Undo*; the file is only removed once *Undo* has gone. Delete a whole night from the night history the same way as a sit, with *Undo*; its voice memos are only removed once *Undo* has gone.
- **Wearable REM overlay (`K4`, opt-in):** tap *Sync wearable sleep stages (Health Connect)* on the morning summary to let Zen read sleep (and nothing else) from Android's on-device Health Connect, where Fitbit and Pixel Watch save their nights. REM, deep, light and awake bands then appear behind the chimes on the timeline, with the night's *REM hit rate*: the share of Ghost Chimes that landed in REM without waking you within 3 minutes. Coming back to the summary or Insights after Fitbit has synced reads the stages again. Everything works the same without it.
- **Insights (`K4`):** compares nights that followed an evening sit (within 8 hours) with nights that did not: breakthrough, OBE-exit, vibrations, lucid and bookmark rates. It also shows the median sit length and breath count before OBE exits, and your typical sweet-spot chime time and level. With Health Connect allowed, it adds the REM hit rate across nights. After 5 synced nights with late REM, it offers *Tune silence gate to my Fitbit REM cycles*: one tap moves tonight's first Ghost Chime window to your median late-REM onset + 5 min, and *Reset* restores the default.

### Pixel Watch Companion (`K5`, gated fail-closed in `U1`)
Because stock Wearable Data Layer can route payloads through Google-hosted network nodes when WAN radios are active, the sovereign `v2` build (`U1.1`) disables all Data Layer sends, replies, and incoming payload acceptance by default in `SovereignWristLink` (`WristTransportPolicy.STRICT_OFFLINE_BLOCKED`) and displays *Companion link unavailable in strict-offline mode*. Nothing on the phone needs the watch: every practice, timer, Ghost Chime, and bookmark operates completely on the phone. A separately gated `NEARBY_ISOLATED_TRIAL` policy restricts messages strictly to `node.isNearby == true` peers for WAN-isolated local engineering trials.
- **Wrist REM gate:** 6 minutes before each Ghost Chime window, the phone asks the watch to read your heart rate (Health Services) and wrist movement. From 3 minutes in, the watch answers every minute. An irregular, REM-like pulse on a still wrist opens the window. Wrist movement in the last 5 minutes, or a deep, steady pulse, delays it 10 minutes. Heart-rate readings the watch itself marks as off-wrist or unreliable are ignored, and with too few good readings the answer is *unknown*, whatever the movement. Without an answer, the phone's own gate decides: the mattress sensor, or none on the nightstand.
- **Silent wrist Ghost Tap:** choose *Sound*, *Sound and wrist tap*, or *Wrist tap only*. A wrist tap is a feather-light low tick that grows slightly with each pulse of the chime ladder. *Wrist tap only* keeps the bedroom silent, and the chime rings after all if the watch does not take the tap, or if it is on its charger (it then tells the phone instead of buzzing the puck). Wrist vibrations are sent as alarms, so Bedtime mode and Do Not Disturb normally let them through; if the watch blocks alarms there or has vibration off, the tap is not felt and the phone cannot tell. Conditioning, the WBTB wake bowl and the nod chime always ring.
- **1-tap wrist screen:** a `#000000` watch screen (it also opens on pure black, with no light splash) with dim amber text that fades 4 s after the last tap or notice, inset to the round face, and blank in ambient mode. During a night, a tap anywhere bookmarks, like the phone's night screen (and acknowledges a ringing wake). During a Count stage, it counts a Kriya mala bead. The watch ticks once for a bookmark or bead and twice for a milestone; the phone stays still for a wrist tap (a stage's bell still rings). A tap the phone does not take says why without a tick: *Conditioning, not bookmarked* during the bedtime conditioning, *Not counted now* outside a Count stage, and *Nothing running on the phone* only when nothing is. If Android has stopped the phone app overnight, the tap starts it, restores the night (or sit) from disk and is then counted, with the phone kept awake just long enough to answer.
- **Bedtime:** charge the watch for about 30 minutes during evening Kriya. Then open Zen on the watch, allow heart rate once, and tap *Arm wrist gate tonight*. Arming asks once for the notification permission (Wear OS 4+; the gate runs without it) and keeps a quiet notification, with an Ongoing Activity chip on the watch face that opens the screen, for up to 12 hours; hold the button to stop (a tap only arms, so a brushed wrist cannot switch the gate off). The arming and its deadline are saved on the watch, so if Wear OS reclaims the app during the night, Android restarts the service and a gate request from the phone re-arms it for the time that is left.

## Building & Installing

```bash
./gradlew :app:installDebug          # debug build onto a connected phone
./gradlew spotlessApply testDebugUnitTest lintDebug   # verification gate
./gradlew :app:assembleRelease       # R8-minified release → app/build/outputs/apk/release/app-release.apk
./gradlew :wear:installDebug         # optional: debug build onto the Pixel Watch (pair it with adb over Wi-Fi first)
./gradlew :wear:assembleRelease      # optional: R8-minified watch release → wear/build/outputs/apk/release/wear-release.apk
python3 tools/releasecheck/check_release.py   # after the builds: no network permission, and R8 kept what Android and Room look up by name
```

The watch app uses the same application id (`dev.zen.app`) as the phone app and must be signed with the same key, or the two cannot find each other. Both modules take their release signing from the same place (below), so install the same build type on both: debug with debug, release with release.

### Release Build & Signing

Release builds of the phone and watch apps are minified and resource-shrunk by R8. Signing secrets never enter git: the keystore (`*.jks`, `*.keystore`) and `local.properties` are both git-ignored.

1. Create a keystore once, outside the repo or in a git-ignored path. Keep it and its passwords backed up. A lost key means future updates cannot install over the old app.

   ```bash
   keytool -genkeypair -v -keystore ~/keys/zen-release.jks -alias zen \
     -keyalg RSA -keysize 4096 -validity 36500
   ```

2. Add the signing properties to `local.properties` in the repo root:

   ```properties
   zen.release.storeFile=/Users/you/keys/zen-release.jks
   zen.release.storePassword=…
   zen.release.keyAlias=zen
   zen.release.keyPassword=…
   ```

   A relative `storeFile` resolves against the repo root.

3. Build and sideload. The watch is optional; with both devices connected, `adb devices` lists the serial to pass to `-s`:

   ```bash
   ./gradlew :app:assembleRelease :wear:assembleRelease
   adb -s <phone-serial> install -r app/build/outputs/apk/release/app-release.apk
   adb -s <watch-serial> install -r wear/build/outputs/apk/release/wear-release.apk
   ```

If any `zen.release.*` property is missing, `assembleRelease` warns and signs both R8 builds with the **debug key**. That APK installs over a debug install in place, keeping its data, which is useful for checking R8 on the phone. A release-key APK cannot replace a debug-key install, or the reverse. Switching keys therefore needs one `adb uninstall dev.zen.app` on each device; on the phone this deletes the app's sequences and history.

## Repository Layout

- `build-logic/`: Gradle convention plugins
- `tools/bellsynth/`: Deterministic offline Python + `numpy` audio synthesizer (singing bowls, gongs, chimes, liminal totems)
- `app/`: Application shell, Home feature hub, navigation host, global settings
- `core/*`: Shared modules (`common`, `designsystem`, `database`, `datastore`, `audio`, `scheduling`, `testing`, `wrist`: the phone ↔ watch protocol)
- `feature/sequences`: Kriya Yoga & meditation sadhana sequencer
- `feature/liminal`: Overnight REM/OBE acoustic cueing & recall lab
- `wear/`: Optional Wear OS companion for Pixel Watch 1st Gen (`K5`)
- `docs/plans/`: Step-by-step AI implementation plans & milestone tracker
