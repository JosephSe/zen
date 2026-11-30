# Zen

A personal, strictly offline Android 14+ (`minSdk = 34`) instrument for **initiated Kriya Yoga sadhana**, **meditation**, and **liminal Out-of-Body Experience (OBE) / REM sleep exploration**. Tuned for the **Google Pixel 9 Pro XL** (`1 Hz` LTPO OLED zero-photon veil, linear haptic primitives, bedside dB calibration), **Fitbit (`Health Connect`)**, and **Pixel Watch 1st Gen**, and sideloaded directly (`dev.zen.app`).

## Status

**Approved Plans — Ready for sequential implementation (`16` milestones).**

To build the app step by step with an AI coding agent, start at **[`docs/plans/README.md`](docs/plans/README.md)** (*"Implement the next unchecked milestone in `docs/plans/README.md`"*):

1. **[`docs/plans/0001-meditation-interval-timer.md`](docs/plans/0001-meditation-interval-timer.md)** (`M0`–`M6`, `P0`): Multi-module foundation, shared exact-alarm & synthesized-audio cores, and **Kriya & Meditation Sequences** (`Timed`, `Zero-Look Mala Count` via black-screen / Volume-Down tap, `OpenHorizon` *Paravastha*, *Jyoti-Safe* haptic swells, `#000000` OLED + `590 nm` Night Amber UI).
2. **[`docs/plans/0002-liminal-obe-rem.md`](docs/plans/0002-liminal-obe-rem.md)** (`L1`–`L4`, `P1`–`P2`): **Liminal OBE & REM Lab** (`PASSIVE_TLR` & `5-Hour WBTB + CANWILD` protocols, zero-touch auto-vanishing Ghost Chimes, Pillow Whisper-Floor Calibration, 3-min Bedtime Totem Conditioning, Blind 1-Tap Bookmarks, and Mattress Accelerometer Stillness Gate).
3. **[`docs/plans/0003-kriya-pacer-and-mastery.md`](docs/plans/0003-kriya-pacer-and-mastery.md)** (`K1`–`K4`, `P2`–`P3`): **Pranic Wave** spinal breath pacer (with progressive slowing), **Sadhana Depth Dial** (`Short · Daily · Deep`), dark-screen 2-finger voice recall, and offline **Sadhana ↔ OBE Correlation** + optional Android 14 `Health Connect` REM stage overlay.

## Planned Repository Layout

- `build-logic/`: Gradle convention plugins
- `tools/bellsynth/`: Deterministic offline Python + `numpy` audio synthesizer (singing bowls, gongs, chimes, liminal totems)
- `app/`: Application shell, Home feature hub, navigation host, global settings
- `core/*`: Shared modules (`common`, `designsystem`, `database`, `datastore`, `audio`, `scheduling`, `testing`)
- `feature/sequences`: Kriya Yoga & meditation sadhana sequencer
- `feature/liminal`: Overnight REM/OBE acoustic cueing & recall lab
- `wear/`: Optional Wear OS companion for Pixel Watch 1st Gen (`K5`)
- `docs/plans/`: Step-by-step AI implementation plans & milestone tracker
