# 0006 · Zen, one score from beginning to end

Design proposal · Android phone · 18 December 2026 · [Build queue](README.md) unchanged

**Before practice, show what Zen will do. During practice, disappear. Afterwards, let the person speak first.**

You have twelve minutes. See which rounds fit, feel the last transition once, then put the phone down. At bedtime, move the only possible chime to the last part of the night. In the morning you remember water, then a staircase. Keep them in that order. The clock can wait.

## 1. One line through the practice

The four tabs are already gone. [0004](0004-the-disappearing-instrument.md) established the Sanctum and blind controls. [0005](0005-zen.md) explored one decision at a time. The current phone UI already has depth stops, Quiet / One / Standard, a night preview and first-light recall. Keep these gains and the [accessibility fixes](../reviews/2026-12-18-android-ux-audit.md).

**Cut duplication first.** Tonight has a Home review dialog and a separate setup route. A night can also have two accounts of playback. `NightTrace.marksOf` treats a legacy null delivery as emitted while `NightFeedback` requires confirmation. Give both entry paths one plan and every view one account of the outcome.

Replace the landscape and separate preview widgets with a vertical score. Each row is a transition. Open it to change it. During a run, only the current row survives on reveal. In Journal, the rows unfold to show what happened. Spacing conveys order. Reserve proportional time for the detailed trace.

```text
PREPARE                     REVIEW                      REMEMBER
Studio    Journal    ···    ‹ Tonight                   ‹ Journal
[Sit]     Tonight           One chime                   18 December

Morning sit  ▾              ○ 02:10   First             Water on the stairs
│  Settle          3 min    ○ 03:10   Middle
│  Mala         24 beads    ◉ 04:10   Last              ◆ 04:18   My mark
╵  Stillness      5+ min    ┴ 06:30   Cutoff            │         Voice · 8 s
                                                        ○ 04:10   Skipped
Short   [Daily]   Deep      Up to 1 · No warm-up                  Volume off
[       Begin        ]      [ Hold to arm · 1.5 s ]     [   View full night   ]
```

Illustrative states with the optional late chime enabled. The right panel opens a saved memory. The first screen on waking contains no times, cue outcomes or suggested interpretations.

### Where everything lives

| Moment | What the person sees and does | Remove |
|---|---|---|
| First visit | A ready sit, its duration and Begin. Teach one action at its first use. Ask for microphone access only on enabling voice. | Tour, account, health import prompt |
| Return | Keep Sit / Tonight stable. Active practice wins, then explicit route, manual choice, schedule and last face. Never switch an open screen at a clock boundary. Offer a pending draft as “Finish recall”. | Competing start during a run, private notes on Home |
| Sit | Tap the name to switch. Depth changes affected rows in place. Keep time, beads and open minimums separate. Fold after three rows with “Show all 8 steps”. Begin stays one tap. | Total-time guesses, separate review dialog |
| Studio | Edit the same score. Expand one row for duration, count, wave or bell. Fold Repeat into steps × rounds with breaks stated. Preserve undo, autosave, accessible move actions and explicit “Edit original”. | Permanent edits from Home, duplicate previews |
| Tonight | Select the sound limit, then Review. One full-height route serves quick and advanced setup. Show first opportunity, cutoff, maximum strikes, conditioning and wake attempts separately. Tap a row for protocol, placement or Floor Finder. | Second arm dialog, healthy status chips, unexplained acronyms |
| Active | Black surface. Reveal the current instruction, pause where legal and separate end controls. Show “Tap when awake” during wake acknowledgement. Mirror legal actions in the notification. Back never ends a run. | Ambient motion, countdown for open sitting |
| Close | Sit shows actual time, accepted counts and Done. Night opens to “What stayed with you?” with Save, Later, Show evidence and separate daylight control. Preserve drafts and retained audio independently. | Congratulations, autoplay, automatic brightening |
| Journal | One dated list. Filter Sit / Night. Open a memory, then details. Keep comparisons and optional Health Connect layers under Evidence. Offer delete with undo. | Separate top-level histories, streaks, grades, causal claims |
| Instrument | Light, sound and touch, access, reliability, local storage. Put a direct fix beside each blocker. Preserve deep links. | Unavailable wrist controls and developer trials in everyday setup |

## 2. How it should feel

- **Form.** At 390 dp use 20 dp gutters, a 24 dp mark column, an 8 dp gap and right-aligned tabular values. A 1 dp rule joins rows. Use a 34/40 sp serif name, 16/24 sp sans labels and one 60 dp bottom action above insets. Reserve filled shapes for the selected stop and primary action.
- **Scale.** Minimum target 48 dp. At 320 dp or 200% type, put values below labels, stack actions and scroll the whole page if needed. Above 600 dp centre a 480 dp column. In Studio, place the editor alongside when both panes fit. Every mark has a spoken label and list equivalent.
- **Light.** Reuse `ZenColor`. Day uses paper `#F6F3EB`, ink `#252922`, clay `#934228`. Keep dark and system choices. Protected routes use black `#000000`, amber text `#E05A00` and decorative rules `#6E3200`. Apply `LightPolicy` before drawing, through restore, sheets and recall. Keep the keyboard closed until tapped. Warn that external keyboards and system surfaces can brighten.
- **Motion.** On a changed stop, one light detent and a 140 ms crossfade of changed values only. Keep the action still. Fade to black in 120 ms, reveal in 180 ms. Reduced motion is instant. Stop animation when veiled. Never animate an inferred breath.
- **Touch and sound.** One tick per saved bead or mark, two on recording start, one on successful memo save. Preserve milestone cues. No success tick on failure. Route through `SensoryArbiter`, honour independent mute settings and drop decorative feedback on contention. Never audition on selection or increase volume automatically.
- **Blind operation.** Preserve `BlindInputReducer` thresholds of 220 ms and under 12 dp for taps, 900 ms for reveal, 400 ms for two-finger memo. Keep Volume Down counting, glyphs, release before a fresh 1.5 s destructive hold, and 4 s auto-hide suspended on touch or accessibility focus. Offer named TalkBack actions and explicit confirmation alternatives. No extra gesture vocabulary.

## 3. Six optional capabilities

Each opens from an existing row. None adds a Home control. Trial settings below need validation. Keep each independently switchable and off until its checks pass.

### A · Rehearse the crossing

**“What do I do when this bell sounds?”** Tap the join between two sit stages. Try the last action of one and the first action of the next, eyes closed.

- Start with manual Count → Timed and Timed → manual Count. Seed an isolated `SessionTimeline` one bead or two seconds before the boundary. Use the real reducer with a simulated clock and real input. Show “Practice only” before dimming. A separate Listen action permits one configured transition bell.
- Stop on the first accepted destination action, two seconds inside Timed, or after 20 seconds total. Reveal explains what happened, e.g. “Your tap finished the mala. Nothing else is needed.” Offer Repeat and Done. Cancel on focus loss or active practice.
- **Pass** when rejected taps stay rejected, the final bead advances exactly once and leaving cancels preview output. No service, alarm, microphone, saved count or journal row. Give TalkBack users the same steps with Next.

### B · Fit whole rounds

**“I have 12 minutes. Keep the ending intact.”** In a Repeat row choose *Fit this sit*. Preview what will be removed and approve for this run only.

- Allow one adjustable Repeat surrounded by fixed Timed stages. Exclude open, counted, arrival and manual waits. Apply depth first. Let `F` be prep plus fixed stages, `S` one round's steps, `R` a break and `B` the budget, all in milliseconds.
- Choose the largest positive `n` up to the saved count satisfying `F + nS + (n−1)R ≤ B`. With four fixed minutes, 90 s rounds, 30 s breaks and six saved rounds, 12 minutes fits four. Show “4 of 6 rounds · 11 min 30 s · 30 s spare”. Leave spare time free. Pauses and bell decay can extend wall time.
- If none fit, show the minimum and leave the original untouched. Validate expansion limits, use `RoundsExpander` and freeze the approved plan at Begin. Never shorten a step, add a final rest or overwrite the template.
- **Pass** at the exact boundary and one millisecond below it, with zero rest, rotation and process restore. Require the original closing bell once and history reflecting the performed plan.

### C · Ask the mala by touch

**“Am I near the end?”** Enable *Feel my place* on a manual Count. The familiar reveal hold also answers through the hand. Eyes can stay closed.

- On intentional hold reveal, snapshot committed count `c` and target `N`. For `N ≥ 4` and `0 ≤ c < N`, give `1 + floor(4c/N)` soft pulses to identify the current quarter. Use a 160 ms smooth lead-in, then 45 ms pulses spaced 180 ms start to start. Teach the patterns in Studio. Show the exact count in text.
- No count mutation, new key binding or sound fallback. Exclude wave pacing and Ground Key. Cancel on stage change, fresh input, pause, focus loss or higher-priority cue. Never queue a late answer. Unsupported motors keep normal reveal.
- **Pass** at 0, 5, 6, 17, 18 and 23 of 24. Completed stages never answer. In blind trials require at least 18 correct quarter identifications in 20 randomized trials per person and zero unintended beads. Drop the pattern if confused with saved-input feedback.

### D · Can this bed feel a turn?

**Test the link between mattress and phone before trusting a motion gate.** In Placement offer a silent 20-second check with the phone in position. Preserve charging and placement warnings. Offer nightstand setup directly.

- Show a large amber countdown. Allow 4 s to settle, 6 s still, 4 s to turn once and 6 s still. Use the night gate's `AccelerometerSource` and `StillnessDetector`. Keep gravity tracking continuous. Count threshold crossings by phase. No vibration or audio while sampling.
- Require monotonic samples covering each phase with no gap over 1 s. Report “Movement registered” only with a crossing during the turn and none in either still period. Otherwise say “Movement while still”, “No turn detected” or “Check unavailable” as appropriate. Explain a partner can also move the bed. Offer Retry or Change placement.
- This checks coupling only. Never tune the threshold, certify sleep or override arm checks. Discard samples and unregister on exit, backgrounding, timeout or error. Block concurrent sensor use.
- **Pass** synthetic still, turn, noisy, sparse and missing streams. Compare mattress and rigid nightstand with the same turn on a physical phone. Require no listener after exit.

### E · Save the only chime for later

**“If there’s one sound, let it come near morning.”** In Passive → One, tap the single dot and choose First, Middle or Last. Two hollow positions show what will stay silent. Default to today's first opportunity.

- Derive candidates from the standard unconditioned plan. For gate end `G` and span `W`, use `G + i × floor(W/3)`, with `i = 0, 1, 2`. Simply setting the window count to one always picks the first. Share this projection between Review and `LiminalTimeline.start`.
- Persist the selected slot in the frozen config. Schedule only its first rung, stillness lead and applicable boundaries. Disable candidates at or beyond cutoff. If the choice expires before arm, return to Review. Never move it earlier. Keep conditioning off. Exclude wake protocols.
- Deferrals may move the opportunity later. Apply all existing output checks, including shelter and cutoff. Claim once per night token before dispatch, even if a deferral changed the cue ID. Uncertain delivery spends the opportunity. No escalation, substitute channel or catch-up.
- **Pass** with a clock change, cutoff equality, duplicate alarms, process death around claim and a mark just before delivery. Require zero earlier chimes, at most one claimed output and an accurate reason when skipped.

### F · Put the dream back together

**Keep remembered order separately from clock order.** After writing a first impression, choose *Arrange fragments*. Show the night's marks and retained clips as numbered slips, initially without times, cue outcomes or sleep stages.

- Choose slips, give them a shared title and reorder with Move earlier / later. Play a clip only on request. Save creates a reading order. “Show times” restores the actual sequence alongside it. Never infer that two fragments belong together.
- Store a local group ID, night ID, title and ordered event references. Use stable Room event IDs with same-night validation, unique membership per group and transactional reorder. Keep audio in place. A missing file leaves the mark readable. Cancel discards the arrangement only.
- **Pass** when two marks sharing a timestamp can swap, survive restart and return to chronology without changing originals, glyph corrections or comparisons. Test audio removal, undo and parent deletion. Cascade group data on final deletion. No transcription or copied recordings.

## 4. Build in this order

| Slice | Work | Release gate |
|---|---|---|
| 0 · Establish truth | Finish outstanding physical U4 checks. Add one pure delivery mapper for `NightFeedback`, `NightTrace` and Journal. Prefer cue UUID, retain distinct legacy rows, separate deferrals from skips. | Only `EMITTED` means player-confirmed. Null, legacy, unresolved and uncertain stay unconfirmed. Never claim audibility. Mixed fixtures agree across views. |
| 1 · Simplify | Prototype `HomeScreen` → shared Review → `NightSetupViewModel`. Reuse `NightScore`, `SequenceScore` and current navigation. Recheck route, profile, cutoff and budget at arm. | Familiar sit starts in one tap. Both entry paths produce identical plans given the same settings and clock. Back restores edits without arming. Quiet schedules zero output. |
| 2 · Practise | Ship A and B separately behind local flags. Trial C on hardware. | Pure timeline tests first. Check fitted plans, bell order, accessibility and duplicate inputs. |
| 3 · Remember | Ship F with an additive migration from the current Room v13 baseline. Verify populated upgrades and backup exclusions. | No lost notes, changed chronology, orphaned audio or private Home previews. |
| 4 · Bedside | Trial D before E. Version the night runtime codec. Missing slot retains existing behaviour. Block unsupported plans from emitting. | Test Doze, reboot, route loss, muted media, shelter and 07:00 rollover. Disable new enrolment independently while respecting frozen runs. |

**First build ticket** — Create the delivery fixtures and mapper. Then put a single passive night through Review, arm, mark, recall and Journal. Prove the whole path before rebuilding the rest of Studio.

**Definition of done** — Run `./gradlew testDebugUnitTest lintDebug assembleRelease`. Check 320 dp at 200% type, TalkBack, reduced motion, denied permissions and offline operation. Keep Internet permission absent, backups excluded, wrist delivery gated and raw motion ephemeral. Test darkness, sound, haptics and overnight recovery on a Pixel.

Observe five returning practitioners without coaching. All five must predict the maximum sounds, find Quiet, recover controls in darkness and distinguish “played” from “heard”. At least four must begin a familiar practice and save recall unaided. Record failures locally with consent. Simplify or remove any optional control that makes the basic path harder.
