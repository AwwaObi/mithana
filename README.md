<div dir="rtl">

# مِئذنة · Mithana

**أوقات الصلاة والأذان، والمصحف، والأذكار، والقبلة — بويدجت مميز وعلى ساعتك أيضاً.**
تطبيق Android مفتوح المصدر، بدون حسابات ولا إعلانات ولا تتبّع.

<a href="https://play.google.com/store/apps/details?id=io.github.awwaobi.mithana">حمّله من Google Play</a> ·
<a href="https://awwaobi.github.io/mithana/">صفحة التطبيق</a> ·
<a href="https://github.com/AwwaObi/mithana-android/releases">الإصدارات</a>

</div>

<p align="center">
  <img src="docs/screenshots/ar-01-home.png" width="200" alt="الرئيسية">
  <img src="docs/screenshots/ar-02-quran.png" width="200" alt="المصحف">
  <img src="docs/screenshots/ar-05-widgets.png" width="200" alt="الويدجت">
  <img src="docs/screenshots/ar-04-alerts.png" width="200" alt="التنبيهات">
</p>

<div dir="rtl">

## المزايا
- المواقيت تُحسب على الجوال بدون إنترنت: أم القرى في السعودية، وطريقة بلدك في بقية الدول، مع تعديل كل وقت بالدقائق.
- الأذان في وقته، وتذكير قبل الأذان، وتنبيه للإقامة، وتذكير «قبل خروج وقت الصلاة»، وصوت لكل صلاة.
- أكثر من 30 تصميم ويدجت من 2×1 إلى 5×5، قابلة للتخصيص بالكامل.
- المصحف بالرسم العثماني وخط حفص من مجمع الملك فهد، مع التلاوة والتفسير وألوان التجويد وخطة الختمة.
- أذكار حصن المسلم، وصحيحا البخاري ومسلم، و«من هدي النبي ﷺ»، و«صلواتي»، والقبلة.
- ساعة Wear OS: أوقات اليوم، والصلاة القادمة في الـTile والـComplication، وتنبيه بالاهتزاز.
- الأجهزة القابلة للطي واللوحية: عمودان، ومصحف بصفحتين متقابلتين.
- سبع لغات: العربية، الإنجليزية، الأردية، الإندونيسية، التركية، الفرنسية، الملايوية.

</div>

---

## English

**Prayer times and adhan, the Quran, adhkar and Qibla — with distinctive home-screen widgets and a Wear OS watch app.**
Open source, no accounts, no ads, no tracking.

- Prayer times computed on the device, offline (Umm al-Qura in Saudi Arabia, the local method elsewhere).
- Adhan, pre-adhan reminder, iqama alert, a reminder before a prayer's time ends, a sound per prayer.
- 30+ fully customizable widgets, 2×1 up to 5×5.
- The Mushaf in Uthmani script (King Fahd Complex Hafs font) with recitation, tafsir, tajweed colours and a khatma plan.
- Hisn al-Muslim adhkar, Sahih al-Bukhari and Muslim, a prayer log, Qibla compass.
- Wear OS: today's times, a next-prayer Tile and complication, vibrating adhan alert.
- Foldables and tablets: two-column layout and a two-page Mushaf.

<p align="center">
  <img src="docs/screenshots/en-01-home.png" width="200" alt="Home">
  <img src="docs/screenshots/en-02-quran.png" width="200" alt="Quran">
  <img src="docs/screenshots/en-05-widgets.png" width="200" alt="Widgets">
  <img src="docs/screenshots/en-04-alerts.png" width="200" alt="Alerts">
</p>

## Building

Requirements: Android Studio (or JDK 17+ and Android SDK 36).

```sh
./gradlew :app:assembleDebug          # phone app
./gradlew :wear:assembleDebug         # Wear OS app
./gradlew :app:testReleaseUnitTest    # unit tests
```

Modules: `app` (phone), `wear` (Wear OS), `core` (the shared prayer-time calculator).

**Thmanyah font:** its license allows it inside the built app only, so its files are not in this repository.
Download the family from [thmanyah.com](https://thmanyah.com) and run
`python art/make_thmanyah.py <path to Thmanyah-Font-Family.zip>` before building.

Release builds are signed with a key that is not part of the repository (`keystore/keystore.properties`).

## Data sources and licenses

| Data | Source |
|---|---|
| Quran text | [Tanzil](https://tanzil.net), Uthmani, unmodified |
| Quran font | KFGQPC Hafs 3.0, King Fahd Complex — unmodified, its own license (`app/src/main/assets/licenses/`) |
| Recitations | [EveryAyah](https://everyayah.com) |
| Tafsir | [Quran.com API](https://api.quran.com) |
| Adhkar | Hisn al-Muslim |
| Hadith | Sahih al-Bukhari and Sahih Muslim (hadith-api, Unlicense) |
| Places | Wikidata, OpenStreetMap (ODbL) |
| Weather | [Open-Meteo](https://open-meteo.com) (CC BY 4.0) |
| Haram photos | Wikimedia Commons (CC BY-SA 4.0 / CC0), see `assets/licenses/haram-photos.txt` |
| Arabic fonts | Open fonts under the SIL OFL, see `art/FONT-LICENSE-OFL.txt` |

Developer notes (Arabic): [`docs/DEVELOPER-NOTES.md`](docs/DEVELOPER-NOTES.md) · Design system: [`DESIGN.md`](DESIGN.md)

## License

The source code is licensed under the **GNU General Public License v3.0** — see [`LICENSE`](LICENSE).
Bundled third-party assets (fonts, the Quran text, adhan recordings, photos, the adhkar and dua texts)
keep their own licenses and are not covered by the GPL; the KFGQPC Hafs font may not be modified.
