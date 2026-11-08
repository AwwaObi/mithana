"""Keeps the first ~10 s of the adhan recording, cut at the quietest moment between
9 and 10.5 s (so a word isn't chopped), with a short fade-out. Writes mono 16-bit WAV."""
import array
import math
import sys
import wave

sys.path.insert(0, sys.argv[1])
import miniaudio

src, dst = sys.argv[2], sys.argv[3]
RATE = 44100
dec = miniaudio.decode_file(src, output_format=miniaudio.SampleFormat.SIGNED16, nchannels=1, sample_rate=RATE)
pcm = array.array("h", dec.samples)
print("decoded", round(len(pcm) / RATE, 2), "s")

# RMS in 50 ms windows between 9.0 and 10.5 s; cut at the quietest one.
win = int(0.05 * RATE)
best, best_rms = int(10 * RATE), float("inf")
for start in range(int(9.0 * RATE), min(len(pcm) - win, int(10.5 * RATE)), win // 2):
    rms = math.sqrt(sum(s * s for s in pcm[start:start + win]) / win)
    if rms < best_rms:
        best, best_rms = start + win // 2, rms
print("cut at", round(best / RATE, 2), "s, rms", round(best_rms))

out = pcm[:best]
fade = int(0.4 * RATE)
for i in range(fade):
    j = len(out) - fade + i
    out[j] = int(out[j] * (1 - i / fade))

with wave.open(dst, "wb") as w:
    w.setnchannels(1)
    w.setsampwidth(2)
    w.setframerate(RATE)
    w.writeframes(out.tobytes())
print("wrote", round(len(out) / RATE, 2), "s")
