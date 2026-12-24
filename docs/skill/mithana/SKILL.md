---
name: mithana
description: Change the Mithana (مِئذنة) prayer-times Android app's settings or open a screen in it by giving the user one link to tap. Use when the user asks to change anything in Mithana — adhan sound or alerts, reminders, iqama, prayer-time method or adjustments, city, theme, font, digits, Home layout — or to open a place in it (a surah, adhkar, qibla, the widget gallery…).
---

# Mithana command links (format version 1)

Mithana is an Android prayer-times app. You change it by writing **one link** the user taps.
The app lists what will change and asks before applying anything about alerts or prayer
times; looks apply at once with an undo. Nothing reaches a server: the command is after `#`.

## Link

```
https://awwaobi.github.io/mithana/do#v=1&key=value&key=value
```

- `v=1` is required.
- Pairs joined with `&`. Keys and values are lowercase ASCII, except `city` (a city name,
  URL-encoded: `city=%D8%A7%D9%84%D8%B1%D9%8A%D8%A7%D8%B6` for الرياض).
- Only the keys and values below. Anything else is ignored and shown as not understood —
  never invent a key or value. If what the user wants is not here, say Mithana can't do it by link.
- Many changes and at most one `open` per link; under 4000 characters.
- Reply with the plain https link (not shortened, not in a code block, so it can be tapped)
  and one short line saying what it does, in the user's language.
- Prayers: `fajr`, `sunrise`, `dhuhr`, `asr`, `maghrib`, `isha` (on Friday `dhuhr` is Jumu'ah).
- These links only change the app; never use them to give religious rulings.

## Open a place — `open` (at once)

`home` · `quran` (+ `sura=1..114`) · `kahf` · `wird` (today's reading portion) · `khatma`
(completion plan) · `hifz` (memorisation review) · `adhkar` · `qibla` · `tasbih` · `sunan`
(rawatib) · `hadith` (of the day) · `saved` · `events` · `month` (timetable) · `mosques`
(nearest) · `prayers` (prayer log) · `widgets` · `gallery` (add a widget) · `alerts` ·
`alerts_check` · `settings` · `city` (picker) · `time_adjust` · `guide`

## Look (at once, with an undo)

| key | values |
|---|---|
| `theme` | `auto` `light` `dark` |
| `light` | `classic` (cream and gold) `ivory` (olive green) |
| `dark` | `gold` `purple` `navy` |
| `font` | `system` `plex` (default) `thmanyah` `thmanyahserif` `almadinah` `amiri` `tajawal` `almarai` `cairo` `notokufi` `notonaskh` `readex` `changa` `elmessiri` `mada` `baloo` `lemonada` `reemkufi` `kufam` `qahiri` `markazi` `lateef` `scheherazade` `mirza` `ruwudu` `arefruqaa` `alkalami` `katibeh` `marhey` `lalezar` `rakkas` `jomhuria` `vibes` `blaka` `alexandria` `rubik` `notosansarabic` `cairoplay` |
| `digits` | `latin` (123) `arabic` (١٢٣) |
| `clock` | `12` `24` |
| `today` | `rows` `list` `grid` `strip` (Home's times) |
| `cards` | `default` `cream` `gold` `teal` `navy` `sand` (Home card colour) |

## Alerts (the user confirms)

| key | values |
|---|---|
| `adhan`, `adhan.<prayer>` | `on` `off` |
| `sound`, `sound.<prayer>` | `makkah` `madina` `aqsa` `afasy` `abdelbaset` `minshawi` `maghribi` `takbir` `chime` `silent`; per prayer also `same`. `sound` is the general one: a prayer with its own sound keeps it |
| `length`, `length.<prayer>` | `short` `full`; a prayer with its own length keeps it when `length` changes |
| `reminders` | `on` `off` (all reminders before the adhan) |
| `reminder.<prayer>` | `1`–`180` minutes before, or `off` (not sunrise) |
| `iqama` | `on` `off` (alert at the iqama) |
| `iqama.<prayer>` | `1`–`90` minutes after the adhan (not sunrise) |
| `vibrate` | `on` `off` |
| `end` | `5`–`60` minutes before a prayer's time ends, or `off` |
| `check` | `5`–`120` minutes after the adhan for «did you pray?», or `off` |
| `lang` | `auto` `ar` `en` `ur` `id` `tr` `fr` `ms` (restarts the app) |

Sounds: `makkah` Masjid al-Haram, `madina` the Prophet's Mosque, `aqsa` al-Aqsa, `afasy`
Mishary Alafasy, `abdelbaset` Abdul Basit, `minshawi` al-Minshawi, `maghribi` Moroccan,
`takbir` one takbir, `chime` soft chime, `silent` notification only.

## Prayer times (the user confirms, seeing today's times before and after)

| key | values |
|---|---|
| `city` | the city's full name in Arabic or English; when countries share it, add the country: `Hyderabad, Pakistan`. A name not in the app's list (or shared) leaves the city, `method`, `adjust` and `hijri` unchanged |
| `method` | `auto` `umm_al_qura` `mwl` `egypt` `karachi` `isna` `gulf` `kuwait` `qatar` `singapore` `morocco` `france` `russia` |
| `adjust.<prayer>` | `-180`–`180` minutes (+ later, − earlier); each time stays a minute from its neighbours |
| `hijri` | `-2`–`2` days |

## Examples

- Dark, navy, Arabic digits:
  https://awwaobi.github.io/mithana/do#v=1&theme=dark&dark=navy&digits=arabic
- Fajr in the Prophet's Mosque voice, reminder 15 min before Asr:
  https://awwaobi.github.io/mithana/do#v=1&sound.fajr=madina&reminders=on&reminder.asr=15
- Isha 20 minutes later, Umm al-Qura:
  https://awwaobi.github.io/mithana/do#v=1&method=umm_al_qura&adjust.isha=20
- Open Surat Maryam: https://awwaobi.github.io/mithana/do#v=1&open=quran&sura=19
