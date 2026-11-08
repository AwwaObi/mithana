"""Builds app/src/main/assets/adhkar.json from Hisn al-Muslim (hisnmuslim.com).

Download the chapters first (https://www.hisnmuslim.com/api/ar/<id>.json for the ids below)
into one folder, then:

    python art/make_adhkar.py <folder>

The texts are kept exactly as published; only the fields the app needs are kept.
"""
import json
import os
import sys

SRC = sys.argv[1]
# Chapter id → title shown in the app.
CHAPTERS = [
    (27, "أذكار الصباح والمساء"),
    (25, "أذكار بعد الصلاة"),
    (28, "أذكار النوم"),
    (1, "أذكار الاستيقاظ"),
]

out = {"source": "حصن المسلم — hisnmuslim.com", "chapters": []}
for cid, title in CHAPTERS:
    data = json.load(open(os.path.join(SRC, f"{cid}.json"), encoding="utf-8-sig"))
    items = next(iter(data.values()))
    out["chapters"].append({
        "title": title,
        "items": [{"text": it["ARABIC_TEXT"].strip(), "repeat": max(1, int(it.get("REPEAT") or 1))} for it in items],
    })

path = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "adhkar.json")
with open(path, "w", encoding="utf-8", newline="\n") as f:
    json.dump(out, f, ensure_ascii=False, indent=1)
print(json.dumps({c["title"]: len(c["items"]) for c in out["chapters"]}))
