# Zen

A personal, strictly offline Android 14+ (`minSdk = 34`) instrument for **initiated Kriya Yoga sadhana**, **meditation**, and **liminal Out-of-Body Experience (OBE) / REM sleep exploration**. Tuned for the **Google Pixel 9 Pro XL** (`1 Hz` LTPO OLED zero-photon veil, linear haptic primitives, bedside dB calibration), **Fitbit (`Health Connect`)**, and **Pixel Watch 1st Gen**, and sideloaded directly (`dev.zen.app`).

## Status

**Approved Plans — Ready for sequential implementation (`16` milestones).**

To build the app step by step with an AI coding agent, start at **[`docs/plans/README.md`](docs/plans/README.md)** (*"Implement the next unchecked milestone in `docs/plans/README.md`"*):

1. **[`docs/plans/0001-meditation-interval-timer.md`](docs/plans/0001-meditation-interval-timer.md)** (`M0`–`M6`, `P0`): Multi-module foundation, shared exact-alarm & synthesized-audio cores, and **Kriya & Meditation Sequences** (`Timed`, `Zero-Look Mala Count` via black-screen / Volume-Down tap, `OpenHorizon` *Paravastha*, *Jyoti-Safe* haptic swells, `#000000` OLED + `590 nm` Night Amber UI).
2. **[`docs/plans/0002-liminal-obe-rem.md`](docs/plans/0002-liminal-obe-rem.md)** (`L1`–`L4`, `P1`–`P2`): **Liminal OBE & REM Lab** (`PASSIVE_TLR` & `5-Hour WBTB + CANWILD` protocols, zero-touch auto-vanishing Ghost Chimes, Pillow Whisper-Floor Calibration, 3-min Bedtime Totem Conditioning, Blind 1-Tap Bookmarks, and Mattress Accelerometer Stillness Gate).
3. **[`docs/plans/0003-kriya-pacer-and-mastery.md`](docs/plans/0003-kriya-pacer-and-mastery.md)** (`K1`–`K4`, `P2`–`P3`): **Pranic Wave** spinal breath pacer (with progressive slowing), **Sadhana Depth Dial** (`Short · Daily · Deep`), dark-screen 2-finger voice recall, and offline **Sadhana ↔ OBE Correlation** + optional Android 14 `Health Connect` REM stage overlay.

## Building & Installing

```bash
./gradlew :app:installDebug          # debug build onto a connected phone
./gradlew spotlessApply testDebugUnitTest lintDebug   # verification gate
./gradlew :app:assembleRelease       # R8-minified release → app/build/outputs/apk/release/app-release.apk
```

### Release Build & Signing

Release builds are minified and resource-shrunk by R8. Signing secrets never enter git: the keystore (`*.jks`, `*.keystore`) and `local.properties` are both git-ignored.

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

3. Build and sideload:

   ```bash
   ./gradlew :app:assembleRelease
   adb install -r app/build/outputs/apk/release/app-release.apk
   ```

If any `zen.release.*` property is missing, `assembleRelease` warns and signs the R8 build with the **debug key**. That APK installs over a debug install in place, keeping its data, which is useful for checking R8 on the phone. A release-key APK cannot replace a debug-key install, or the reverse. Switching keys therefore needs one `adb uninstall dev.zen.app`, which deletes the app's sequences and history.

## Planned Repository Layout

- `build-logic/`: Gradle convention plugins
- `tools/bellsynth/`: Deterministic offline Python + `numpy` audio synthesizer (singing bowls, gongs, chimes, liminal totems)
- `app/`: Application shell, Home feature hub, navigation host, global settings
- `core/*`: Shared modules (`common`, `designsystem`, `database`, `datastore`, `audio`, `scheduling`, `testing`)
- `feature/sequences`: Kriya Yoga & meditation sadhana sequencer
- `feature/liminal`: Overnight REM/OBE acoustic cueing & recall lab
- `wear/`: Optional Wear OS companion for Pixel Watch 1st Gen (`K5`)
- `docs/plans/`: Step-by-step AI implementation plans & milestone tracker
