#!/usr/bin/env python3
"""Synthesize the alert chime: app/src/main/res/raw/alert_chime.wav.

The one bundled alert sound (AlertSound.CHIME). Android plays it from
res/raw through its own notification channel; iOS bundles the same file
(iosApp/project.yml points at Android's copy) and posts it by name.

It is made here, from sine waves, so it is ours to ship in an open-source
app: no sample, no sound library, no license to carry. Dedicated to the
public domain (CC0 1.0).

Two soft bell notes a fifth apart, G5 then D6, about 1.4 s: short enough
to stay polite, distinct from the phone's own tones. Deterministic: the
same script writes the same bytes, so rerunning it shows whether the file
in the tree is the one it makes.

Usage: python3 scripts/sounds/make-chime.py [output.wav]
"""

import math
import struct
import sys
import wave

RATE = 44100  # Hz; both platforms play 16-bit linear PCM WAV
LENGTH = 1.4  # seconds
PEAK = 0.7  # about -3 dBFS, headroom against clipping on phone speakers
FADE = 0.05  # seconds of fade at the end, so it never stops on a click

# (start in seconds, fundamental in Hz)
NOTES = [(0.0, 783.99), (0.18, 1174.66)]

# (frequency ratio, amplitude, how much faster than the fundamental it
# decays). The slightly stretched top partial gives the bell its shimmer;
# the higher ones die first, so each note mellows as it rings.
PARTIALS = [(1.0, 1.0, 1.0), (2.0, 0.25, 1.6), (3.0, 0.08, 2.2), (4.2, 0.04, 3.0)]

ATTACK = 0.004  # seconds; a soft strike rather than a click
DECAY = 0.45  # seconds, the fundamental's time constant


def sample(t: float) -> float:
    total = 0.0
    for start, freq in NOTES:
        local = t - start
        if local < 0:
            continue
        strike = min(1.0, local / ATTACK)
        for ratio, amp, speed in PARTIALS:
            ring = math.exp(-local * speed / DECAY)
            total += amp * strike * ring * math.sin(2 * math.pi * freq * ratio * local)
    return total


def main() -> None:
    out = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/res/raw/alert_chime.wav"
    count = int(RATE * LENGTH)
    raw = [sample(i / RATE) for i in range(count)]
    scale = PEAK / max(abs(v) for v in raw)
    fade_from = count - int(RATE * FADE)
    frames = bytearray()
    for i, v in enumerate(raw):
        if i >= fade_from:
            v *= (count - 1 - i) / (count - 1 - fade_from)
        frames += struct.pack("<h", round(v * scale * 32767))
    with wave.open(out, "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(RATE)
        f.writeframes(bytes(frames))
    print(f"wrote {out}: {count / RATE:.2f} s, {len(frames)} bytes of audio")


if __name__ == "__main__":
    main()
