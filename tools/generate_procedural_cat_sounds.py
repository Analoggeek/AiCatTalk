#!/usr/bin/env python3
"""
Cat Talk AI — procedural cat-vocalisation synthesiser.

WHY THIS EXISTS
---------------
The repository must ship with *playable* audio so the app works out of the box,
and it must not embed unlicensed third-party recordings. This script synthesises
cat-like vocalisations from first principles (formant-shaped harmonic stacks,
purr modulation, noise bursts) and writes standard WAV files. They are clearly
labelled as synthesized — the app never claims they are genuine recordings.

You can replace any file with a properly licensed real recording of the same
name; the catalog only cares about filenames. See docs/AUDIO_LICENSING.md.

USAGE
    python3 tools/generate_procedural_cat_sounds.py            # default output
    python3 tools/generate_procedural_cat_sounds.py --out DIR

Requires only the Python standard library (wave, math, random, struct).
"""

from __future__ import annotations

import argparse
import math
import os
import random
import struct
import wave

SR = 22050  # plenty for feline vocalisations; keeps APK small and assets natural


# ----------------------------------------------------------------------------
# Core building blocks
# ----------------------------------------------------------------------------
def adsr(n: int, attack=0.02, decay=0.15, sustain=0.7, release=0.35):
    """Amplitude envelope over n samples (times in fractions of the clip)."""
    a = max(1, int(n * attack))
    d = max(1, int(n * decay))
    s = max(1, int(n * sustain))
    r = max(1, int(n * (1 - attack - decay - sustain)))
    env = [0.0] * n
    for i in range(n):
        if i < a:
            env[i] = i / a
        elif i < a + d:
            env[i] = 1.0 - 0.3 * (i - a) / d
        elif i < a + d + s:
            env[i] = 0.7
        elif i < a + d + s + r:
            env[i] = 0.7 * (1 - (i - a - d - s) / r)
        else:
            env[i] = 0.0
    return env


def formant_gain(freq: float, formants):
    """Sum of Gaussian responses around formant centre frequencies."""
    g = 0.0
    for (fc, bw, amp) in formants:
        g += amp * math.exp(-((freq - fc) ** 2) / (2 * bw ** 2))
    return g


def meow(duration=0.85, f0_start=430, f0_peak=700, f0_end=390,
         formants=((860, 190, 1.0), (1500, 260, 0.55), (2700, 400, 0.28)),
         roughness=0.004, breath=0.012, seed=0, vib_hz=5.5, vib_depth=0.015):
    """A meow: pitch glides up then down through two formants, with breath noise."""
    rng = random.Random(seed)
    n = int(SR * duration)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / n
        # pitch contour: rise to 35 % then fall
        if t < 0.35:
            f0 = f0_start + (f0_peak - f0_start) * (t / 0.35)
        else:
            f0 = f0_peak + (f0_end - f0_peak) * ((t - 0.35) / 0.65)
        # slight vibrato
        f0 *= 1.0 + vib_depth * math.sin(2 * math.pi * vib_hz * i / SR)
        phase += 2 * math.pi * f0 / SR
        sample = 0.0
        for h in range(1, 22):
            freq = f0 * h
            if freq > SR / 2:
                break
            amp = formant_gain(freq, formants) / (h ** 0.6)
            sample += amp * math.sin(phase * h)
        # breath noise weighted towards high formants
        sample += breath * (rng.random() * 2 - 1) * (0.4 + 0.6 * t)
        out[i] = sample
    env = adsr(n, attack=0.08, decay=0.18, sustain=0.5, release=0.32)
    return [out[i] * env[i] for i in range(n)]


def chirp(duration=0.16, f0=900, f1=1500, seed=0):
    """Short excited chirp/trill burst."""
    rng = random.Random(seed)
    n = int(SR * duration)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / n
        f = f0 + (f1 - f0) * t
        f *= 1.0 + 0.04 * math.sin(2 * math.pi * 28 * i / SR)
        phase += 2 * math.pi * f / SR
        out[i] = math.sin(phase) + 0.35 * math.sin(2 * phase) + 0.05 * (rng.random() * 2 - 1)
    env = adsr(n, attack=0.1, decay=0.2, sustain=0.4, release=0.5)
    return [out[i] * env[i] for i in range(n)]


def trill(duration=0.55, f0=620, seed=0):
    """Rolled 'brrr' — amplitude modulation at ~26 Hz over a rising tone."""
    rng = random.Random(seed)
    n = int(SR * duration)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / n
        f = f0 * (1.0 + 0.18 * t)
        phase += 2 * math.pi * f / SR
        mod = 0.55 + 0.45 * math.sin(2 * math.pi * 26 * i / SR)
        tone = math.sin(phase) + 0.4 * math.sin(2 * phase) + 0.2 * math.sin(3 * phase)
        out[i] = tone * mod + 0.02 * (rng.random() * 2 - 1)
    env = adsr(n, attack=0.06, decay=0.1, sustain=0.7, release=0.2)
    return [out[i] * env[i] for i in range(n)]


def purr(duration=3.0, base_hz=26.5, seed=0):
    """Purr: low noise-ish pulse train through a low-pass-like harmonic stack."""
    rng = random.Random(seed)
    n = int(SR * duration)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        # in-breath/out-breath slow modulation
        slow = 0.75 + 0.25 * math.sin(2 * math.pi * 0.55 * t)
        # pulse train at purr frequency, softened
        pulse = math.exp(-6.0 * ((t * base_hz) % 1.0))
        body = 0.55 * math.sin(2 * math.pi * 92 * t) + 0.25 * math.sin(2 * math.pi * 184 * t)
        noise = (rng.random() * 2 - 1) * 0.18
        out[i] = (body + noise) * pulse * slow
    env = adsr(n, attack=0.05, decay=0.05, sustain=0.85, release=0.12)
    return [out[i] * env[i] for i in range(n)]


def hiss(duration=1.1, seed=0):
    """Broadband hiss via filtered noise with a slight band emphasis."""
    rng = random.Random(seed)
    n = int(SR * duration)
    out = [0.0] * n
    prev = 0.0
    for i in range(n):
        white = rng.random() * 2 - 1
        prev = 0.72 * prev + 0.28 * white           # simple low-pass
        bright = white - prev                        # band-limited residual
        out[i] = 0.7 * bright + 0.3 * prev
    env = adsr(n, attack=0.03, decay=0.1, sustain=0.6, release=0.3)
    return [out[i] * env[i] for i in range(n)]


def mix(*parts):
    n = max(len(p) for p in parts)
    out = [0.0] * n
    for p in parts:
        for i, v in enumerate(p):
            out[i] += v
    return out


def concat(*parts):
    out = []
    for p in parts:
        out.extend(p)
    return out


def silence(seconds=0.12):
    return [0.0] * int(SR * seconds)


def normalize(samples, peak=0.86):
    mx = max((abs(s) for s in samples), default=0.0)
    if mx < 1e-9:
        return samples
    g = peak / mx
    return [s * g for s in samples]


def soft_clip(samples, drive=1.0):
    return [math.tanh(s * drive) * 0.92 for s in samples]


def fade(samples, ms=8):
    n = int(SR * ms / 1000)
    out = list(samples)
    for i in range(min(n, len(out) // 2)):
        k = i / n
        out[i] *= k
        out[-1 - i] *= k
    return out


def write_wav(path, samples):
    samples = fade(normalize(soft_clip(samples)))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with wave.open(path, "w") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        frames = bytearray()
        for s in samples:
            v = int(max(-1.0, min(1.0, s)) * 32767)
            frames += struct.pack("<h", v)
        w.writeframes(bytes(frames))
    print(f"  wrote {path} ({len(samples)/SR:.2f}s)")


# ----------------------------------------------------------------------------
# The catalogue (filenames must match core/audio/.../CatSoundCatalog.kt)
# ----------------------------------------------------------------------------
def build(out_dir: str):
    rng = random.Random(20241204)
    plans = {
        "meow_short_1.wav": lambda: meow(0.55, 480, 720, 430, seed=rng.randint(0, 9999)),
        "meow_short_2.wav": lambda: meow(0.50, 520, 760, 500, breath=0.02, seed=rng.randint(0, 9999)),
        "meow_long_1.wav": lambda: meow(1.45, 400, 690, 360, seed=rng.randint(0, 9999)),
        "meow_long_2.wav": lambda: meow(1.6, 380, 640, 330, seed=rng.randint(0, 9999)),
        "kitten_1.wav": lambda: meow(0.42, 700, 1050, 680,
                                     formants=((1100, 220, 1.0), (2100, 320, 0.5)), seed=rng.randint(0, 9999)),
        "kitten_2.wav": lambda: meow(0.36, 760, 1120, 720,
                                     formants=((1200, 240, 1.0), (2300, 340, 0.45)), seed=rng.randint(0, 9999)),
        "greeting_1.wav": lambda: concat(meow(0.6, 450, 700, 420, seed=rng.randint(0, 9999)),
                                         silence(0.08),
                                         purr(0.6, seed=rng.randint(0, 9999))),
        "greeting_2.wav": lambda: meow(0.72, 500, 740, 470, seed=rng.randint(0, 9999)),
        "attention_1.wav": lambda: meow(0.65, 460, 780, 440, seed=rng.randint(0, 9999)),
        "attention_2.wav": lambda: concat(meow(0.55, 470, 800, 450, seed=rng.randint(0, 9999)),
                                          silence(0.10),
                                          meow(0.55, 480, 810, 460, seed=rng.randint(0, 9999))),
        "chirp_1.wav": lambda: concat(chirp(0.14, 900, 1500, seed=rng.randint(0, 9999)), silence(0.05),
                                      chirp(0.13, 950, 1600, seed=rng.randint(0, 9999))),
        # Short, sparse, high chatter: gaps longer than the sounds themselves, so
        # the burst-density feature reads "many brief events", as real chatter does.
        "chirp_2.wav": lambda: concat(*[concat(chirp(0.07, 1200, 1800, seed=rng.randint(0, 9999)), silence(0.09))
                                        for _ in range(3)]),
        "playful_1.wav": lambda: meow(0.45, 560, 900, 700, seed=rng.randint(0, 9999)),
        "trill_1.wav": lambda: concat(trill(0.45, 640, seed=rng.randint(0, 9999)), silence(0.06),
                                      purr(0.5, seed=rng.randint(0, 9999))),
        "trill_2.wav": lambda: trill(0.6, 600, seed=rng.randint(0, 9999)),
        "purr_soft_1.wav": lambda: purr(2.8, 24.0, seed=rng.randint(0, 9999)),
        "purr_happy_1.wav": lambda: purr(3.0, 29.0, seed=rng.randint(0, 9999)),
        "relax_1.wav": lambda: purr(4.0, 21.0, seed=rng.randint(0, 9999)),
        # Distress: high, tense, bright and sustained — the acoustic profile of a
        # cat that is unsettled. Deliberately NOT a soft mid-range meow.
        "distress_1.wav": lambda: concat(
            meow(0.85, 880, 1250, 900, breath=0.035,
                 formants=((1900, 260, 1.0), (3200, 420, 0.7), (4600, 520, 0.35)),
                 vib_hz=8.0, vib_depth=0.035, seed=rng.randint(0, 9999)),
            silence(0.05),
            meow(0.8, 900, 1280, 920, breath=0.04,
                 formants=((1950, 260, 1.0), (3250, 420, 0.7), (4650, 520, 0.35)),
                 vib_hz=8.0, vib_depth=0.035, seed=rng.randint(0, 9999))),
    }
    print(f"Generating {len(plans)} procedural cat vocalisations → {out_dir}")
    for name, fn in plans.items():
        write_wav(os.path.join(out_dir, name), fn())
    print("Done. These are synthesized approximations, not real cat recordings.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default=os.path.join("app", "src", "main", "assets", "cat_sounds"))
    args = parser.parse_args()
    build(args.out)
