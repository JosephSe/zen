# Zen Bell Sounds

All bells in `src/main/res/raw/` are **original works synthesized offline** by
[`tools/bellsynth/bellsynth.py`](../../tools/bellsynth/bellsynth.py). No samples, recordings or
third-party material are used. They are dedicated to the public domain under
**[CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)**.

## Regenerating

```sh
python3 -m venv .venv && .venv/bin/pip install numpy
.venv/bin/python tools/bellsynth/bellsynth.py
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

Never rename an ID once shipped (IDs are stored in Room); add new sounds instead.
