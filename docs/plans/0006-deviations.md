# 0006 deviations

Physical Pixel, Watch, mattress, and listening checks were not run. Nothing here is a hardware pass.

## Wired in this pass

| Capability | Entry | Runtime | Persistence | Tests |
|---|---|---|---|---|
| Delivery ledger | Night trace, feedback, sweet spots, journal consumers of `NightTrace` | Terminal `EMITTED` wins over an earlier claim. Deferrals stay. Legacy rows keep event id, level, and memo. | Existing event rows | `DeliveryLedgerTest`, `NightRecordTest`, `ComparisonQuestionTest` |
| Late-REM slot | Sanctum Tonight stave, slots `night_slot_0..2` | `LiminalTimeline` schedules only the chosen start. Empty or expired spans do not throw. Arm refuses and releases the practice claim. | `ZenSettings.singleChimeSlot`, `nightWindows`, frozen in the night codec | `LiminalScheduleTest`, `LiminalControllerImplTest.start_expiredSingleChime…`, `NightPlanParityTest` |
| Shared night plan | Sanctum and Night Setup | `NightPlans.build` | Placement, windows, and slot in DataStore | `NightPlanParityTest`, `QuickNightTest` |
| Brass capsule bytes | `ZenCapsule` version 2. Instrument SAF screens are not wired. | AES-256-GCM, PBKDF2 600k, per-entry SHA-256, bounded lengths | None until a restore path exists | `PracticePhysicsTest.capsuleHoldsPastAByteCount…` |
| Post-bell afterglow | Instrument switch `post_bell_afterglow_switch` | `SessionTimeline` tail when the switch is on. Default off. | `post_bell_afterglow` | `SessionAfterglowTest` |
| Mala whisper | Instrument switch `feel_my_place_switch` | Count sit sets `BlindInputReducer.whisperEnabled`. `WHISPER` plays soft ticks and does not count. | `feel_my_place` | `MalaWhisperInputTest` |
| Face-down shield | Foreground Sit and Night | `FaceDownEffect` registers the accelerometer at 5 Hz and calls `setShielded`. Unregisters on stop and dispose. | None | `MalaWhisperInputTest` shield case. No device inversion check. |

## Not wired to a production screen

Rehearse crossing, fit-rounds approval, bed-turn sampling, acoustic-horizon capture, dream-fragment arranger, cadence sparkline, and SAF seal/restore. Domain helpers and Room v14 tables exist. Do not treat those as shipped.

Harmonic lock has a Studio switch and synth handoff tests. A physical listen was not done.

## Still open

- Pixel, Watch, mattress, OLED, and T60 listening.
- Doze, reboot, and route-disconnect trials on hardware.
- `tools/releasecheck/check_release.py` must stay green: no `INTERNET`, `allowBackup=false`.
