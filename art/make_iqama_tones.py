"""Synthesises the iqama alert tones (original sounds, no third-party audio), next to the
reminder chime from make_tones.py:
  iqama_bells.wav   two bell strikes, high then low, like a doorbell at the masjid door
  iqama_gong.wav    one deep, soft gong that rings out slowly
  iqama_rise.wav    three rising notes (marimba-like), clear but not loud
Usage: python make_iqama_tones.py <res/raw folder>"""
import math
import struct
import sys
import wave

RATE = 32000
out = sys.argv[1]

BELL = [(1.0, 1.0, 1.0), (2.0, 0.18, 0.5), (2.76, 0.07, 0.3), (4.07, 0.03, 0.18)]
GONG = [(1.0, 1.0, 2.6), (1.48, 0.35, 1.6), (2.02, 0.22, 1.1), (2.74, 0.1, 0.7)]
MARIMBA = [(1.0, 1.0, 0.45), (3.93, 0.12, 0.08), (9.2, 0.03, 0.03)]


def strike(buf, at, freq, partials, gain=1.0, attack=0.008):
    start = int(at * RATE)
    for i in range(start, len(buf)):
        t = (i - start) / RATE
        env = min(1.0, t / attack)
        buf[i] += gain * env * sum(a * math.exp(-t / d) * math.sin(2 * math.pi * freq * r * t) for r, a, d in partials)


def save(name, buf, level=0.55):
    fade = int(0.4 * RATE)
    n = len(buf)
    for i in range(fade):
        buf[n - 1 - i] *= i / fade
    peak = max(abs(x) for x in buf) or 1.0
    scale = level / peak
    with wave.open(f"{out}/{name}.wav", "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(x * scale * 32767)) for x in buf))
    print(name, round(n / RATE, 1), "s")


b = [0.0] * int(3.2 * RATE)
strike(b, 0.0, 783.99, BELL)          # G5
strike(b, 0.55, 622.25, BELL, 0.9)    # D#5: a soft falling third
save("iqama_bells", b)

g = [0.0] * int(4.5 * RATE)
strike(g, 0.0, 196.0, GONG, attack=0.03)  # G3
save("iqama_gong", g, level=0.6)

r = [0.0] * int(2.4 * RATE)
for k, f in enumerate([523.25, 659.25, 783.99]):  # C5 E5 G5
    strike(r, k * 0.22, f, MARIMBA, 0.9 + 0.05 * k)
save("iqama_rise", r)
