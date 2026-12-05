#!/usr/bin/env python3
"""Generate short, pleasant, royalty-free WAV sound effects for the chess app.

Uses only the Python standard library (wave, math, struct, random, os).
Output: 22050 Hz, mono, 16-bit PCM WAV files in app/src/main/res/raw/.

Every sound is built from smooth sine partials with a raised-cosine attack,
an exponential decay, and a short fade-out so there are no audible clicks.
"""

import math
import os
import random
import struct
import wave

SAMPLE_RATE = 22050  # Hz
OUTPUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app", "src", "main", "res", "raw",
)


def envelope(t, attack, decay, total, release=0.006):
    """Smooth amplitude envelope: cosine attack -> exponential decay -> fade-out."""
    # Raised-cosine attack: starts exactly at 0.0, reaches 1.0 smoothly.
    if attack <= 0.0:
        a = 1.0
    elif t <= 0.0:
        a = 0.0
    elif t >= attack:
        a = 1.0
    else:
        a = 0.5 - 0.5 * math.cos(math.pi * t / attack)

    # Exponential decay begins once the attack is finished.
    d = math.exp(-max(0.0, t - attack) / decay) if decay > 0.0 else 1.0

    # Final fade to zero prevents a click at the end of the sample.
    if t > total - release:
        r = max(0.0, (total - t) / release)
    else:
        r = 1.0

    return a * d * r


def add_tone(buffer, start, duration, freq, amplitude, attack=0.004,
             decay=0.08, harmonics=()):
    """Add one decaying sine tone (with optional harmonic partials) to buffer.

    harmonics is a sequence of (frequency_multiplier, amplitude) pairs.
    """
    phase = random.uniform(0.0, 2.0 * math.pi)
    start_idx = int(round(start * SAMPLE_RATE))
    n = int(round(duration * SAMPLE_RATE))
    partials = [(freq, 1.0)] + [(freq * mult, amp) for mult, amp in harmonics]

    for i in range(n):
        idx = start_idx + i
        if idx >= len(buffer):
            break
        t = i / SAMPLE_RATE
        env = envelope(t, attack, decay, duration)
        value = 0.0
        for p_freq, p_amp in partials:
            value += p_amp * math.sin(2.0 * math.pi * p_freq * t + phase)
        buffer[idx] += amplitude * env * value


def make_move():
    """Short, soft wood-like click: two sine partials, very quick decay."""
    buf = [0.0] * int(0.12 * SAMPLE_RATE)
    add_tone(buf, 0.0, 0.12, 740.0, 0.95, attack=0.002, decay=0.022,
             harmonics=[(2.01, 0.35)])
    return buf


def make_capture():
    """Slightly deeper, soft two-tone thud."""
    buf = [0.0] * int(0.28 * SAMPLE_RATE)
    add_tone(buf, 0.0, 0.28, 146.83, 1.0, attack=0.003, decay=0.075,
             harmonics=[(2.0, 0.18)])
    add_tone(buf, 0.0, 0.26, 220.0, 0.55, attack=0.004, decay=0.065,
             harmonics=[(2.0, 0.12)])
    return buf


def make_check():
    """Bright two-note chime (G5 then C6)."""
    buf = [0.0] * int(0.42 * SAMPLE_RATE)
    add_tone(buf, 0.0, 0.30, 783.99, 0.9, attack=0.005, decay=0.10,
             harmonics=[(2.0, 0.25), (3.0, 0.08)])
    add_tone(buf, 0.12, 0.30, 1046.50, 0.9, attack=0.005, decay=0.11,
             harmonics=[(2.0, 0.22), (3.0, 0.06)])
    return buf


def make_endgame():
    """Short C-major triad arpeggio with an added upper octave."""
    buf = [0.0] * int(0.47 * SAMPLE_RATE)
    notes = (523.25, 659.25, 783.99, 1046.50)  # C5, E5, G5, C6
    for i, freq in enumerate(notes):
        add_tone(buf, i * 0.07, 0.26, freq, 0.85, attack=0.005, decay=0.10,
                 harmonics=[(2.0, 0.16)])
    return buf


def make_select():
    """Very short, soft tick."""
    buf = [0.0] * int(0.07 * SAMPLE_RATE)
    add_tone(buf, 0.0, 0.07, 1000.0, 0.6, attack=0.0015, decay=0.012,
             harmonics=[(1.5, 0.2)])
    return buf


def write_wav(filename, samples):
    """Normalize and write samples as a 22050 Hz mono 16-bit PCM WAV file."""
    # Guarantee a hard zero at both edges for click-free playback.
    if samples:
        samples[0] = 0.0
        samples[-1] = 0.0

    peak = max((abs(s) for s in samples), default=0.0)
    scale = (0.70 * 32767.0) / peak if peak > 0.0 else 0.0

    path = os.path.join(OUTPUT_DIR, filename)
    with wave.open(path, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)  # 16-bit PCM
        wav.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            value = int(round(s * scale))
            value = max(-32768, min(32767, value))
            frames.extend(struct.pack("<h", value))
        wav.writeframes(bytes(frames))


def main():
    os.makedirs(OUTPUT_DIR, exist_ok=True)
    sounds = (
        ("move.wav", make_move()),
        ("capture.wav", make_capture()),
        ("check.wav", make_check()),
        ("endgame.wav", make_endgame()),
        ("select.wav", make_select()),
    )
    for filename, samples in sounds:
        write_wav(filename, samples)
        path = os.path.join(OUTPUT_DIR, filename)
        print("created %s (%d bytes, %.3f s)" % (
            path, os.path.getsize(path), len(samples) / SAMPLE_RATE))


if __name__ == "__main__":
    main()
