# Plan 0004 Deviations & Physical QA Log

This document records implementation adjustments and physical-device QA evidence for [`docs/plans/0004-the-disappearing-instrument.md`](0004-the-disappearing-instrument.md) on integration branch `v2`.

## U1 — Sovereign Light and Visual Foundation

1. **Full Domain Exclusions & Legacy Backup Disclosure (`U1.1`):**
   - `:app` now sets `android:allowBackup="false"` and attaches both `@xml/data_extraction_rules` and `@xml/backup_rules` (matching `:wear`). Both modules declare zero `<include>` tags and exclude all nine Android backup/extraction storage domains (`root`, `database`, `file`, `sharedpref`, `external`, `device_root`, `device_database`, `device_file`, `device_sharedpref`) across `<cloud-backup>`, `<device-transfer>`, and `<full-backup-content>`.
   - `tools/releasecheck/check_release.py` now parses merged `debug` and `release` manifests and backup XMLs for both `:app` and `:wear`, verifying no network permissions, `allowBackup="false"`, zero `<include>` entries, full 9-domain exclusions, and survival of `@xml/data_extraction_rules` and `@xml/backup_rules` after R8 resource shrinking.
   - Per Honesty Gate 5, `SettingsScreen` and its `NightSafeSheet` disclose that disabling backup on update does not remotely erase older backups already stored in Google Drive or Android system backup, and direct the owner to **Android Settings → System → Backup** (or **Google Drive → Backups**).

2. **Shared Fail-Closed Wearable Data Layer Adapter (`U1.1`):**
   - `SovereignWristLink` in `core/wrist` wraps `GmsWristLink` and defaults to `WristTransportPolicy.STRICT_OFFLINE_BLOCKED`. Under the default policy, `transportAvailable == false`, and `reachable()`, `send()`, `reply()`, and `acceptIncoming()` all return `false` without invoking Play Services `CapabilityClient` or `MessageClient`.
   - Both `ZenWristListenerService` (`:app`) and `WristListenerService` (`:wear`, including `handleGhostTap` decline replies) gate incoming `MessageEvent` handling on `link.acceptIncoming(sourceNodeId)`, blocking legacy incoming messages and replies in one shared contract.
   - `WristLink` retains default `transportAvailable = true` on the interface so existing protocol and gate unit-test fakes in `:feature:liminal` and `:wear` remain decoupled, while `WristLinkSovereigntyTest`, `ZenWristListenerServiceTest`, `WristListenerServiceTest`, and `WristScreenTest` directly verify both `STRICT_OFFLINE_BLOCKED` and `NEARBY_ISOLATED_TRIAL` (`node.isNearby == true` filtering on discovery, incoming acceptance, and replies).
   - `:wear` replaces the platform `@android:drawable/ic_menu_compass` launcher icon with a closed Night-safe vector (`@drawable/ic_launcher_wrist`, `#C85A00` on `#000000`) and discloses `Companion link unavailable in strict-offline mode` / `Use phone controls`.

3. **Closed Night-Safe Palette Contrast & Black-Mediated Transitions (`U1.2`):**
   - To satisfy both `B == 0`, `G <= 0x5A` (`90`) and WCAG 2.1 contrast (`>= 4.5:1` for normal text, `>= 3.0:1` for essential graphical outlines), `NightAmberColorScheme` uses `#000000` background/surface, `#E05A00` (`5.63:1`) for `onBackground`, `onSurface`, and `onSurfaceVariant` (distinguishing secondary text by size/weight rather than low-contrast dimness per §3.1), `#C85A00` (`4.92:1`) for `primary` and `outline`, `#6E3200` for decorative `hairline` / `outlineVariant`, and `#F04600` (`5.57:1`, `G = 70 <= 90`) for `error` (raising the previous `#D92B00` `4.30:1` error token above `4.5:1`). Container tokens (`#1A0900`, `#140700`, `#170800`, `#1A0500`) pair with `#E05A00` / `#F04600` at `>= 5.2:1`.
   - Replaced per-channel `animateColorAsState` crossfading in `ZenTheme` (which interpolated blue/white intermediate colors when switching between `CalmLight`/`Dynamic` and `NightAmber`) with `120 ms` fade-to-black (`#000000`), atomic token swap while black, and `180 ms` reveal, bypassing animation when `ANIMATOR_DURATION_SCALE == 0f` (`reducedMotion`).
   - `Theme.Zen` now sets `android:windowSplashScreenAnimatedIcon="@android:color/transparent"` over `@android:color/black`, and `MainActivity` holds a pure `#000000` frame until the first persisted `ZenSettings` emission arrives (and while routing directly into an active sit or night on fresh launch), eliminating startup flashes of the `#FFE6E8E6` launcher star or default `CalmDark` tokens.

4. **Primitive Pilot Scope (`U1.3`):**
   - `QuietHeader`, `PrimaryAction`, `InstrumentAxis` (`1f / density` dp physical-pixel decorative rule), and `NightSafeSheet` are piloted on `SettingsScreen` so the existing four-tab shell (`HUB`, `SADHANA`, `LIMINAL`, `INSIGHTS`) remains intact and operable until `U2` replaces the top-level topology.

### Physical QA Record (`U1`, §9.3)

| Field | Recorded Value |
|---|---|
| Date (UTC) | `2026-12-13` |
| Phone device | Google Pixel 9 Pro XL (`komodo`, serial `47221FDAS006J4`) |
| Phone OS / API | Android `17` (API `37`) |
| Phone build fingerprint | `google/komodo/komodo:17/CP3A.261005.005/16271449:user/release-keys` |
| Watch device | Not connected over ADB during this cycle |
| Radio state | `airplane_mode_on = 0` (WAN radios active, not isolated) |
| Installed permissions (`dev.zen.app`) | `POST_NOTIFICATIONS` (granted), `health.READ_SLEEP` (granted), `RECORD_AUDIO` (not granted), `USE_EXACT_ALARM`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `VIBRATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`; zero network permissions |
| Acoustic route | Phone speaker (`Next to Pillow (Quiet)` profile, `-6 dB` floor / `-3 dB` cue) |

**Observed on physical Pixel 9 Pro XL:**
- `./gradlew :app:installDebug` installed in place over prior `94bdbb8` install without clearing user data.
- `adb shell dumpsys package dev.zen.app` confirmed `ALLOW_BACKUP` was removed from `flags` (`flags=[ DEBUGGABLE HAS_CODE ALLOW_CLEAR_USER_DATA ]` vs. prior `ALLOW_BACKUP KILL_AFTER_RESTORE`) and zero network permissions exist.
- Cold launch (`am start -W -n dev.zen.app/.MainActivity`) succeeded (`LaunchState: COLD`, `TotalTime: 600 ms`) with the 4-tab Hub rendering cleanly.

**Remaining mandatory hardware QA blockers before merging PR into `v2`:**
- **Pixel 9 Pro XL dark-room & accessibility walkthrough:** Verify visually in a dark room that cold launch, process-death active-night recovery, and Day → Night-safe (`120 ms` / `180 ms`) transition emit zero app-owned white flash (noting OS mic indicator / system bars separately), and verify TalkBack + `200%` font scale on `SettingsScreen` and `NightSafeSheet` (phone was unplugged before completing the interactive dark-room pass).
- **Pixel Watch 1st Gen (`:wear`):** Sideload `:wear` onto physical Pixel Watch 1st Gen and confirm `#000000` launch with no white/compass splash leak, `Companion link unavailable in strict-offline mode` / `Use phone controls` UI, and zero Data Layer payload/reply transmission.

