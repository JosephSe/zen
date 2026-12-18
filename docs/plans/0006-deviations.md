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

## Still open

- Pixel, Watch, mattress, OLED, and T60 listening.
- Doze, reboot, and route-disconnect trials on hardware.
- `tools/releasecheck/check_release.py` must stay green: no `INTERNET`, `allowBackup=false`.
