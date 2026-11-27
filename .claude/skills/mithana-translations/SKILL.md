---
name: mithana-translations
description: Add or change any user-visible text in Mithana in all 7 languages (ar, en, ur, in, tr, fr, ms) and verify it. Use whenever a change adds a UI phrase, a widget label, a notification text or a layout string.
---

# Text in 7 languages

## How text works
- In Kotlin the text is written **in Arabic** and wrapped: `t("بعد الأذان بـ{0}", mins)` (`L.kt`).
  In another language `t` looks the Arabic up in `app/src/main/assets/i18n/<code>.json`
  (`en, ur, in, tr, fr, ms`). `{0}`, `{1}` are the values. Digits go through `L.digits` (user choice).
- **A phrase missing from a JSON file shows in Arabic — silently.** `TranslationsTest` only checks
  that every language has what `en.json` has, not that `en.json` has every `t("…")`. So add the key
  to **all six** files.
- XML layout strings: `res/values/strings.xml` (English default), `values-ar`, `values-ur`,
  `values-in`, `values-tr`, `values-fr`, `values-ms` — same names in every one (tested).
- RTL: Arabic and Urdu (`L.rtl`). Use `start/end`, never `left/right`, in layouts.

## Content rules
- Hadith text stays Arabic in every language; only Bukhari/Muslim, never from memory (pasted text goes in as given).
- The style's internal name never appears in any text.
- Prayer names and religious terms: copy the wording already used in that language's JSON
  (`grep '"الفجر"' assets/i18n/*.json`) — don't invent a new spelling.
- Keep it short; check the longest language (usually fr/ms/in) fits the space.

## Steps
1. Write the Arabic in code with `t(...)`; ask the user to approve the Arabic wording if it's new.
2. Add `"<arabic>": "<translation>"` to each of the six JSON files (keep `{n}` holes identical).
3. Check every new phrase is in every file (run from `mithana-android/`):
   ```bash
   py -3 -I - <<'EOF'
   import json,re,subprocess
   diff=subprocess.run(["git","diff","-U0","--","app/src/main/java"],capture_output=True,text=True,encoding="utf-8").stdout
   new=set(re.findall(r'\bt\("((?:[^"\\]|\\.)*)"',"\n".join(l for l in diff.splitlines() if l.startswith("+"))))
   for c in ["en","ur","in","tr","fr","ms"]:
       d=json.load(open(f"app/src/main/assets/i18n/{c}.json",encoding="utf-8"))
       miss=[p for p in new if p not in d]
       print(c,"OK" if not miss else f"missing {len(miss)}: {miss[:3]}")
   EOF
   ```
   (Untracked new files: run the same regex over them.)
4. Run `TranslationsTest` (the `mithana-test-changed` skill picks it automatically).
5. For layout-sensitive text: screenshot in Arabic and one LTR language (`mithana-device-check`).
