# ADR 0001: Session Timing

- **Status:** Accepted (M4/M5). Real-device findings recorded 2026-12-01 (Pixel 9 Pro XL).
- **Context:** Plan 0001 §5.3, §6, R3 (bells within ±1 s, never more than 3 s late, screen off, Doze, Activity swiped away).

## Decision

1. **One clock of record.** `SessionTimeline` works only in `SystemClock.elapsedRealtime()`. Wall time appears only in `startedWall` (for the log) and in the `setAlarmClock` trigger, which `AlarmClockSchedulerImpl` converts from elapsed time each time it arms. `TimeChangeReceiver` re-arms everything when the wall clock or time zone shifts.
2. **Boundaries are anchored, not observed.** Each new prep or stage starts at its boundary's exact `atElapsed`, never at alarm-delivery time. A late alarm therefore never stretches the next stage, and an overdue catch-up steps every due boundary but rings only the latest bell.
3. **Idempotent alarms.** Every transition bumps `transitionSeq`. An alarm carries `(token, sequenceNumber)`, and a stale or duplicate delivery is ignored. Restoring after process death never advances the timeline: it re-arms the overdue boundary so `onAlarm` rings it exactly once.
4. **No blocking on sound.** Controller changes run under a short `Mutex` (timeline step, alarm, snapshot, log). Bells are launched fire-and-forget on the application scope, and the `goAsync()` receiver finishes in well under 200 ms.
5. **UI is a pure projection.** The session screen re-derives `SessionScreenModel` from the runtime every 250 ms. Countdowns round up to whole seconds, so the readout is never more than a quarter-second behind and never shows `00:00` before the bell. Paused states freeze every value in place.

## Real-Device Findings

From the plan §10 checklist, read from `dumpsys alarm`, `dumpsys audio` player events, `dumpsys vibrator_manager` and the `events`/`crash` log buffers.

| Scenario | Expected | Observed |
|---|---|---|
| 30 s Timed bell, screen off | ±1 s | Passed |
| `dumpsys deviceidle force-idle` + `am kill` | Bell plays after restore, no ANR | Passed in light Doze: cold start 49 ms after due; a second run rang 0.9 s after due. Deep `IDLE` could not be held on USB power |
| `gong_temple × 3` boundary in Doze | Full decay, no ANR | Three strikes 2.5 s apart, no ANR or crash |
| 5× Count via Volume Down, screen off | 5 ticks, auto-advance | 4 ticks (36–47 ms each), then the 5th input auto-advanced with a bell |
| OpenHorizon whisper at minimum | Notification switches to count-up | Whisper at 30 s; notification switched to count-up |
