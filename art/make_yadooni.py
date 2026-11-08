"""Adds the duas of «من يدعوني؟ أدعية شاملة جامعة» (Dr. Turki Al-Maiman) to the app:
app/src/main/assets/yadooni.txt (one dua per line), a «أدعية جامعة» section in adhkar.json, and
the short ones to the widgets (make_widget_adhkar.py reads yadooni.txt).

Only the duas from the Sunnah and the salaf are taken: the book prints the Quranic ones in a
Quran glyph font that has no text behind it. The PDF keeps every letter but not the order of
the marks, and sometimes splits or glues words:
  * a word cut in two is rejoined when one part can't be a word on its own (or the second part
    starts with two marks, one of them the first part's);
  * a word keeps its marks only when every mark follows a letter that can carry it, otherwise
    it is written without marks (so no mark is ever shown on the wrong letter);
  * the words the PDF glued or broke are fixed from FIXES below, each checked by hand;
  * duas that still hold glued words, page notes, or a «فلان» to fill in are left out.

    pdftotext -enc UTF-8 yadooni.pdf yadooni.txt
    python art/make_yadooni.py yadooni.txt
"""
import json
import os
import re
import sys

sys.stdout.reconfigure(encoding="utf-8")
raw = open(sys.argv[1], encoding="utf-8").read()
raw = re.sub("[‎‏‪-‮⁦-⁩]", "", raw)
ASSETS = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets")

MARKS = "ًٌٍَُِّْٰ"
MARK_RE = re.compile(f"[{MARKS}]")
HARAKA = set("ًٌٍَُِْ")
SHADDA = "ّ"
HEAD = "يَدْعُوْنِي؟"
# Short words that stand on their own (so a mark-led part after them is a new word).
SHORT = set("في لا من ما لي يا أن إن عن أو ثم بك لك به له لها هو هي هم كل قد لم لن إذ ذا مع ذي بي على إلى".split())
PUNCT = "،.؛"

# Words the PDF glued together or broke apart (each checked against the dua's wording).
FIXES = [
    ("ولقاؤكحق", "ولقاؤك حق"), ("وعلا نيتي", "وعلانيتي"), ("علا نيتي", "علانيتي"), ("علا نيته", "علانيته"),
    ("ولاينفع", "ولا ينفع"), ("ياذا الجلالِ و الإكرامِ", "يا ذا الجلالِ والإكرامِ"), ("ومنشر", "ومن شر"),
    ("منشر", "من شر"), ("كماينقى", "كما ينقى"), ("إلاأنت", "إلا أنت"), ("لاينفد", "لا ينفد"),
    ("شرنفسي", "شر نفسي"), ("وقنيشر", "وقني شر"), ("غيرضراء", "غير ضراء"),
    ("ربأعني، ولاتعنعلي، وانصرني، ولاتنصرعلي", "رب أعني، ولا تعن علي، وانصرني، ولا تنصر علي"),
    ("كلشر", "كل شر"), ("ملا ئكتك", "ملائكتك"), ("إليكوإلى", "إليك وإلى"), ("فلاتنزعني", "فلا تنزعني"),
    ("ولاتنزعه", "ولا تنزعه"), ("سَهْ ال", "سَهْلًا"), ("وعمَ المتقب ال", "وعملًا متقبلًا"),
    ("للخيرحيث", "للخير حيث"), ("فلاتكلني", "فلا تكلني"), ("اللهرب", "الله رب"), ("كبرسني", "كبر سني"),
    ("بحلا لك", "بحلالك"), ("الشركله", "الشر كله"), ("خيرخزائنه", "خير خزائنه"), ("اللهونعم", "الله ونعم"),
    ("وعذاب، الْقَبْرِ", "وعذاب الْقَبْرِ"), ("برولا", "بر ولا"), ("ماينزل", "ما ينزل"), ("شرما", "شر ما"),
]


def plain(t):
    return MARK_RE.sub("", t)


def word_ok(w):
    """Every mark follows a letter that can carry it; at most one haraka and one shadda each."""
    if not w or MARK_RE.match(w):
        return False
    groups = []
    for ch in w:
        if MARK_RE.match(ch):
            groups[-1][1].append(ch)
        else:
            groups.append((ch, []))
    for letter, ms in groups:
        if sum(1 for m in ms if m in HARAKA) > 1 or ms.count(SHADDA) > 1:
            return False
        if ms and letter in "اىآ" + PUNCT:
            return False
    return True


def short_part(p):
    p = p.strip(PUNCT)
    return len(p) <= 2 and p not in SHORT


def clean(text):
    tokens = re.sub(r"\s+", " ", text).strip().split(" ")
    out = []
    for t in tokens:
        if out and MARK_RE.match(t):
            prev, cur = plain(out[-1]), plain(t)
            lead = len(t) - len(t.lstrip(MARKS))
            cut_prev = short_part(prev) or re.search("(^|^[وفب])ال.$", prev.strip(PUNCT)) is not None
            if not prev.endswith(tuple(PUNCT)) and (lead >= 2 or cut_prev or short_part(cur)):
                out[-1] = prev + cur
                continue
        out.append(t)
    s = " ".join(w if word_ok(w) else plain(w) for w in out)
    s = re.sub(f"اه[{MARKS}]*لل", "الله", s)  # the name of Allah, one glyph in the PDF
    s = re.sub(r"\s+([،.؛])", r"\1", s)
    s = re.sub(r"([،؛])(?=\S)", r"\1 ", s)
    return s.strip(" .،")


duas, dropped = [], []
for m in re.finditer(r"\*\)(.*?)\(\)\)\)", raw, re.S):
    body = m.group(1)
    if HEAD in body:
        # Ran over a page: keep the lines before that page's notes and after the running head.
        before, after = body.split(HEAD, 1)
        kept = []
        for ln in before.split("\n"):
            s = ln.strip()
            if s.startswith(("=", ")))", "\f")) or re.fullmatch(r"[\d\s\f]*", s):
                break
            kept.append(ln)
        body = "\n".join(kept) + "\n" + after
    t = clean(body)
    for a, b in FIXES:
        t = t.replace(a, b)
    bad = (re.search(r"[\d=\"()]|أخرجه|رواه|فلان|[-]", t)
           or any(len(plain(w).strip(PUNCT)) > 11 for w in t.split())
           or plain(t).startswith("اللهماغفرلي"))
    if bad or plain(t) in {plain(d) for d in duas}:
        dropped.append(t)
    else:
        duas.append(t)

with open(os.path.join(ASSETS, "yadooni.txt"), "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(duas) + "\n")

# The «أدعية جامعة» section of the adhkar screen (replaced when run again).
path = os.path.join(ASSETS, "adhkar.json")
data = json.load(open(path, encoding="utf-8"))
TITLE = "أدعية جامعة"
data["chapters"] = [c for c in data["chapters"] if c["title"] != TITLE]
data["chapters"].append({
    "title": TITLE,
    "source": "«من يدعوني؟ أدعية شاملة جامعة» — د. تركي بن عبد الله الميمان",
    "items": [{"text": d, "repeat": 1} for d in duas],
})
with open(path, "w", encoding="utf-8", newline="\n") as f:
    json.dump(data, f, ensure_ascii=False, indent=1)
print(len(duas), "duas,", len(dropped), "left out")
