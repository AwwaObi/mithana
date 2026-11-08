"""Puts the Quran text and its index into the Android app's assets.

Source: Tanzil Project (tanzil.net, Creative Commons Attribution 3.0) — the Uthmani text
("txt-2" with pause marks, sajda and rub' el-hizb signs) and quran-data.xml. The text is copied
verbatim, copyright block included, as Tanzil's terms require; only the index is converted.

    python art/make_quran.py <quran-uthmani.txt> <quran-data.xml>
"""
import json
import os
import shutil
import sys
import xml.etree.ElementTree as ET

text_path, meta_path = sys.argv[1], sys.argv[2]
out = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "quran")
os.makedirs(out, exist_ok=True)

lines = [l for l in open(text_path, encoding="utf-8").read().splitlines() if l and not l.startswith("#")]
assert len(lines) == 6236, len(lines)
shutil.copyfile(text_path, os.path.join(out, "quran-uthmani.txt"))

root = ET.parse(meta_path).getroot()
suras = [s.attrib for s in root.find("suras")]
starts = [int(s["start"]) for s in suras]


def ayah(sura, aya):
    """Global ayah index (0..6235)."""
    return starts[int(sura) - 1] + int(aya) - 1


index = {
    "source": "Tanzil Project quran-data.xml (tanzil.net)",
    # name, ayah count, first global ayah, M = Meccan / D = Medinan
    "suras": [[s["name"], int(s["ayas"]), int(s["start"]), "M" if s["type"] == "Meccan" else "D"] for s in suras],
    "juz": [ayah(j.attrib["sura"], j.attrib["aya"]) for j in root.find("juzs")],
    "quarters": [ayah(q.attrib["sura"], q.attrib["aya"]) for q in root.find("hizbs")],
    "pages": [ayah(p.attrib["sura"], p.attrib["aya"]) for p in root.find("pages")],
    "sajdas": [ayah(s.attrib["sura"], s.attrib["aya"]) for s in root.find("sajdas")],
}
assert len(index["suras"]) == 114 and len(index["juz"]) == 30 and len(index["pages"]) == 604
with open(os.path.join(out, "index.json"), "w", encoding="utf-8", newline="\n") as f:
    json.dump(index, f, ensure_ascii=False, separators=(",", ":"))
print("ayahs", len(lines), "pages", len(index["pages"]), "quarters", len(index["quarters"]))
