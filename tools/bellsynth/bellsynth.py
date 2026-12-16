#!/usr/bin/env python3
"""Offline, deterministic bell synthesizer for Zen (plan 0001 §7.2, plan 0002 §3.1).

Generates 48 kHz / 16-bit mono bells into ``core/audio/src/main/res/raw/`` using additive modal
synthesis (inharmonic partials with exponential T60 decays, detuned pairs for natural beating,
band-limited noise for mallet transients), plus three strike-free Liminal "totems" for overnight
Ghost Chimes (slow fades, no transient, so they never startle). All output is original work released under CC0 —
see ``core/audio/SOUNDS.md``.

Usage::

    python3 -m venv .venv && .venv/bin/pip install numpy
    .venv/bin/python tools/bellsynth/bellsynth.py            # writes into core/audio/src/main/res/raw
    .venv/bin/python tools/bellsynth/bellsynth.py --out DIR  # custom directory

Encoding: if ``ffmpeg`` with ``libopus`` is on PATH, each bell is written as Ogg/Opus (``.ogg``,
96 kb/s, bit-exact flags); otherwise a 16-bit PCM ``.wav`` is written. Every existing
``<id>.*`` file is deleted first so ``res/raw`` never holds two extensions for one ID (aapt2
rejects duplicate resource names).
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import tempfile
import wave
from collections.abc import Callable
from dataclasses import dataclass, field, replace
from pathlib import Path

import numpy as np

SAMPLE_RATE = 48_000
LN_1000 = np.log(1000.0)  # T60: amplitude falls by 60 dB (x1/1000)
TARGET_RMS_DBFS = -16.0  # loudness of the first 2 s
PEAK_CEILING_DBFS = -1.0
TAIL_FADE_S = 0.6
ATTACK_S = 0.004

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_OUT = REPO_ROOT / "core" / "audio" / "src" / "main" / "res" / "raw"

# Must match dev.zen.core.audio.BellCatalog IDs.
BELL_IDS = (
    "bowl_soft",
    "bowl_bright",
    "gong_temple",
    "chime_wood",
    "bell_tingsha",
    "bowl_c3",
    "bowl_eb3",
    "bowl_g3",
    "bowl_bb3",
)
TOTEM_IDS = ("totem_theta_shimmer", "totem_crystal_drop", "totem_distant_bowl")


@dataclass(frozen=True)
class Mode:
    ratio: float  # frequency relative to the fundamental
    amp: float  # linear amplitude
    t60: float  # seconds until -60 dB
    beat_hz: float = 0.0  # detuned twin -> slow amplitude beating
    bloom_s: float = 0.0  # >0: partial swells in with this time constant (gong shimmer)
    glide: float = 0.0  # initial relative pitch offset decaying over GLIDE_TAU_S


@dataclass(frozen=True)
class BellSpec:
    sound_id: str
    f0: float
    duration_s: float
    modes: tuple[Mode, ...]
    noise_band: tuple[float, float] = (800.0, 3_000.0)
    noise_level: float = 0.02
    noise_decay_s: float = 0.02
    thump_hz: float = 0.0
    thump_level: float = 0.0
    seed: int = 0
    notes: str = ""
    extra: dict = field(default_factory=dict)


GLIDE_TAU_S = 1.2


def ladder_bowl(sound_id: str, f0: float, seed: int, label: str) -> BellSpec:
    """A warm suede-mallet bowl (the ``bowl_soft`` voice) retuned to ``f0`` for the stage ladder."""
    return BellSpec(
        sound_id=sound_id,
        f0=f0,
        duration_s=14.0,
        modes=(
            Mode(1.000, 1.00, 13.0, beat_hz=0.50),
            Mode(2.770, 0.38, 9.5, beat_hz=1.00),
            Mode(5.150, 0.14, 5.5, beat_hz=1.60),
            Mode(8.080, 0.05, 3.2, beat_hz=2.20),
            Mode(11.70, 0.02, 1.8, beat_hz=2.80),
        ),
        noise_band=(300.0, 1_400.0),
        noise_level=0.010,
        noise_decay_s=0.025,
        seed=seed,
        notes=f"Ladder bowl {label}, {f0} Hz fundamental, warm suede mallet, slow 0.5 Hz beating.",
    )

SPECS: tuple[BellSpec, ...] = (
    BellSpec(
        sound_id="bowl_soft",
        f0=174.0,
        duration_s=15.0,
        modes=(
            Mode(1.000, 1.00, 14.0, beat_hz=0.55),
            Mode(2.770, 0.42, 10.0, beat_hz=1.10),
            Mode(5.150, 0.16, 6.0, beat_hz=1.70),
            Mode(8.080, 0.06, 3.5, beat_hz=2.30),
            Mode(11.70, 0.025, 2.0, beat_hz=3.00),
        ),
        noise_band=(300.0, 1_400.0),
        noise_level=0.010,
        noise_decay_s=0.025,
        seed=11,
        notes="Warm suede-mallet singing bowl, 174 Hz fundamental, slow 0.55 Hz beating.",
    ),
    BellSpec(
        sound_id="bowl_bright",
        f0=329.6,
        duration_s=13.0,
        modes=(
            Mode(1.000, 1.00, 12.0, beat_hz=0.80),
            Mode(2.770, 0.70, 9.0, beat_hz=1.40),
            Mode(5.150, 0.40, 6.0, beat_hz=2.10),
            Mode(8.080, 0.20, 4.0, beat_hz=2.70),
            Mode(11.70, 0.10, 2.5, beat_hz=3.40),
        ),
        noise_band=(1_500.0, 6_000.0),
        noise_level=0.020,
        noise_decay_s=0.012,
        seed=23,
        notes="Hard-mallet bowl, 329.6 Hz (E4), stronger upper partials.",
    ),
    BellSpec(
        sound_id="gong_temple",
        f0=98.0,
        duration_s=16.0,
        modes=(
            Mode(1.000, 1.00, 15.0, beat_hz=0.30, glide=0.010),
            Mode(1.520, 0.55, 13.0, beat_hz=0.45, glide=0.012),
            Mode(2.030, 0.45, 11.0, beat_hz=0.70, glide=0.014),
            Mode(2.470, 0.30, 9.0, beat_hz=0.90, bloom_s=0.35),
            Mode(3.100, 0.26, 8.0, beat_hz=1.20, bloom_s=0.50),
            Mode(3.920, 0.20, 7.0, beat_hz=1.50, bloom_s=0.70),
            Mode(4.600, 0.15, 6.0, beat_hz=1.90, bloom_s=0.90),
            Mode(5.700, 0.10, 5.0, beat_hz=2.40, bloom_s=1.10),
            Mode(6.900, 0.07, 4.0, beat_hz=2.90, bloom_s=1.30),
        ),
        noise_band=(400.0, 2_500.0),
        noise_level=0.012,
        noise_decay_s=0.06,
        thump_hz=55.0,
        thump_level=0.35,
        seed=37,
        notes="Temple gong, 98 Hz, falling pitch glide and blooming upper shimmer.",
    ),
    BellSpec(
        sound_id="chime_wood",
        f0=523.25,
        duration_s=4.0,
        modes=(
            Mode(1.000, 1.00, 2.2, beat_hz=0.0),
            Mode(2.756, 0.35, 0.9),
            Mode(5.404, 0.12, 0.4),
            Mode(8.933, 0.04, 0.2),
        ),
        noise_band=(900.0, 2_400.0),
        noise_level=0.09,
        noise_decay_s=0.010,
        seed=41,
        notes="Hollow wooden/bamboo chime (C5), free-bar mode ratios, quick woody knock.",
    ),
    BellSpec(
        sound_id="bell_tingsha",
        f0=2_350.0,
        duration_s=10.0,
        modes=(
            Mode(1.000, 1.00, 9.0, beat_hz=7.5),
            Mode(1.530, 0.30, 6.0, beat_hz=5.0),
            Mode(2.380, 0.22, 4.5, beat_hz=9.0),
            Mode(4.100, 0.08, 2.5, beat_hz=11.0),
        ),
        noise_band=(3_000.0, 10_000.0),
        noise_level=0.03,
        noise_decay_s=0.006,
        seed=53,
        notes="Tibetan tingsha pair, 2.35 kHz with fast 7.5 Hz beating between the two cymbals.",
    ),
    # Harmonic stage ladder (plan 0003 §2.2): one warm bowl voice at four pitches of a calm
    # C minor pentatonic (C3 · Eb3 · G3 · Bb3), so each stage opening is recognizable by pitch alone.
    *(
        ladder_bowl(sound_id, f0, seed, label)
        for sound_id, f0, seed, label in (
            ("bowl_c3", 130.8, 61, "C3"),
            ("bowl_eb3", 155.6, 67, "Eb3"),
            ("bowl_g3", 196.0, 71, "G3"),
            ("bowl_bb3", 233.1, 73, "Bb3"),
        )
    ),
)


def raised_cosine(n: int) -> np.ndarray:
    """0 -> 1 raised-cosine ramp of ``n`` samples."""
    if n <= 1:
        return np.ones(max(n, 0))
    return 0.5 - 0.5 * np.cos(np.linspace(0.0, np.pi, n))


def band_noise(rng: np.random.Generator, n: int, lo: float, hi: float) -> np.ndarray:
    spectrum = np.fft.rfft(rng.standard_normal(n))
    freqs = np.fft.rfftfreq(n, 1.0 / SAMPLE_RATE)
    spectrum[(freqs < lo) | (freqs > hi)] = 0.0
    out = np.fft.irfft(spectrum, n)
    peak = np.max(np.abs(out))
    return out / peak if peak > 0 else out


def render(spec: BellSpec) -> np.ndarray:
    n = int(spec.duration_s * SAMPLE_RATE)
    t = np.arange(n) / SAMPLE_RATE
    rng = np.random.default_rng(spec.seed)
    out = np.zeros(n)

    for mode in spec.modes:
        freq = spec.f0 * mode.ratio
        if freq >= SAMPLE_RATE / 2 * 0.95:
            continue
        env = np.exp(-LN_1000 * t / mode.t60)
        if mode.bloom_s > 0:
            env *= 1.0 - np.exp(-t / mode.bloom_s)
        # Instantaneous frequency with a decaying glide; integrate to phase.
        inst = freq * (1.0 + mode.glide * np.exp(-t / GLIDE_TAU_S))
        phase = 2 * np.pi * np.cumsum(inst) / SAMPLE_RATE + rng.uniform(0, 2 * np.pi)
        if mode.beat_hz > 0:
            twin_phase = phase + 2 * np.pi * mode.beat_hz * t + rng.uniform(0, 2 * np.pi)
            tone = 0.5 * (np.sin(phase) + np.sin(twin_phase))
        else:
            tone = np.sin(phase)
        out += mode.amp * env * tone

    if spec.noise_level > 0:
        noise = band_noise(rng, n, *spec.noise_band)
        out += spec.noise_level * noise * np.exp(-t / spec.noise_decay_s)

    if spec.thump_level > 0 and spec.thump_hz > 0:
        out += spec.thump_level * np.sin(2 * np.pi * spec.thump_hz * t) * np.exp(-t / 0.12)

    # Click-free attack and a tail that lands exactly on silence.
    attack = int(ATTACK_S * SAMPLE_RATE)
    out[:attack] *= raised_cosine(attack)
    tail = int(TAIL_FADE_S * SAMPLE_RATE)
    out[-tail:] *= raised_cosine(tail)[::-1]
    return normalize(out)


# --- Liminal totems (plan 0002 §3.1) ----------------------------------------------------------
# No mallet noise and no fast attack: each totem swells in and fades out on its own, so a sleeper
# can hear it at whisper level without being startled and without moving to dismiss it.


@dataclass(frozen=True)
class TotemSpec:
    sound_id: str
    duration_s: float
    render: Callable[[np.ndarray], np.ndarray]  # time axis -> raw signal (before edge fades)
    fade_in_s: float
    fade_out_s: float
    notes: str


def _partial(t: np.ndarray, freq: float, beat_hz: float = 0.0, phase: float = 0.0) -> np.ndarray:
    base = 2 * np.pi * freq * t + phase
    if beat_hz <= 0:
        return np.sin(base)
    return 0.5 * (np.sin(base) + np.sin(base + 2 * np.pi * beat_hz * t + 1.3))


def _theta_shimmer(t: np.ndarray) -> np.ndarray:
    # Warm 256 + 384 Hz fifth under a gentle 5 Hz theta tremolo (depth 35 %, never to silence).
    tone = _partial(t, 256.0, beat_hz=0.4) + 0.6 * _partial(t, 384.0, beat_hz=0.6, phase=0.7)
    tone += 0.12 * _partial(t, 512.0, beat_hz=0.9, phase=1.9)
    theta = 1.0 - 0.35 * (0.5 - 0.5 * np.cos(2 * np.pi * 5.0 * t))
    return tone * theta


def _glass_voice(t: np.ndarray, start_s: float, freq: float) -> np.ndarray:
    local = np.clip(t - start_s, 0.0, None)
    attack = np.clip(local / 0.020, 0.0, 1.0)
    attack = 0.5 - 0.5 * np.cos(np.pi * attack)  # smooth 20 ms raised-cosine attack, no click
    tail = np.exp(-LN_1000 * local / 3.2)  # airy exponential tail
    tone = _partial(local, freq, beat_hz=1.1) + 0.12 * _partial(local, freq * 2.0, beat_hz=2.3, phase=2.1)
    return np.where(t >= start_s, attack * tail * tone, 0.0)


def _crystal_drop(t: np.ndarray) -> np.ndarray:
    # A soft glassy 528 Hz voice, answered by its 792 Hz fifth 600 ms later.
    return _glass_voice(t, 0.0, 528.0) + 0.7 * _glass_voice(t, 0.6, 792.0)


def _distant_bowl(t: np.ndarray) -> np.ndarray:
    # 174 Hz bowl heard from far away: a 2 s swell, one soft 2.71x overtone, no strike noise.
    swell = 1.0 - np.exp(-t / 0.67)  # ~95 % after 2 s
    decay = np.exp(-LN_1000 * t / 9.0)
    tone = _partial(t, 174.0, beat_hz=0.5) + 0.22 * _partial(t, 174.0 * 2.71, beat_hz=1.0, phase=0.4)
    return swell * decay * tone


TOTEMS: tuple[TotemSpec, ...] = (
    TotemSpec("totem_theta_shimmer", 4.8, _theta_shimmer, fade_in_s=1.8, fade_out_s=1.5,
              notes="Warm 256 + 384 Hz fifth, 5 Hz theta shimmer, 1.8 s fade-in, 1.5 s fade-out."),
    TotemSpec("totem_crystal_drop", 4.0, _crystal_drop, fade_in_s=0.0, fade_out_s=0.8,
              notes="Soft glassy 528 Hz then 792 Hz voice 600 ms later, 20 ms attack, airy tail."),
    TotemSpec("totem_distant_bowl", 5.5, _distant_bowl, fade_in_s=0.0, fade_out_s=1.2,
              notes="174 Hz + 2.71x overtone, 2 s slow swell, no mallet noise."),
)


def render_totem(spec: TotemSpec) -> np.ndarray:
    n = int(spec.duration_s * SAMPLE_RATE)
    t = np.arange(n) / SAMPLE_RATE
    out = spec.render(t)
    fade_in = int(max(spec.fade_in_s, ATTACK_S) * SAMPLE_RATE)
    out[:fade_in] *= raised_cosine(fade_in)
    fade_out = int(spec.fade_out_s * SAMPLE_RATE)
    out[-fade_out:] *= raised_cosine(fade_out)[::-1]
    return normalize(out)


# Resonance Carry v1. Preserve the ladder spectrum without mallet noise, beating or glide.
CARRIES = tuple(replace(s, sound_id="carry_v1_" + s.sound_id, duration_s=2.8,
                        notes="Strike-free " + s.sound_id) for s in SPECS[-4:])


def render_carry(spec: BellSpec) -> np.ndarray:
    envelope = np.concatenate((raised_cosine(38400), np.ones(19200), raised_cosine(76800)[::-1]))
    phase = np.arange(len(envelope)) * (2 * np.pi * spec.f0 / SAMPLE_RATE)
    voice = sum(m.amp * np.sin(phase * m.ratio) for m in spec.modes)
    return normalize(voice * envelope)


def normalize(signal: np.ndarray) -> np.ndarray:
    head = signal[: 2 * SAMPLE_RATE]
    rms = np.sqrt(np.mean(head**2))
    gain = 10 ** (TARGET_RMS_DBFS / 20) / rms if rms > 0 else 1.0
    signal = signal * gain
    ceiling = 10 ** (PEAK_CEILING_DBFS / 20)
    peak = np.max(np.abs(signal))
    if peak > ceiling:
        signal *= ceiling / peak
    return signal


def to_pcm16(signal: np.ndarray) -> bytes:
    return (np.clip(signal, -1.0, 1.0) * 32767.0).round().astype("<i2").tobytes()


def write_wav(path: Path, signal: np.ndarray) -> None:
    with wave.open(str(path), "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(SAMPLE_RATE)
        wav.writeframes(to_pcm16(signal))


def has_libopus() -> bool:
    ffmpeg = shutil.which("ffmpeg")
    if ffmpeg is None:
        return False
    result = subprocess.run([ffmpeg, "-hide_banner", "-encoders"], capture_output=True, text=True, check=False)
    return "libopus" in result.stdout


def encode_ogg(wav_path: Path, ogg_path: Path) -> None:
    subprocess.run(
        [
            "ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
            "-i", str(wav_path),
            "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
            "-c:a", "libopus", "-b:a", "96k", "-ac", "1", "-ar", str(SAMPLE_RATE),
            str(ogg_path),
        ],
        check=True,
    )


def clean(out_dir: Path, sound_id: str) -> None:
    for existing in out_dir.glob(f"{sound_id}.*"):
        existing.unlink()


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="output directory (default: core/audio res/raw)")
    parser.add_argument("--wav", action="store_true", help="force 16-bit .wav output even if ffmpeg is available")
    parser.add_argument("--only", nargs="+", metavar="ID", help="render only these sound IDs")
    args = parser.parse_args()

    assert tuple(s.sound_id for s in SPECS) == BELL_IDS, "SPECS must cover BellCatalog IDs in order"
    assert tuple(s.sound_id for s in TOTEMS) == TOTEM_IDS, "TOTEMS must cover BellCatalog totem IDs in order"
    args.out.mkdir(parents=True, exist_ok=True)
    use_ogg = not args.wav and has_libopus()

    jobs = [(spec, lambda spec=spec: render(spec)) for spec in SPECS]
    jobs += [(spec, lambda spec=spec: render_totem(spec)) for spec in TOTEMS]
    jobs += [(spec, lambda spec=spec: render_carry(spec)) for spec in CARRIES]
    if args.only:
        unknown = set(args.only) - {spec.sound_id for spec, _ in jobs}
        assert not unknown, f"unknown sound IDs: {sorted(unknown)}"
        jobs = [(spec, make) for spec, make in jobs if spec.sound_id in args.only]
    with tempfile.TemporaryDirectory() as tmp:
        for spec, make in jobs:
            signal = make()
            clean(args.out, spec.sound_id)
            if use_ogg and spec not in CARRIES:
                wav_tmp = Path(tmp) / f"{spec.sound_id}.wav"
                write_wav(wav_tmp, signal)
                target = args.out / f"{spec.sound_id}.ogg"
                encode_ogg(wav_tmp, target)
            else:
                target = args.out / f"{spec.sound_id}.wav"
                write_wav(target, signal)
            print(f"{target.relative_to(REPO_ROOT) if target.is_relative_to(REPO_ROOT) else target}"
                  f"  {spec.duration_s:>5.1f} s  {target.stat().st_size / 1024:>6.1f} KiB  {spec.notes}")


if __name__ == "__main__":
    main()
