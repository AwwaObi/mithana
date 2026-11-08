"""Builds app/src/main/assets/widget_adhkar.txt: the short adhkar and duas the widgets rotate
through (a new one every 3 minutes).

  * Adhkar: the short entries of Hisn al-Muslim already in the app (assets/adhkar.json), the
    words inside their brackets exactly as published, without the notes after them.
  * Duas from «من يدعوني؟» (Dr. Turki Al-Maiman), the short ones (run make_yadooni.py first).
  * Duas from the Quran: the dua part of each ayah below, word for word, in the simple spelling
    of the King Saud University Quran site (download its pages as for check_quran_ksu.py).
    A dua starting inside an ayah loses only the shadda its first letter took from the word
    before (رَّبِّ → رَبِّ).

    python art/make_widget_adhkar.py <ksu pages folder>

One line per text: "<text>\t<source>".
"""
import html
import json
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets")
OUT = os.path.join(ROOT, "widget_adhkar.txt")
MARKS = re.compile("[ً-ٰٟۖ-ۭـ]")
SHADDA = "ّ"

# (surah, ayah, first word of the dua in KSU's text); consecutive ayahs are joined.
DUAS = [
    [(2, 201, 3)],
    [(3, 8, 0)],
    [(3, 193, 11)],
    [(14, 40, 0)],
    [(14, 41, 0)],
    [(17, 24, 7)],
    [(18, 10, 6)],
    [(20, 25, 1), (20, 26, 0)],
    [(21, 87, 14)],
    [(23, 118, 1)],
    [(25, 74, 2)],
    [(28, 24, 7)],
]
LONGEST = 130  # letters, so a dhikr fits a widget


def plain(t):
    return MARKS.sub("", t)


def ksu_text(pages):
    ayas = {}
    for p in range(1, 605):
        t = open(os.path.join(pages, f"p{p}.html"), encoding="utf-8").read()
        for m in re.finditer(r'<a href="[^"]*sura(\d+)-aya(\d+)\.html">([^<]*)</a>', t):
            x = html.unescape(m[3]).strip()
            if not x.isdigit():
                ayas[(int(m[1]), int(m[2]))] = x
    return ayas


def from_word(text, i):
    words = text.split(" ")[i:]
    first = words[0]
    if len(first) > 1 and first[1] == SHADDA:
        first = first[0] + first[2:]
    return " ".join([first] + words[1:])


lines = []
seen = set()
adhkar = json.load(open(os.path.join(ROOT, "adhkar.json"), encoding="utf-8"))
for chapter in adhkar["chapters"]:
    for item in chapter["items"]:
        t = item["text"]
        m = re.match(r"\(\((.+?)\)\)", t) or re.match(r"\(\s*(.+?)\s*\)$", t.strip())
        if not m or "﴿" in t:
            continue
        text = m.group(1).strip().rstrip("،.").strip()
        # Letters only, so the same dhikr printed with other commas counts once; the tasbih's
        # parts that start with «و» belong to the one before them.
        key = re.sub(r"[^ء-ي]", "", plain(text))
        if len(plain(text)) > LONGEST or key in seen or text.startswith("وَ"):
            continue
        seen.add(key)
        lines.append(f"{text}\tحصن المسلم")

# Short duas from «من يدعوني؟» (assets/yadooni.txt, built by make_yadooni.py).
yadooni = os.path.join(ROOT, "yadooni.txt")
if os.path.exists(yadooni):
    for text in open(yadooni, encoding="utf-8").read().splitlines():
        key = re.sub(r"[^ء-ي]", "", plain(text))
        if text and len(plain(text)) <= 110 and key not in seen:
            seen.add(key)
            lines.append(f"{text}	من يدعوني؟")

ayas = ksu_text(sys.argv[1])
names = [s[0] for s in json.load(open(os.path.join(ROOT, "quran", "index.json"), encoding="utf-8"))["suras"]]
for parts in DUAS:
    text = " ".join(from_word(ayas[(s, a)], i) for s, a, i in parts)
    s, a, _ = parts[0]
    ref = f"{a}–{parts[-1][1]}" if len(parts) > 1 else f"{a}"
    lines.append(f"{text}\tسورة {names[s - 1]} {ref}")

with open(OUT, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(lines) + "\n")
print(len(lines), "texts")
