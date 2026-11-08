"""Checks the app's Quran text (assets/quran/quran-uthmani.txt, Tanzil Uthmani) against the text
on the King Saud University Quran site, ayah by ayah.

Download the 604 pages first, each saved as p<page>.html:
    https://quran.ksu.edu.sa/tafseer/interface.php?p=<page>&a=1&t_str=muyassar
then:
    python art/check_quran_ksu.py <folder> app/src/main/assets/quran/quran-uthmani.txt

KSU prints the simple (imla'i) spelling and the app the Uthmani one, so letters are compared
without diacritics, alif / ya / waw / hamza seats. Last run (October 2026): all 6236 ayahs found,
same order and boundaries; 16 differ only in spelling conventions (اللَّيْل / ٱلَّيْل,
اللاتي / ٱلَّٰتِى, ننجي / نُـۨجِى, وأن لو / وَأَلَّوِ, يبسط / يَبْصُۜطُ), none in words.
"""
import html, os, re, sys, difflib
sys.stdout.reconfigure(encoding="utf-8")
pages, app_path = sys.argv[1], sys.argv[2]
ksu = {}
pat = re.compile(r'(?:<a href="[^"]*sura(\d+)-aya(\d+)\.html">([^<]*)</a>|<strong class="text-success">([^<]*?)\s*\((\d+)\)\s*</strong>)')
for p in range(1, 605):
    t = open(os.path.join(pages, f"p{p}.html"), encoding="utf-8").read()
    # each ayah: text link then (number link); the number link has a digit-only text
    for m in re.finditer(r'<a href="[^"]*sura(\d+)-aya(\d+)\.html">([^<]*)</a>', t):
        s, a, x = int(m[1]), int(m[2]), html.unescape(m[3]).strip()
        if x.isdigit(): continue
        ksu[(s, a)] = x
    for m in re.finditer(r'<strong class="text-success">([^<]*?)\s*\((\d+)\)\s*</strong>', t):
        ksu.setdefault(("?", p, int(m[2])), m[1])
unlinked = {k: v for k, v in ksu.items() if k[0] == "?"}
ksu = {k: v for k, v in ksu.items() if k[0] != "?"}
app = {}
for line in open(app_path, encoding="utf-8"):
    parts = line.rstrip("\n").split("|")
    if len(parts) == 3 and parts[0].isdigit(): app[(int(parts[0]), int(parts[1]))] = parts[2]
print("app ayahs", len(app), "ksu linked", len(ksu), "ksu unlinked (no tafsir link)", len(unlinked))
MARKS = re.compile("[ؐ-ًؚ-ٰٟۖ-ۭـࣰ-ࣿ]")
BAS = "بسم الله الرحمن الرحيم"
def norm(t):
    t = MARKS.sub("", t)
    t = re.sub("[ٱأإآ]", "ا", t)
    t = t.replace("ى", "ي").replace("ؤ", "و").replace("ئ", "ي").replace("ة", "ه")
    return t
def skel(t):  # consonant skeleton: no long vowels/hamza seats, no spaces
    return re.sub("[ايوء ]", "", norm(t))
missing = [k for k in app if k not in ksu]
extra = [k for k in ksu if k not in app]
print("in app not linked on ksu", len(missing), missing[:20])
print("on ksu not in app", extra[:10])
bad = []
for k, a in app.items():
    if k not in ksu: continue
    na = norm(a)
    if k[1] == 1 and k[0] not in (1, 9) and norm(a).startswith(norm("بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ")):
        a = a.split(" ", 4)[4] if a.count(" ") >= 4 else ""
    r = difflib.SequenceMatcher(None, skel(a), skel(ksu[k]), autojunk=False).ratio()
    if r < 0.97: bad.append((r, k, a, ksu[k]))
bad.sort()
print("ayahs below 0.97 skeleton match:", len(bad))
for r, k, a, b in bad[:25]: print(f"{r:.3f}", k, "| app:", a[:90], "| ksu:", b[:90])
# The page's first ayah is printed unlinked; pages are in Mushaf order, as are the missing ayahs.
order = sorted(missing)
pk = sorted(unlinked)  # ("?", page, n)
assert len(order) == len(pk)
bad2 = []
for k, u in zip(order, pk):
    assert k[1] == u[2], (k, u)
    a = app[k]
    if k[1] == 1 and k[0] not in (1, 9): a = a.split(" ", 4)[4]
    r = difflib.SequenceMatcher(None, skel(a), skel(unlinked[u]), autojunk=False).ratio()
    if r < 0.97: bad2.append((r, k, a[:80], unlinked[u][:80]))
print("page-first ayahs below 0.97:", len(bad2))
for b in sorted(bad2)[:15]: print(b)
# Strict pass: the ayah's words must be the same words (spelling conventions aside).
def words(t):
    t = norm(t).replace("الليل", "اليل")
    return [re.sub("[ايوء]", "", w) for w in t.split() if re.sub("[ايوء]", "", w)]
full = dict(ksu); full.update({k: unlinked[u] for k, u in zip(order, pk)})
diff = []
for k, a in app.items():
    if k[1] == 1 and k[0] not in (1, 9): a = a.split(" ", 4)[4]
    if "".join(words(a)) != "".join(words(full[k])): diff.append(k)
print("ayahs compared", len(full), "letter-skeleton differences:", len(diff))
for k in diff[:40]:
    a = app[k]
    print(k, "|", "".join(words(a))[:60], "|", "".join(words(full[k]))[:60])
