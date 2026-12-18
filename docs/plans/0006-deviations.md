# 0006 deviations

Physical Pixel, Watch, mattress, and listening checks were not run. Nothing here is a hardware pass.

## Wired in this pass

| Capability | Entry | Runtime | Persistence | Tests |
|---|---|---|---|---|
| Delivery ledger | Night trace, feedback, sweet spots, journal consumers of `NightTrace` | Terminal `EMITTED` wins over an earlier claim. Deferrals stay. Legacy rows keep event id, level, and memo. | Existing event rows | `DeliveryLedgerTest`, `NightRecordTest`, `ComparisonQuestionTest` |
| Late-REM slot | Sanctum Tonight stave, slots `night_slot_0..2` | `LiminalTimeline` schedules only the chosen start. Empty or expired spans do not throw. Arm refuses and releases the practice claim. | `ZenSettings.singleChimeSlot`, `nightWindows`, frozen in the night codec | `LiminalScheduleTest`, `LiminalControllerImplTest.start_expiredSingleChime…`, `NightPlanParityTest` |
| Shared night plan | Sanctum and Night Setup | `NightPlans.build` | Placement, windows, and slot in DataStore | `NightPlanParityTest`, `QuickNightTest` |
| Brass capsule bytes | Version 2 format used by the Instrument archive | AES-256-GCM, PBKDF2 600k, per-entry SHA-256, bounded lengths | Written only by the SAF restore after verification | `PracticePhysicsTest.capsuleHoldsPastAByteCount…` |
| Post-bell afterglow | Instrument switch `post_bell_afterglow_switch` | `SessionTimeline` tail when the switch is on. Default off. | `post_bell_afterglow` | `SessionAfterglowTest` |
| Mala whisper | Instrument switch `feel_my_place_switch` | Count sit sets `BlindInputReducer.whisperEnabled`. `WHISPER` plays soft ticks and does not count. | `feel_my_place` | `MalaWhisperInputTest` |
| Face-down shield | Foreground Sit and Night | `FaceDownEffect` registers the accelerometer at 5 Hz and calls `setShielded`. Unregisters on stop and dispose. | None | `MalaWhisperInputTest` shield case. No device inversion check. |
| Sit stave | Sanctum Sit, `sanctum_stave` | `SequenceScore` with bookend fold past four stages. The review dialog is gone. `Begin` is the bottom action. | Run-only rounds via `RunPlan` | `MonochordFoldTest`, `RoundsTest.fittedRounds_…` |
| Fit rounds | Repeat row on the Sit stave | `SitFit` previews 8 / 12 / 20 minutes. Approval freezes fewer rounds for the next start and leaves the saved sequence. | None beyond the sit plan | `RoundsTest.fittedRounds_…` |
| Rehearse | Any non-repeat stave row | `CrossingRehearsal` uses `BlindInputReducer`. Cancel and pause leave no log. Listen rings `bowl_soft` once. | None | Reducer tests already cover tap rejection. No UI test. |
| Bed turn | Tonight rig | Accelerometer samples for 20.4 s, then `BedTurnCheck`. Listener removed on dispose. Nightstand is one tap. | Placement setting | Domain verdict tests. No mattress trial. |
| Acoustic Horizon | Tonight rig, only with `RECORD_AUDIO` already granted | 2 s RAM buffer, band RMS, buffer wiped. Save writes `calibrated_band_rms`. Trim is −3 or −6 dB for the next arm and never raises gain. | Profile column | `PracticePhysicsTest` band RMS. No room trial. |
| Dream arranger | First-light `Arrange fragments` and the night summary | Order, title, earlier/later, evidence toggle. Save replaces one group for that night after checking event ownership. | Room v14 | `DreamOrderTest` |
| Cadence | Journal sit detail when at least eight gaps were stored | Sparkline, quartile sentence, `Use final rhythm in WaveSculptor` | `session_log.cadence_deciseconds` | `PracticePhysicsTest` packing |
| Brass capsule | Instrument `Seal local archive` / `Restore from archive` | SAF, version 2 capsule, manifest schema check, staged SQLite version check. Live files change only after that. Restore reopens the process. | Database file and `liminal_memos` | `CapsuleArchiveTest` names and schema. No device round-trip. |

Harmonic lock has a Studio switch and synth handoff tests. A physical listen was not done.

The horizontal night trace canvas is still under the downward evidence list. Landscape drawing remains in the source and is no longer shown.

## Still open

- Pixel, Watch, mattress, OLED, and T60 listening.
- Doze, reboot, and route-disconnect trials on hardware.
- `tools/releasecheck/check_release.py` must stay green: no `INTERNET`, `allowBackup=false`.
