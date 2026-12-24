package com.adhan.widget

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The sunan rawatib: twelve rak'ahs a day (two before Fajr, four before Dhuhr and two after it,
 * two after Maghrib, two after Isha). On Friday the four after the Jumu'ah prayer take the place
 * of Dhuhr's. Besides them the other emphasised sunan of every day: Duha, the night prayer and
 * Witr. A local checklist like [PrayerLog], one bit per sunnah per day; the night's sunan
 * belong to the day whose Isha they follow, until Fajr.
 */
object Sunnah {
    /** [key] is its bit in the day's record; [extra] marks Duha, the night prayer and Witr. */
    class Item(val key: Int, val prayer: Int, val before: Boolean, val rakaat: Int, val extra: Int = 0)

    private val FAJR = Item(0, PrayerCalculator.FAJR, true, 2)
    private val DHUHR_BEFORE = Item(1, PrayerCalculator.DHUHR, true, 4)
    private val DHUHR_AFTER = Item(2, PrayerCalculator.DHUHR, false, 2)
    private val MAGHRIB = Item(3, PrayerCalculator.MAGHRIB, false, 2)
    private val ISHA = Item(4, PrayerCalculator.ISHA, false, 2)
    private val JUMUAH = Item(5, PrayerCalculator.DHUHR, false, 4)
    private val DUHA = Item(6, PrayerCalculator.SUNRISE, false, 2, extra = 1)
    private val QIYAM = Item(7, PrayerCalculator.ISHA, false, 2, extra = 2)
    private val WITR = Item(8, PrayerCalculator.ISHA, false, 1, extra = 3)
    /** «صلوا قبل صلاة المغرب» (al-Bukhari 1183). */
    private val BEFORE_MAGHRIB = Item(9, PrayerCalculator.MAGHRIB, true, 2, extra = 4)
    /** Greeting the mosque (al-Bukhari 444, Muslim 714) and the two after wudu (al-Bukhari 1149): any time. */
    private val TAHIYYA = Item(10, PrayerCalculator.DHUHR, false, 2, extra = 5)
    private val WUDU = Item(11, PrayerCalculator.DHUHR, false, 2, extra = 6)

    /** The other sunan of every day (not counted in the twelve). */
    val extras: List<Item> get() = listOf(DUHA, BEFORE_MAGHRIB, QIYAM, WITR, TAHIYYA, WUDU)

    private fun untimed(item: Item) = item === TAHIYYA || item === WUDU

    fun items(date: LocalDate): List<Item> =
        if (date.dayOfWeek == DayOfWeek.FRIDAY) listOf(FAJR, JUMUAH, MAGHRIB, ISHA)
        else listOf(FAJR, DHUHR_BEFORE, DHUHR_AFTER, MAGHRIB, ISHA)

    fun total(date: LocalDate) = items(date).sumOf { it.rakaat }

    /** «سنة الظهر القبلية» */
    fun name(item: Item, date: LocalDate): String = when {
        item === DUHA -> t("صلاة الضحى")
        item === QIYAM -> t("قيام الليل")
        item === WITR -> t("الوتر")
        item === BEFORE_MAGHRIB -> t("ركعتان قبل المغرب")
        item === TAHIYYA -> t("تحية المسجد")
        item === WUDU -> t("ركعتا الوضوء")
        item === JUMUAH -> t("سنة الجمعة البعدية")
        item.before -> t("سنة {0} القبلية", PrayerRepo.name(item.prayer, date))
        else -> t("سنة {0} البعدية", PrayerRepo.name(item.prayer, date))
    }

    /**
     * A chip's few words: «قبل الظهر ٤». [twoLines]: the count on a line of its own, for narrow
     * tiles, so it never wraps alone under part of the name.
     */
    fun short(item: Item, date: LocalDate, twoLines: Boolean = false): String {
        val sep = if (twoLines) "\n" else ""
        fun tidy(s: String) = s.replace(" \n", "\n")
        if (item === BEFORE_MAGHRIB) return tidy(t("قبل {0} {1}", PrayerRepo.name(PrayerCalculator.MAGHRIB, date), sep + 2))
        if (item.extra != 0) return name(item, date)
        val prayer = PrayerRepo.name(item.prayer, date)
        val count = sep + item.rakaat
        return tidy(if (item.before) t("قبل {0} {1}", prayer, count) else t("بعد {0} {1}", prayer, count))
    }

    /** «٦ من ١٢ ركعة» (words, so it reads the same way in both directions). */
    fun progressText(ctx: Context, date: LocalDate): String {
        val all = total(date)
        return if (countsFew(all)) t("{0} من {1} ركعات", doneRakaat(ctx, date), all) else t("{0} من {1} ركعة", doneRakaat(ctx, date), all)
    }

    fun rakaatText(n: Int): String = if (n == 2) t("ركعتان") else t("{0} ركعات", n)

    /** What is prayed: «٤ ركعات», or for the open-ended ones «ركعتان أو أكثر». */
    fun detail(item: Item): String = when (item) {
        DUHA -> t("ركعتان أو أكثر")
        QIYAM -> t("ما تيسّر، وأفضله الثلث الأخير")
        WITR -> t("ركعة أو أكثر، آخر صلاة الليل")
        TAHIYYA -> t("ركعتان قبل أن تجلس في المسجد")
        WUDU -> t("ركعتان بعد الوضوء")
        else -> rakaatText(item.rakaat)
    }

    /**
     * When it is due: one before a prayer from its adhan until shortly after the iqama (Fajr's
     * until sunrise), one after the prayer from the adhan until the next prayer.
     */
    private fun window(item: Item, times: LongArray, date: LocalDate, iqama: IntArray): LongRange {
        val min = 60_000L
        // Duha from a quarter hour after sunrise until shortly before noon; the night's from Isha.
        if (item === DUHA) return (times[PrayerCalculator.SUNRISE] + 15 * min) until (times[PrayerCalculator.DHUHR] - 10 * min)
        val start = times[item.prayer]
        val next = when (item.prayer) {
            PrayerCalculator.FAJR -> times[PrayerCalculator.SUNRISE]
            PrayerCalculator.DHUHR -> times[PrayerCalculator.ASR]
            PrayerCalculator.MAGHRIB -> times[PrayerCalculator.ISHA]
            else -> times[PrayerCalculator.FAJR] + 24 * 3_600_000L
        }
        val end = if (item.before && item.prayer != PrayerCalculator.FAJR) {
            PrayerRepo.iqamaMillis(item.prayer, start, date, iqama)?.let { minOf(it + 10 * 60_000L, next) } ?: next
        } else next
        return start until end
    }

    /**
     * The sunnah of now ([now] = true), or else the next one: tomorrow's first when nothing of today's
     * is left to pray but some were missed; null when today's are all done.
     */
    class Current(val item: Item, val date: LocalDate, val now: Boolean, val startsAt: Long)

    fun current(ctx: Context, nowMillis: Long = System.currentTimeMillis()): Current? {
        val day = day(ctx, nowMillis)
        val times = PrayerRepo.timesFor(ctx, day)
        val iqama = PrayerRepo.iqamaMinutes(ctx)
        // Timed ones only, by when they start; of two starting together the one before the prayer first.
        val left = (items(day) + extras).filter { !untimed(it) && !isDone(ctx, day, it) }
        val windows = left.associateWith { window(it, times, day, iqama) }
            .entries.sortedWith(compareBy({ it.value.first }, { !it.key.before })).associate { it.key to it.value }
        windows.entries.firstOrNull { nowMillis in it.value }?.let { return Current(it.key, day, true, it.value.first) }
        windows.entries.firstOrNull { it.value.first > nowMillis }?.let { return Current(it.key, day, false, it.value.first) }
        if (items(day).all { isDone(ctx, day, it) }) return null
        val tomorrow = day.plusDays(1)
        return Current(FAJR, tomorrow, false, PrayerRepo.timesFor(ctx, tomorrow)[PrayerCalculator.FAJR])
    }

    /** When the sunnah of now next changes (one's time begins or ends), or [Long.MAX_VALUE] for today. */
    fun nextChange(ctx: Context, nowMillis: Long): Long {
        val day = day(ctx, nowMillis)
        val times = PrayerRepo.timesFor(ctx, day)
        val iqama = PrayerRepo.iqamaMinutes(ctx)
        return (items(day) + extras).filter { !untimed(it) }.map { window(it, times, day, iqama) }
            .flatMap { listOf(it.first, it.last + 1) }.filter { it > nowMillis }.minOrNull() ?: Long.MAX_VALUE
    }

    /** Of the other timed sunan, the one of now or else the next (Witr standing for the night prayer). */
    fun currentExtra(ctx: Context, nowMillis: Long = System.currentTimeMillis()): Item {
        val day = day(ctx, nowMillis)
        val times = PrayerRepo.timesFor(ctx, day)
        val iqama = PrayerRepo.iqamaMinutes(ctx)
        val windows = listOf(DUHA, BEFORE_MAGHRIB, WITR).associateWith { window(it, times, day, iqama) }
        return windows.entries.firstOrNull { nowMillis in it.value }?.key
            ?: windows.entries.filter { it.value.first > nowMillis }.minByOrNull { it.value.first }?.key
            ?: WITR
    }

    /** The day the sunan of now belong to: after midnight and before Fajr, still the evening's. */
    fun day(ctx: Context, nowMillis: Long = System.currentTimeMillis()): LocalDate {
        val today = PrayerRepo.today(ctx)
        return if (nowMillis < PrayerRepo.timesFor(ctx, today)[PrayerCalculator.FAJR]) today.minusDays(1) else today
    }

    private const val FILE = "sunnah_log"
    private const val KEEP_DAYS = 70

    fun isDone(ctx: Context, date: LocalDate, item: Item): Boolean = mask(ctx, date) and (1 shl item.key) != 0

    fun toggle(ctx: Context, date: LocalDate, key: Int) {
        if (key !in 0..11) return
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val edit = p.edit().putInt(key(date), mask(ctx, date) xor (1 shl key))
        val oldest = date.minusDays(KEEP_DAYS.toLong()).toEpochDay()
        p.all.keys.filter { it.startsWith("d") }.forEach { k ->
            val day = k.drop(1).toLongOrNull() ?: return@forEach
            if (day < oldest) edit.remove(k)
        }
        edit.apply()
    }

    fun doneRakaat(ctx: Context, date: LocalDate): Int =
        items(date).filter { isDone(ctx, date, it) }.sumOf { it.rakaat }

    private fun mask(ctx: Context, date: LocalDate): Int =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(key(date), 0)

    private fun key(date: LocalDate) = "d${date.toEpochDay()}"

    /** Whether the home screen shows the rawatib card. */
    fun shown(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE).getBoolean("sunnah_card", true)
    fun setShown(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences("global", Context.MODE_PRIVATE).edit().putBoolean("sunnah_card", v).apply()
}

/** Counted things take the plural in Arabic: «10 ركعات», «103 أحاديث», but «12 ركعة». */
internal fun countsFew(n: Int) = n % 100 in 3..10
