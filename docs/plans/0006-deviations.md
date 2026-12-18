# 0006 deviations

Physical Pixel, Watch, mattress, and listening checks were not run. Nothing here is a hardware pass.

## Wired in this pass

| Capability | Entry | Runtime | Persistence | Tests |
|---|---|---|---|---|
| Delivery ledger | Night trace, feedback, sweet spots, journal consumers of `NightTrace` | Terminal `EMITTED` wins over an earlier claim. Deferrals stay. Legacy rows keep event id, level, and memo. | Existing event rows | `DeliveryLedgerTest`, `NightRecordTest`, `ComparisonQuestionTest` |
| Late-REM slot | Sanctum Tonight stave, slots `night_slot_0..2` | `LiminalTimeline` schedules only the chosen start. Empty or expired spans do not throw. Arm refuses and releases the practice claim. | `ZenSettings.singleChimeSlot`, `nightWindows`, frozen in the night codec | `LiminalScheduleTest`, `LiminalControllerImplTest.start_expiredSingleChime…`, `NightPlanParityTest` |
| Shared night plan | Sanctum and Night Setup | `NightPlans.build`. The saved placement is what the rig, calibration, charging warning, and armed plan use. The microphone flag is read at preview and arm. | Placement, windows, and slot in DataStore | `NightPlanParityTest`, `QuickNightTest`, `PlacementAndTrimTest` |
| Brass capsule bytes | Version 2 format used by the Instrument archive | AES-256-GCM, PBKDF2 600k, per-entry SHA-256, bounded lengths | Written only by the SAF restore after verification | `PracticePhysicsTest.capsuleHoldsPastAByteCount…` |
| Post-bell afterglow | Instrument switch `post_bell_afterglow_switch` | `SessionTimeline` tail when the switch is on. Default off. | `post_bell_afterglow` | `SessionAfterglowTest` |
| Mala whisper | Instrument switch `feel_my_place_switch` | Count sit sets `BlindInputReducer.whisperEnabled`. `WHISPER` plays soft ticks and does not count. | `feel_my_place` | `MalaWhisperInputTest` |
| Face-down shield | Foreground Sit and Night | `FaceDownEffect` registers the accelerometer at 5 Hz and calls `setShielded`. Unregisters on stop and dispose. | None | `MalaWhisperInputTest` shield case. No device inversion check. |
| Sit stave | Sanctum Sit, `sanctum_stave` | `SequenceScore` with bookend fold past four stages. The review dialog is gone. `Begin` is the bottom action. | Run-only rounds via `RunPlan` | `MonochordFoldTest`, `RoundsTest.fittedRounds_…` |
| Fit rounds | Repeat row on the Sit stave | `SitFit` previews 8 / 12 / 20 minutes. Approval is owned by that sequence and is ignored by arrival, ground, and other sequences. | None beyond the sit plan | `RoundsTest.fittedRounds_…` |
| Rehearse | The join after a stave row | Isolated `SessionTimeline` plus real pointer input on a full-screen black surface. Listen plays that join's bell. Cancel, pause, and an active sit leave no log. | None | `CrossingPracticeTest` |
| Bed turn | Tonight rig | `StillnessDetector` samples for 20.4 s, with the prescribed phases and a wood-chime ping. Stops on background, dispose, a gap, or a missing sensor. Does not change the arm gate. | Placement changes only from the explicit nightstand or mattress actions | Domain verdict tests. No mattress trial. |
| Acoustic Horizon | Tonight rig, only with `RECORD_AUDIO` already granted | 2 s RAM buffer in the totem's band, wiped on every exit, and blocked while a voice memo holds the microphone. Trim lowers this arm's cue only as far as −54 dB allows, then clears. Arm unchanged asks for the hold. | Profile column for a saved floor. Trim is not saved. | `PlacementAndTrimTest`. No room trial. |
| Dream arranger | First-light `Arrange fragments` and the night summary | Several groups, stable ids, earlier/later, clock order, and explicit playback. One Room transaction keeps other groups and the previous arrangement when a save is rejected. | Room v14 | `DreamArrangementTest`, `DreamOrderTest` |
| Cadence | Journal sit detail when at least eight gaps were stored | Sparkline, quartile sentence, `Use final rhythm in WaveSculptor` | `session_log.cadence_deciseconds` | `PracticePhysicsTest` packing |
| Brass capsule | Instrument `Seal local archive` / `Restore from archive` | Streamed version 2 capsule. Restore checks the manifest, migrates a probe database, checks integrity and referenced recordings, then replaces the database and memos with a crash journal. A bad passphrase or a fault after the backup leaves the previous files. The passphrase is masked and not saved. | Database file and `liminal_memos` | `CapsuleRestoreTest`, `PracticePhysicsTest.streamedCapsuleMatchesTheMemoryFormat` |

Harmonic lock has a Studio switch and synth handoff tests. A physical listen was not done.

The night trace is a downward evidence list. The horizontal canvas is gone. Landscape drawing remains in the source and is no longer shown. Begin and Hold to arm stay in the bottom bar.

An isolated Android 15 emulator (`zen0006tmp`, google_apis arm64, Pixel 7 skin) rendered Sit with the bookended stave and a pinned Begin, and Tonight with one stave, Quiet / One / Standard, and a pinned hold. At 200% type on a short window the hold stayed on screen beside the charging warning. No physical Pixel, Watch, mattress, OLED, or listening check was run.

## Compliance after the final remediation

| Section | Status |
|---|---|
| Spatial architecture: Sanctum, stave, Studio, Journal, Instrument | Implemented and verified in unit tests and an earlier isolated Android 15 render. Physical 320 dp / 200% pass on a device is still open. |
| H Post-Bell Afterglow | Implemented, physical T60 listen pending. Default stays off. |
| K Face-down shield | Implemented and verified with a 5 Hz timestamp test. Release is the sample that clears −5.5 m/s². Screen-off unregisters the listener. No device inversion check. |
| L Cadence receipt | Implemented and verified in unit tests. A missing sequence clears the transfer instead of leaving a dead offer. |
| M Brass capsule | Implemented and verified. A failure before replacement does not touch the open database. A failed restore removes imported recordings when the phone had none. A v13 archive migrates through Room. |
| A Rehearse the crossing | Implemented and verified. No hardware listen. |
| B Fit whole rounds | Implemented and verified, including depth change and process restore. |
| C Mala whisper | Implemented, hardware identification trial pending. |
| D Bed-turn check | Implemented in software. Mattress trial pending. It does not change the arm gate. |
| E Late-REM single chime | Implemented and verified in schedule tests. Doze, reboot, and cutoff on hardware pending. |
| F Dream arranger | Implemented. Delete can be undone. Identical timestamps stay distinct. |
| G Acoustic Horizon | Implemented. Floor Finder stores the band RMS when the microphone is already granted. Advice is a typed state. Room trial pending. |
| J Harmonic lock | Implemented in the synth path. Physical handoff listen pending. The switch stays available; afterglow stays off. |
| Tonight sound budget | Implemented. The headline counts the cues the armed timeline schedules, including four conditioning sounds. |
| Journal evidence | One downward stave. Deferred and skipped stay distinct. Selection uses object identity. |
| 0007 Hypnagogic Drop Catcher | Intentionally deferred by the original plan. |

## Local rollback and recovery

The eight trials are enabled in the default build. Disable any subset with the comma-separated Gradle property `zen.disabledTrials`, for example `./gradlew -Pzen.disabledTrials=BED_TURN,HORIZON :app:assembleDebug`. Unknown keys fail configuration. This is a local build setting and requires no network or new permissions.

| Key | Effect when disabled |
|---|---|
| A · `REHEARSE` | Hide crossing practice. |
| B · `FIT` | Hide fitting and ignore restored fit previews. |
| C · `WHISPER` | Hide Feel my place and disable the hold gesture. |
| D · `BED_TURN` | Hide the coupling check. |
| E · `LATE_CHIME` | New One nights use First. Already armed nights keep the frozen slot and schedule. |
| F · `DREAMS` | Hide both arranger entry points and retain saved groups. |
| G · `HORIZON` | Hide room checks and skip calibration microphone sampling. |
| J · `HARMONIC` | Hide the lock and use the original carrier without rewriting saved waves. |

Restore checks the staged archive before taking exclusive access to recording mutations and the microphone. Room closes before the rollback copy is made. A failed swap restores the last committed note and recording. Memo attachment uses the event UUID. Delete and Undo use the Room event ID, and a shared recording survives until its last reference is removed.

The dream arranger uses the same Evidence Stave as Journal. A missing first accelerometer sample or a stalled stream stops the bed check after one second. A completed check gives a second ping. Phone detents, manual receipts and memo open/seal cues use the sensory arbiter.

## Still open

- Pixel overnight recovery, Wear OS on a watch, mattress coupling, OLED black and LTPO, T60 listening, harmonic handoff listening, Acoustic Horizon in a real room, Doze, reboot, route disconnect, and muted-stream behavior.
- `tools/releasecheck/check_release.py` must stay green: no `INTERNET`, `allowBackup=false`.
