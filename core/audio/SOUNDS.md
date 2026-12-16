# Zen Bell Sounds

All bells in `src/main/res/raw/` are **original works synthesized offline** by
[`tools/bellsynth/bellsynth.py`](../../tools/bellsynth/bellsynth.py). No samples, recordings or
third-party material are used. They are dedicated to the public domain under
**[CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)**.

## Regenerating

```sh
python3 -m venv .venv && .venv/bin/pip install numpy
.venv/bin/python tools/bellsynth/bellsynth.py
.venv/bin/python tools/bellsynth/bellsynth.py --only bowl_c3 bowl_g3   # just these IDs
```

The script is deterministic (fixed RNG seeds, bit-exact encoder flags): re-running it reproduces
identical files. It deletes every `<id>.*` before writing so `res/raw` never holds two extensions
for one ID.

- **Format:** 48 kHz mono, rendered as 16-bit PCM, then encoded to Ogg/Opus (`.ogg`, 96 kb/s) when
  `ffmpeg` with `libopus` is available; otherwise written as `.wav`.
- **Loudness:** RMS of the first 2 s normalized to −16 dBFS, peaks limited to −1 dBFS. Playback
  volume (perceptual `%` and bedside dB attenuation) is applied at runtime by `BellPlayerImpl`.
- **Envelopes:** 4 ms raised-cosine attack (click-free) and a 0.6 s raised-cosine tail landing on
  exact silence.

## Method

Additive modal synthesis: each mode is a sine (or a detuned pair, giving natural slow beating)
with an exponential decay reaching −60 dB at `T60`. Band-limited noise adds the mallet transient.

| ID (`BellCatalog`) | Fundamental | Length | Modes (ratio · amp · T60 s · beat Hz) | Character |
|---|---|---|---|---|
| `bowl_soft` | 174 Hz | 15 s | 1·1.0·14·0.55, 2.77·0.42·10·1.1, 5.15·0.16·6·1.7, 8.08·0.06·3.5·2.3, 11.7·0.025·2·3.0 | Warm suede-mallet singing bowl |
| `bowl_bright` | 329.6 Hz (E4) | 13 s | same ratios, brighter amps 1.0/0.7/0.4/0.2/0.1, T60 12/9/6/4/2.5 | Hard-mallet bowl |
| `gong_temple` | 98 Hz | 16 s | 9 inharmonic modes 1–6.9×, T60 15→4 s, 1–1.4 % falling pitch glide on the low modes, upper modes "bloom" in over 0.35–1.3 s, 55 Hz mallet thump | Temple gong |
| `chime_wood` | 523.25 Hz (C5) | 4 s | free-bar ratios 1, 2.756, 5.404, 8.933; T60 2.2/0.9/0.4/0.2 | Hollow wooden chime with a woody knock |
| `bell_tingsha` | 2.35 kHz | 10 s | 1·1.0·9·7.5, 1.53·0.3·6·5, 2.38·0.22·4.5·9, 4.1·0.08·2.5·11 | Tibetan tingsha pair, fast beating |
| `bowl_c3` · `bowl_eb3` · `bowl_g3` · `bowl_bb3` | 130.8 · 155.6 · 196.0 · 233.1 Hz | 14 s | `bowl_soft` ratios, amps 1.0/0.38/0.14/0.05/0.02, T60 13/9.5/5.5/3.2/1.8, beat 0.5/1.0/1.6/2.2/2.8 | Harmonic stage ladder (plan 0003 §2.2): one warm bowl voice on a C minor pentatonic, lowest first |

### Liminal totems (plan 0002 §3.1)

Overnight Ghost Chime sounds with **no percussive transient**: each swells in and fades out on its
own (4–5.5 s), so a sleeper can hear it at whisper level without being startled and without
moving to dismiss it. They share the loudness normalization above; the whisper-level dB is applied
at runtime from the calibrated Acoustic Profile. `BellCatalog.totems` keeps them out of the
sequence bell picker.

| ID (`BellCatalog`) | Partials | Length | Envelope | Character |
|---|---|---|---|---|
| `totem_theta_shimmer` (default) | 256 Hz + 384 Hz fifth (+ faint 512 Hz), slow beating | 4.8 s | 1.8 s raised-cosine fade-in, 1.5 s fade-out, 5 Hz theta tremolo (35 % depth) | Warm, softly pulsing |
| `totem_crystal_drop` | 528 Hz voice, then a 792 Hz voice 600 ms later (each + faint octave) | 4.0 s | 20 ms raised-cosine attack, T60 3.2 s airy tail, 0.8 s fade-out | Two soft glass drops |
| `totem_distant_bowl` | 174 Hz + 2.71× overtone, slow beating | 5.5 s | 2 s exponential swell, T60 9 s, 1.2 s fade-out, no mallet noise | A bowl heard from another room |

Never rename an ID once shipped (IDs are stored in Room); add new sounds instead.

## Resonance Carry v1

The four `carry_v1_bowl_*` assets use the ladder fundamentals and five partials. Each voice starts at zero phase with no strike noise, glide or detuned twin. A raised-cosine attack lasts 800 ms, followed by a 400 ms plateau and a 1,600 ms raised-cosine release. These assets always use lossless 48 kHz mono PCM WAV so the stored endpoints remain zero. The first two seconds use the same −16 dBFS normalization and −1 dBFS peak ceiling as the other sounds.

Regenerate and check the four variants independently with the following commands.

```sh
.venv/bin/python tools/bellsynth/bellsynth.py --only carry_v1_bowl_c3 carry_v1_bowl_eb3 carry_v1_bowl_g3 carry_v1_bowl_bb3
.venv/bin/python -B -m unittest discover tools/bellsynth
```

A synthesis change needs a new version, resource IDs and calibration. The catalog test pins the G3 descriptor hash.
