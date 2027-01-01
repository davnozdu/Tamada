#!/usr/bin/env python3
"""Synthesizes Tamada's built-in sound effects, so they carry nobody's copyright.

Usage: python3 tools/make_sfx.py            (needs only Python and ffmpeg)
Writes app/src/main/res/raw/sfx_*.m4a; the same seed always gives the same sounds.
"""
import math
import random
import struct
import subprocess
import tempfile
import wave
from pathlib import Path

RATE = 32_000
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"
TAU = 2 * math.pi


def silence(seconds):
    return [0.0] * int(RATE * seconds)


def add(track, sound, at=0.0, gain=1.0):
    start = int(at * RATE)
    for i, v in enumerate(sound[: max(0, len(track) - start)]):
        track[start + i] += v * gain


def struck(partials, seconds, attack=0.002):
    """A struck body: [(frequency, loudness, seconds to fade by 60 dB)]."""
    n = int(RATE * seconds)
    out = [0.0] * n
    for freq, amp, fade in partials:
        k = -6.9 / (fade * RATE)
        w = TAU * freq / RATE
        for i in range(n):
            out[i] += amp * math.exp(k * i) * math.sin(w * i)
    a = max(1, int(attack * RATE))
    for i in range(min(a, n)):
        out[i] *= i / a
    return out


def noise(rng, seconds, fade, low, high):
    """Band-limited noise burst (two one-pole filters) that fades by 60 dB in [fade] seconds."""
    n = int(RATE * seconds)
    a_hi = 1 - math.exp(-TAU * high / RATE)
    a_lo = 1 - math.exp(-TAU * low / RATE)
    hi = lo = 0.0
    k = -6.9 / (fade * RATE)
    out = []
    for i in range(n):
        hi += a_hi * (rng.uniform(-1, 1) - hi)
        lo += a_lo * (hi - lo)
        out.append((hi - lo) * math.exp(k * i))
    return out


def brass(freq, seconds):
    """Harmonics that open up after the attack and close with the note, like a trumpet."""
    n = int(RATE * seconds)
    out = [0.0] * n
    for h in range(1, 13):
        if freq * h > RATE * 0.45:
            break
        w = TAU * freq * h / RATE
        for i in range(n):
            t = i / RATE
            level = min(1.0, t / 0.03) * min(1.0, (seconds - t) / 0.06)
            bright = 0.35 + 0.5 * min(1.0, t / 0.08)
            vibrato = 0.004 * h * freq / 440 * math.sin(TAU * 5.5 * t) * min(1.0, t / 0.3) * 20
            out[i] += level * bright ** (h - 1) / (1 + 0.15 * h) * math.sin(w * i + vibrato)
    return out


def glass_clink(rng):
    track = silence(1.3)
    for base, at, gain in ((1810, 0.0, 1.0), (2140, 0.035, 0.8), (1810, 0.16, 0.25)):
        glass = struck([(base, 1, 1.1), (base * 2.31, 0.6, 0.7), (base * 4.12, 0.35, 0.35), (base * 6.3, 0.2, 0.15)], 1.1, 0.0008)
        add(track, glass, at, gain)
        add(track, noise(rng, 0.01, 0.006, 3000, 12000), at, 1.5 * gain)
    return track


def bell(rng):
    f = 932.0
    return struck([(f * 0.5, 0.35, 1.9), (f, 1, 1.7), (f * 1.19, 0.5, 1.3), (f * 1.5, 0.3, 1.1),
                   (f * 2, 0.55, 1.0), (f * 2.74, 0.3, 0.6), (f * 4.1, 0.15, 0.3)], 1.6)


def magic_chime(rng):
    track = silence(1.7)
    notes = [1046.5, 1174.7, 1318.5, 1568.0, 1760.0, 2093.0, 2349.3, 2637.0, 3136.0, 3520.0, 4186.0]
    for i, f in enumerate(notes):
        add(track, struck([(f, 1, 0.9), (f * 2.76, 0.25, 0.3)], 0.9), 0.055 * i, 0.8 - 0.03 * i)
    return track


def fanfare(rng):
    track = silence(1.75)
    for at, length, chord in ((0.0, 0.13, (392.0,)), (0.16, 0.13, (392.0,)), (0.32, 0.13, (392.0,)),
                              (0.48, 0.3, (523.3, 659.3)), (0.82, 0.13, (392.0, 523.3)), (0.98, 0.72, (523.3, 659.3, 784.0))):
        for f in chord:
            add(track, brass(f, length), at, 1 / math.sqrt(len(chord)))
    return track


def snare(rng, loud):
    hit = noise(rng, 0.12, 0.13, 900, 9000)
    add(hit, struck([(190, 0.5, 0.09), (285, 0.3, 0.07)], 0.1), 0, 1)
    return [v * loud for v in hit]


def crash(rng, seconds):
    out = noise(rng, seconds, seconds * 1.1, 3500, 14000)
    add(out, struck([(3170, 0.05, 0.9), (4410, 0.05, 0.8), (5730, 0.04, 0.7)], seconds), 0, 1)
    return out


def drumroll(rng):
    track = silence(2.1)
    t = 0.0
    while t < 1.45:
        add(track, snare(rng, (0.25 + 0.6 * t / 1.45) * rng.uniform(0.85, 1.1)), t)
        t += 0.034 * rng.uniform(0.93, 1.07)
    add(track, snare(rng, 1.5), 1.5)
    add(track, struck([(70, 1.2, 0.3), (105, 0.5, 0.2)], 0.3), 1.5)
    add(track, crash(rng, 0.6), 1.5, 0.9)
    return track


def rimshot(rng):
    """«Ba-dum-tss»: the classic mark of a joke; synthesized laughter only frightens people."""
    track = silence(1.35)
    add(track, struck([(165, 1, 0.16), (247, 0.4, 0.1)], 0.18), 0.0, 1.1)
    add(track, struck([(120, 1, 0.18), (181, 0.4, 0.1)], 0.2), 0.17, 1.2)
    add(track, noise(rng, 0.03, 0.02, 1500, 8000), 0.0, 0.5)
    add(track, noise(rng, 0.03, 0.02, 1500, 8000), 0.17, 0.5)
    add(track, struck([(70, 1, 0.2)], 0.2), 0.42, 0.9)
    add(track, crash(rng, 0.9), 0.42, 1.0)
    return track


def timer_tick(rng):
    track = silence(1.15)
    for at, f in ((0.0, 2300), (0.5, 1750), (1.0, 2300)):
        add(track, struck([(f, 1, 0.045), (f * 1.52, 0.5, 0.03)], 0.06, 0.0005), at)
        add(track, noise(rng, 0.006, 0.004, 2000, 9000), at, 0.6)
    return track


def clapping(rng, seconds, people):
    track = silence(seconds)
    for _ in range(people):
        low = rng.uniform(700, 1400)
        claps = [noise(rng, 0.03, rng.uniform(0.018, 0.035), low, low * 2.4) for _ in range(3)]
        loud, rate = rng.uniform(0.25, 1.0), rng.uniform(0.17, 0.27)
        t = rng.uniform(0, 0.35)
        while t < seconds:
            add(track, rng.choice(claps), t, loud * rng.uniform(0.7, 1.1))
            t += rate * rng.uniform(0.9, 1.1)
    n = len(track)
    return [v * min(1.0, 0.35 + i / (0.3 * RATE)) * min(1.0, (n - i) / (0.7 * RATE)) for i, v in enumerate(track)]


def applause(rng):
    return clapping(rng, 2.2, 45)


def whistle(seconds, f0, f1):
    n = int(seconds * RATE)
    phase, out = 0.0, []
    for i in range(n):
        x = i / n
        phase += TAU * (f0 + (f1 - f0) * math.sin(x * math.pi / 2)) / RATE
        out.append(math.sin(phase) * min(1, x * 12) * min(1, (1 - x) * 6))
    return out


def cheers(rng):
    track = clapping(rng, 2.5, 50)
    loud = max(map(abs, track))
    for at, f0, f1 in ((0.15, 1500, 2500), (0.5, 1700, 2300), (0.62, 2300, 2900), (1.1, 1500, 2700)):
        add(track, whistle(0.4, f0, f1), at, 0.3 * loud)
    return track


def correct(rng):
    track = silence(0.95)
    for at, f in ((0.0, 1318.5), (0.13, 1975.5)):
        add(track, struck([(f, 1, 0.75), (f * 2, 0.3, 0.4), (f * 3, 0.1, 0.2)], 0.8), at)
    return track


def wrong(rng):
    track = silence(0.7)
    for at, f, length in ((0.0, 185.0, 0.2), (0.25, 139.0, 0.4)):
        add(track, brass(f, length), at)
    return track


SOUNDS = {
    "fanfare": fanfare, "glass_clink": glass_clink, "drumroll": drumroll, "bell": bell, "magic_chime": magic_chime,
    "timer_tick": timer_tick, "applause": applause, "laughter": rimshot, "cheers": cheers, "correct": correct, "wrong": wrong,
}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        for name, make in SOUNDS.items():
            track = make(random.Random(name))
            fade = int(0.02 * RATE)
            for i in range(fade):
                track[-1 - i] *= i / fade
            # Soft limiting: a party is noisy, and one loud hit must not push everything else down.
            peak = max(abs(v) for v in track)
            track = [math.tanh(2.2 * v / peak) for v in track]
            peak = max(abs(v) for v in track)
            rms = math.sqrt(sum(v * v for v in track) / len(track))
            gain = min(0.8 / peak, 0.25 / rms)
            pcm = struct.pack(f"<{len(track)}h", *(int(v * gain * 32767) for v in track))
            wav = Path(tmp) / f"{name}.wav"
            with wave.open(str(wav), "wb") as w:
                w.setnchannels(1), w.setsampwidth(2), w.setframerate(RATE)
                w.writeframes(pcm)
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(wav), "-c:a", "aac", "-b:a", "96k",
                            "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
                            str(OUT / f"sfx_{name}.m4a")], check=True)
            print(f"{name}: {len(track) / RATE:.2f} s")


if __name__ == "__main__":
    main()
