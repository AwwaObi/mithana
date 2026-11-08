"""Gives each dhikr its own counter in app/src/main/assets/adhkar.json.

Hisn al-Muslim sometimes prints several adhkar in one entry (the three Quls, the tasbih after
prayer, «أستغفر الله ثلاثاً» before «اللهم أنت السلام»). This splits those entries into one item
per dhikr with its own count. The words are kept exactly as published: an entry is only cut
into pieces (and the cut pieces keep their own brackets). Entries are found by their letters,
whatever their diacritics. Safe to run again. Run after make_adhkar.py:

    python art/split_adhkar.py
"""
import json
import os
import re
import sys

sys.stdout.reconfigure(encoding="utf-8")
PATH = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "adhkar.json")
data = json.load(open(PATH, encoding="utf-8"))

MARKS = re.compile("[ً-ٰٟۖ-ۭـ]")
BASMALA = "بسم الله الرحمن الرحيم"


def plain(t):
    return MARKS.sub("", t)


def find(t, needle, start=0):
    """(start, end) in [t] of [needle], comparing letters only; None if absent."""
    pos = [i for i, c in enumerate(t) if not MARKS.match(c)]  # original index of each letter
    p = plain(t)
    k = p.find(plain(needle), len(plain(t[:start])))
    if k < 0:
        return None
    end = pos[k + len(plain(needle)) - 1] + 1
    while end < len(t) and MARKS.match(t[end]):
        end += 1
    return pos[k], end


def quls(text, repeat):
    """The three Quls printed together: one item per surah (each keeps its basmala)."""
    parts = [p for p in re.split(r"(?=" + BASMALA + r")", text) if p.strip()]
    if len(parts) != 3:
        return None
    return [{"text": p[: p.rindex("﴾") + 1].strip(), "repeat": repeat} for p in parts]


def split(item):
    t = item["text"]
    r = item["repeat"]
    p = plain(t)
    # The three Quls together (morning and evening, three times each; after prayer, once each).
    if t.startswith(BASMALA) and t.count(BASMALA) == 3:
        return quls(t, r)
    # «أستغفر الله» three times, then «اللهم أنت السلام…».
    if p.startswith(plain("((أَسْتَغْفِرُ اللَّهَ (ثَلاَثَاً)")):
        start, end = find(t, "(ثَلاَثَاً)")
        return [{"text": t[:start].strip() + "))", "repeat": 3}, {"text": "((" + t[end:].strip(), "repeat": 1}]
    # «لا إله إلا الله…» three times, then «اللهم لا مانع لما أعطيت…».
    if plain("[ثلاثاً]، اللَّهُمَّ لاَ مَانِعَ") in p:
        s, e = find(t, "[ثلاثاً]،")
        return [{"text": t[:s].strip() + "))", "repeat": 3}, {"text": "((" + t[e:].strip(), "repeat": 1}]
    # Tasbih after prayer: each 33, then «لا إله إلا الله…» to complete the hundred.
    if p.startswith(plain("((سُبْحَانَ اللَّهِ، وَالْحَمْدُ لِلَّهِ، وَاللَّهُ أَكْبَرُ (ثلاثاً وثلاثين)")):
        _, e = find(t, "(ثلاثاً وثلاثين)")
        return [
            {"text": "((سُبْحَانَ اللَّهِ))", "repeat": 33},
            {"text": "((وَالْحَمْدُ لِلَّهِ))", "repeat": 33},
            {"text": "((وَاللَّهُ أَكْبَرُ))", "repeat": 33},
            {"text": "((" + t[e:].strip(), "repeat": 1},
        ]
    # Tasbih before sleep: 33, 33, 34.
    if p.startswith(plain("((سُبْحَانَ اللَّهِ (ثلاثاً وثلاثين) وَالْحَمْدُ لِلَّهِ")):
        return [
            {"text": "((سُبْحَانَ اللَّهِ))", "repeat": 33},
            {"text": "((وَالْحَمْدُ لِلَّهِ))", "repeat": 33},
            {"text": "((وَاللَّهُ أَكْبَرُ))", "repeat": 34},
        ]
    # The count printed in the text («seven times») but missing from the source's number.
    if p.startswith(plain("((حَسْبِيَ اللَّهُ")) and plain("سَبْعَ مَرّاتٍ") in p and r == 1:
        return [{"text": t, "repeat": 7}]
    return None


changed = 0
for chapter in data["chapters"]:
    items = []
    for item in chapter["items"]:
        parts = split(item)
        if parts:
            changed += 1
            items.extend(parts)
        else:
            items.append(item)
    chapter["items"] = items

with open(PATH, "w", encoding="utf-8", newline="\n") as f:
    json.dump(data, f, ensure_ascii=False, indent=1)
print("entries changed:", changed, {c["title"]: len(c["items"]) for c in data["chapters"]})
