package com.adhan.widget

import android.content.Context
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/**
 * A short text under each adhan notification, about that prayer: the Prophet's words ﷺ (from
 * the app's Sahih al-Bukhari and Sahih Muslim, assets/sahih, or given by the user) or a verse
 * (from the app's Mushaf text). They stay in Arabic in every language. One is picked at random for each adhan, never
 * the one shown at that prayer's last adhan, and kept for that adhan while its notification is
 * redrawn.
 */
object AdhanTexts {
    private val FAJR = listOf(
        // The two rak'ahs are the sunnah before Fajr, not the prayer itself: said so before the hadith.
        "سنة الفجر: «رَكْعَتَا الْفَجْرِ خَيْرٌ مِنَ الدُّنْيَا وَمَا فِيهَا»",  // Muslim 725
        "مَنْ صَلَّى الصُّبْحَ فَهُوَ فِي ذِمَّةِ اللَّهِ",  // Muslim 657, its start
        "لَمْ يَكُنِ النَّبِيُّ ﷺ عَلَى شَىْءٍ مِنَ النَّوَافِلِ أَشَدَّ مِنْهُ تَعَاهُدًا عَلَى رَكْعَتَىِ الْفَجْرِ",  // Bukhari 1163 (Muslim 724)
        "مَنْ صَلَّى الْبَرْدَيْنِ دَخَلَ الْجَنَّةَ",  // Bukhari 574, Muslim 635: Fajr and Asr
        "بَشِّرِ المَشَّائِينَ فِي الظُّلَمِ إِلَى المَسَاجِدِ بِالنُّورِ التَّامِّ يَوْمَ القِيَامَةِ",  // at-Tirmidhi, as the user gave it
        "﴿وَقُرْءَانَ ٱلْفَجْرِ ۖ إِنَّ قُرْءَانَ ٱلْفَجْرِ كَانَ مَشْهُودًا﴾",  // al-Isra 78
        "من صلى الصبح فهو في ذمة الله فلا تُخفروا الله في عهده فمن قتله طلبه الله حتى يكُبه في النار على وجهه",  // Ibn Majah, as the user gave it
    )
    private val DHUHR = listOf(
        "كَانَ النَّبِيُّ ﷺ لاَ يَدَعُ أَرْبَعًا قَبْلَ الظُّهْرِ وَرَكْعَتَيْنِ قَبْلَ الْغَدَاةِ",  // Bukhari 1182
        "﴿أَقِمِ ٱلصَّلَوٰةَ لِدُلُوكِ ٱلشَّمْسِ﴾",  // al-Isra 78, its start
        "إِذَا اشْتَدَّ الْحَرُّ فَأَبْرِدُوا بِالصَّلاَةِ، فَإِنَّ شِدَّةَ الْحَرِّ مِنْ فَيْحِ جَهَنَّمَ",  // Bukhari 536, Muslim 615
        "﴿وَلَهُ ٱلْحَمْدُ فِى ٱلسَّمَٰوَٰتِ وَٱلْأَرْضِ وَعَشِيًّا وَحِينَ تُظْهِرُونَ﴾",  // ar-Rum 18
    )
    private val JUMUAH = listOf(
        "فِي الْجُمُعَةِ سَاعَةٌ لاَ يُوَافِقُهَا مُسْلِمٌ وَهْوَ قَائِمٌ يُصَلِّي يَسْأَلُ خَيْرًا إِلاَّ أَعْطَاهُ",  // Bukhari 6400
        "خَيْرُ يَوْمٍ طَلَعَتْ عَلَيْهِ الشَّمْسُ يَوْمُ الْجُمُعَةِ",  // Muslim 854, its start
        "﴿يَٰٓأَيُّهَا ٱلَّذِينَ ءَامَنُوٓا۟ إِذَا نُودِىَ لِلصَّلَوٰةِ مِن يَوْمِ ٱلْجُمُعَةِ فَٱسْعَوْا۟ إِلَىٰ ذِكْرِ ٱللَّهِ وَذَرُوا۟ ٱلْبَيْعَ﴾",  // al-Jumu'ah 9
    )
    private val ASR = listOf(
        "مَنْ صَلَّى الْبَرْدَيْنِ دَخَلَ الْجَنَّةَ",  // Bukhari 574, Muslim 635
        "يَتَعَاقَبُونَ فِيكُمْ مَلاَئِكَةٌ بِاللَّيْلِ وَمَلاَئِكَةٌ بِالنَّهَارِ، وَيَجْتَمِعُونَ فِي صَلاَةِ الْفَجْرِ وَصَلاَةِ الْعَصْرِ",  // Bukhari 555, Muslim 632, its start
        "﴿وَسَبِّحْ بِحَمْدِ رَبِّكَ قَبْلَ طُلُوعِ ٱلشَّمْسِ وَقَبْلَ غُرُوبِهَا﴾",  // Ta-Ha 130
        "إِنَّ هَذِهِ الصَّلَاةَ عُرِضَتْ عَلَى مَنْ كَانَ قَبْلَكُمْ فَضَيَّعُوهَا، فَمَنْ حَافَظَ عَلَيْهَا كَانَ لَهُ أَجْرُهُ مَرَّتَيْنِ، وَلَا صَلَاةَ بَعْدَهَا حَتَّى يَطْلُعَ الشَّاهِدُ",  // Muslim, as the user gave it
        "لَنْ يلجَ النَّار أَحدٌ صلَّى قبْلَ طُلوعِ الشَّمْس وَقَبْل غُرُوبَها",  // Muslim, as the user gave it (the Fajr and the Asr)
    )
    private val MAGHRIB = listOf(
        "إِذَا كَانَ جُنْحُ اللَّيْلِ فَكُفُّوا صِبْيَانَكُمْ، فَإِنَّ الشَّيَاطِينَ تَنْتَشِرُ حِينَئِذٍ",  // Bukhari 3304, Muslim 2012, its start
        "﴿فَسُبْحَٰنَ ٱللَّهِ حِينَ تُمْسُونَ وَحِينَ تُصْبِحُونَ﴾",  // ar-Rum 17
        "﴿وَأَقِمِ ٱلصَّلَوٰةَ طَرَفَىِ ٱلنَّهَارِ وَزُلَفًا مِّنَ ٱلَّيْلِ ۚ إِنَّ ٱلْحَسَنَٰتِ يُذْهِبْنَ ٱلسَّيِّـَٔاتِ﴾",  // Hud 114
        "لَا تَزَالُ أُمَّتِي عَلَى الْفِطْرَةِ مَا لَمْ يُؤَخِّرُوا الْمَغْرِبَ حَتَّى تَشْتَبِكَ النُّجُومُ",  // Ibn Majah, as the user gave it
        "صَلُّوا قَبْلَ الْمَغْرِبِ رَكْعَتَيْنِ، ثُمَّ قَالَ: صَلُّوا قَبْلَ الْمَغْرِبِ رَكْعَتَيْنِ، ثُمَّ قَالَ عِنْدَ الثَّالِثَةِ: لِمَنْ شَاءَ، كَرَاهِيَةَ أَنْ يَتَّخِذَهَا النَّاسُ سُنَّةً",  // Ahmad, as the user gave it
        "كُنَّا نُصَلِّي الْمَغْرِبَ مَعَ رَسُولِ اللهِ ﷺ، فَيَنْصَرِفُ أَحَدُنَا، وَإِنَّهُ لَيُبْصِرُ مَوَاقِعَ نَبْلِهِ",  // Bukhari and Muslim, as the user gave it
    )
    private val ISHA = listOf(
        "مَنْ صَلَّى الْعِشَاءَ فِي جَمَاعَةٍ فَكَأَنَّمَا قَامَ نِصْفَ اللَّيْلِ، وَمَنْ صَلَّى الصُّبْحَ فِي جَمَاعَةٍ فَكَأَنَّمَا صَلَّى اللَّيْلَ كُلَّهُ",  // Muslim 656
        "بَشِّرِ المَشَّائِينَ فِي الظُّلَمِ إِلَى المَسَاجِدِ بِالنُّورِ التَّامِّ يَوْمَ القِيَامَةِ",  // at-Tirmidhi, as the user gave it
        "ليس صلاة أثقل على المنافقين من الفجر والعشاء ولو يعلمون ما فيهما لأتوهما ولو حبوًا",  // Bukhari and Muslim, as the user gave it
        "يتعاقبون فيكم ملائكة بالليل وملائكة بالنهار ويجتمعون في صلاة الفجر وصلاة العصر ثم يعرج الذين باتوا فيكم فيسألهم وهو أعلم بهم كيف تركتم عبادي؟ فيقولون: تركناهم وهم يصلون وأتيناهم وهم يُصلون",  // Bukhari and Muslim, as the user gave it
    )

    /** For the last third of the night (the qiyam reminder). */
    private val NIGHT = listOf(
        "يَنْزِلُ رَبُّنَا تَبَارَكَ وَتَعَالَى كُلَّ لَيْلَةٍ إِلَى السَّمَاءِ الدُّنْيَا حِينَ يَبْقَى ثُلُثُ اللَّيْلِ الآخِرُ يَقُولُ: مَنْ يَدْعُونِي فَأَسْتَجِيبَ لَهُ، مَنْ يَسْأَلُنِي فَأُعْطِيَهُ، مَنْ يَسْتَغْفِرُنِي فَأَغْفِرَ لَهُ",  // Bukhari 1145, Muslim 758
        "أَفْضَلُ الصَّلاَةِ بَعْدَ الْفَرِيضَةِ صَلاَةُ اللَّيْلِ",  // Muslim 1163, its end
        "﴿كَانُوا۟ قَلِيلًا مِّنَ ٱلَّيْلِ مَا يَهْجَعُونَ ۝ وَبِٱلْأَسْحَارِ هُمْ يَسْتَغْفِرُونَ﴾",  // adh-Dhariyat 17-18
        "اجْعَلُوا آخِرَ صَلاَتِكُمْ بِاللَّيْلِ وِتْرًا",  // Muslim 751
        "﴿وَمِنَ ٱلَّيْلِ فَتَهَجَّدْ بِهِۦ نَافِلَةً لَّكَ عَسَىٰٓ أَن يَبْعَثَكَ رَبُّكَ مَقَامًا مَّحْمُودًا﴾",  // al-Isra 79
    )

    /** For the Duha reminder (the user's texts, their words only). */
    private val DUHA = listOf(
        "يُصبِحُ عَلى كُلِّ سُلامَى مِنْ أَحدِكُمْ صدقَةٌ: فَكُلُّ تَسبِيحة صدَقةٌ، وَكُلُّ تَحمِيدةٍ صَدَقَة، وكُل تَهليلَةٍ صدَقَةٌ، وَكُلُّ تَكبيرَةٍ صدَقةٌ، وأَمر بالمعْروفِ صدقَةٌ، ونهيٌ عنِ المُنْكَرِ صدقَةٌ، ويُجْزِئ مِن ذلكَ ركْعتَانِ يركَعُهُما مِنَ الضُّحَى",  // Muslim
        "أوصَاني خَليلي ﷺ بِثَلاثٍ: صِيامِ ثَلاثَةِ أَيَّامٍ مِن كُلِّ شَهْرٍ، وركْعَتي الضُّحَى، وأَنْ أُوتِرَ قَبل أَنْ أَرْقُد",  // Bukhari and Muslim
        "ذهَبْتُ إِلى رَسولِ اللَّهِ ﷺ عامَ الفَتْحِ فَوجدْتُه يغْتَسِلُ، فَلَمَّا فَرَغَ مِنْ غُسْلِهِ، صَلَّى ثَمانيَ رَكعاتٍ، وَذلكَ ضُحى",  // Bukhari and Muslim (Umm Hani)
    )

    /** The supplication on hearing the adhan, in its own notification after each adhan (Bukhari 614). */
    const val DUA = "اللَّهُمَّ رَبَّ هَذِهِ الدَّعْوَةِ التَّامَّةِ، وَالصَّلاَةِ الْقَائِمَةِ، آتِ مُحَمَّدًا الْوَسِيلَةَ وَالْفَضِيلَةَ، وَابْعَثْهُ مَقَامًا مَحْمُودًا الَّذِي وَعَدْتَهُ"

    /** The texts for prayer [index] on [date] (Friday's Dhuhr is the Jumu'ah); none for sunrise. */
    fun of(index: Int, date: LocalDate): List<String> = when (index) {
        PrayerCalculator.FAJR -> FAJR
        PrayerCalculator.DHUHR -> if (date.dayOfWeek == DayOfWeek.FRIDAY) JUMUAH else DHUHR
        PrayerCalculator.ASR -> ASR
        PrayerCalculator.MAGHRIB -> MAGHRIB
        PrayerCalculator.ISHA -> ISHA
        else -> emptyList()
    }

    /** Pure, for the tests: which of [size] texts to show for an adhan at [at], given the [last] one. */
    fun pick(size: Int, at: Long, last: Int): Int {
        if (size <= 1) return 0
        val i = java.util.Random(at).nextInt(size)
        return if (i == last) (i + 1) % size else i
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    /** The text for the adhan of prayer [index] at [at], or null for sunrise. */
    fun forAdhan(ctx: Context, index: Int, at: Long): String? {
        val date = Instant.ofEpochMilli(at).atZone(AppPrefs.location(ctx).zoneId).toLocalDate()
        val list = of(index, date)
        if (list.isEmpty()) return null
        return choose(ctx, list, "adhan_text_" + if (list === JUMUAH) "jumuah" else index.toString(), at)
    }

    /** The text for the qiyam reminder at [at]. */
    fun forNight(ctx: Context, at: Long): String = choose(ctx, NIGHT, "night_text", at)

    /** The text for the Duha reminder at [at]. */
    fun forDuha(ctx: Context, at: Long): String = choose(ctx, DUHA, "duha_text", at)

    private fun choose(ctx: Context, list: List<String>, key: String, at: Long): String {
        val p = sp(ctx)
        // The same adhan redrawn (sound stopped, alarm repeated): the same text.
        if (p.getLong(key + "_at", 0) == at) return list.getOrNull(p.getInt(key, 0)) ?: list[0]
        val i = pick(list.size, at, p.getInt(key, -1))
        p.edit().putInt(key, i).putLong(key + "_at", at).apply()
        return list[i]
    }
}
