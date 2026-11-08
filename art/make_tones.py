"""Synthesises the app's soft notification chime (original sound, no third-party audio):
one gentle strike of a small bell, warm and quiet, ringing out over ~2.5 s."""
import math
import struct
import sys
import wave

RATE = 44100
out = sys.argv[1]

LENGTH = 2.6
FREQ = 659.25  # E5: high enough to be clear, low enough to stay soft
# (ratio, amplitude, decay seconds): mostly the fundamental, a touch of shimmer above.
PARTIALS = [(1.0, 1.0, 1.1), (2.0, 0.18, 0.55), (2.76, 0.07, 0.35), (4.07, 0.03, 0.2)]
ATTACK = 0.012  # a soft onset instead of a hard click

n = int(LENGTH * RATE)
buf = []
for i in range(n):
    t = i / RATE
    env_a = min(1.0, t / ATTACK)
    v = sum(a * math.exp(-t / d) * math.sin(2 * math.pi * FREQ * r * t) for r, a, d in PARTIALS)
    buf.append(v * env_a)

# Fade the tail to silence and keep the level gentle (about -5 dB peak).
fade = int(0.5 * RATE)
for i in range(fade):
    buf[n - 1 - i] *= i / fade
peak = max(abs(x) for x in buf)
scale = 0.55 / peak
with wave.open(f"{out}/chime_soft.wav", "wb") as w:
    w.setnchannels(1)
    w.setsampwidth(2)
    w.setframerate(RATE)
    w.writeframes(b"".join(struct.pack("<h", int(x * scale * 32767)) for x in buf))
print("chime_soft", LENGTH, "s")
