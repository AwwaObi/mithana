package com.adhan.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Gentle reminders besides the prayers: the morning and evening adhkar (some minutes after Fajr
 * and Asr), Surat al-Kahf on Friday morning, and the last hour before Maghrib on Friday. All off
 * until turned on in the alerts screen.
 */
object Nudges {
    const val MORNING = 1
    const val EVENING = 2
    const val KAHF = 3
    const val FRIDAY_HOUR = 4
    const val DUHA = 5
    const val WITR = 6
    const val LAST_THIRD = 7
    const val WIRD = 8
    /** The night before a voluntary fast (Arafah, Ashura, the white days…). */
    const val FAST = 9
    /** The same, for every Monday and Thursday. */
    const val MON_THU = 10
    const val SUHOOR = 11
    const val IFTAR = 12
    /** Waking up, at a time of day the user picks ([minutes] is then minutes after midnight). */
    const val WAKE = 13
    /** Today's review of what is memorised, some minutes after Asr (only once surahs are marked). */
    const val HIFZ = 14

    private const val CHANNEL = "nudges"
    /** One notification per kind (this + the kind): two can be due at the same minute, and neither may replace the other. */
    private const val ID = 1100

    /** The fasting reminder goes out this long after Isha. */
    private const val FAST_AFTER_ISHA_MS = 30 * 60_000L

    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    fun on(ctx: Context, kind: Int) = sp(ctx).getBoolean("nudge_$kind", false)
    fun setOn(ctx: Context, kind: Int, v: Boolean) = sp(ctx).edit().putBoolean("nudge_$kind", v).apply()

    fun anyOn(ctx: Context) = listOf(MORNING, EVENING, KAHF, FRIDAY_HOUR, DUHA, WITR, LAST_THIRD, WIRD, FAST, MON_THU, SUHOOR, IFTAR, WAKE, HIFZ).any { on(ctx, it) }

    /** Minutes after Fajr (morning), Asr (evening), sunrise (Duha) or Isha (Witr). */
    fun minutes(ctx: Context, kind: Int) = sp(ctx).getInt("nudge_min_$kind", defaultMinutes(kind))

    private fun defaultMinutes(kind: Int) = when (kind) {
        DUHA -> 60
        WITR -> 90
        WIRD -> 30
        HIFZ -> 30
        SUHOOR -> 45
        WAKE -> 7 * 60
        else -> 20
    }
    fun setMinutes(ctx: Context, kind: Int, m: Int) = sp(ctx).edit().putInt("nudge_min_$kind", m).apply()

    /** The planned reminders for these days (pure, so it is unit-tested). */
    fun plan(
        days: List<Pair<LocalDate, LongArray>>,
        on: (Int) -> Boolean,
        minutes: (Int) -> Int,
        /** Whether the day after has a voluntary fast (as far as the chosen reminders go). */
        fastNext: (LocalDate) -> Boolean = { false },
        /** Whether this day is in Ramadan. */
        ramadan: (LocalDate) -> Boolean = { false },
        /** For the wake-up reminder, which is a time of day. */
        zone: java.time.ZoneId = java.time.ZoneOffset.UTC,
    ): List<AlertScheduler.Event> = days.mapIndexed { i, (date, times) ->
        // The night after this day ends at the next day's Fajr (about a day later for the last).
        val nextFajr = days.getOrNull(i + 1)?.second?.get(PrayerCalculator.FAJR) ?: (times[PrayerCalculator.FAJR] + 24 * 3_600_000L)
        Triple(date, times, nextFajr)
    }.flatMap { (date, times, nextFajr) ->
        buildList {
            val min = 60_000L
            if (on(WAKE)) {
                val m = minutes(WAKE).coerceIn(0, 24 * 60 - 1)
                add(event(date.atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli(), WAKE))
            }
            if (on(MORNING)) {
                // Never later than shortly before sunrise.
                val at = minOf(times[PrayerCalculator.FAJR] + minutes(MORNING) * min, times[PrayerCalculator.SUNRISE] - 10 * min)
                add(event(at, MORNING))
            }
            if (on(EVENING)) {
                val at = minOf(times[PrayerCalculator.ASR] + minutes(EVENING) * min, times[PrayerCalculator.MAGHRIB] - 10 * min)
                add(event(at, EVENING))
            }
            if ((on(FAST) || on(MON_THU)) && fastNext(date)) add(event(times[PrayerCalculator.ISHA] + FAST_AFTER_ISHA_MS, FAST))
            if (ramadan(date)) {
                if (on(SUHOOR)) add(event(times[PrayerCalculator.FAJR] - minutes(SUHOOR) * min, SUHOOR))
                if (on(IFTAR)) add(event(times[PrayerCalculator.MAGHRIB], IFTAR))
            }
            if (on(WIRD)) add(event(minOf(times[PrayerCalculator.FAJR] + minutes(WIRD) * min, times[PrayerCalculator.SUNRISE] + 60 * min), WIRD))
            // The memorised review after Asr, never later than shortly before Maghrib.
            if (on(HIFZ)) add(event(minOf(times[PrayerCalculator.ASR] + minutes(HIFZ) * min, times[PrayerCalculator.MAGHRIB] - 10 * min), HIFZ))
            if (on(DUHA)) {
                val at = minOf(times[PrayerCalculator.SUNRISE] + minutes(DUHA) * min, times[PrayerCalculator.DHUHR] - 20 * min)
                add(event(at, DUHA))
            }
            if (on(WITR)) add(event(minOf(times[PrayerCalculator.ISHA] + minutes(WITR) * min, nextFajr - 30 * min), WITR))
            if (on(LAST_THIRD)) {
                val night = nextFajr - times[PrayerCalculator.MAGHRIB]
                add(event(nextFajr - night / 3, LAST_THIRD))
            }
            if (date.dayOfWeek == DayOfWeek.FRIDAY) {
                if (on(KAHF)) add(event(times[PrayerCalculator.SUNRISE] + 60 * min, KAHF))
                if (on(FRIDAY_HOUR)) add(event(times[PrayerCalculator.MAGHRIB] - 60 * min, FRIDAY_HOUR))
            }
        }
    }

    /** The fasts of [date] the reminders cover: Monday and Thursday only when that one is on. */
    fun fastNames(ctx: Context, date: LocalDate): List<String> {
        val zone = AppPrefs.location(ctx).zoneId
        val weekly = setOf(t("الاثنين"), t("الخميس"))
        return Fasting.reasons(date, zone).filter { name ->
            if (name in weekly) on(ctx, MON_THU) else on(ctx, FAST)
        }
    }

    private fun event(at: Long, kind: Int) = AlertScheduler.Event(at, -1, at, reminder = false, nudge = kind)

    /** The day whose Isha the fasting reminder due [at] follows: with a late Isha it can go out after midnight. */
    internal fun fastEve(at: Long, days: List<Pair<LocalDate, LongArray>>): LocalDate? =
        days.firstOrNull { (_, times) -> times[PrayerCalculator.ISHA] + FAST_AFTER_ISHA_MS == at }?.first

    /** [at]: when it was due. */
    fun post(ctx: Context, kind: Int, test: Boolean = false, at: Long = System.currentTimeMillis()) {
        if (!Notifier.canNotify(ctx)) return
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(t("تذكير الأذكار والجمعة"))
                .build(),
        )
        val (title, text, tab) = when (kind) {
            MORNING -> Triple(t("أذكار الصباح"), t("وقت أذكار الصباح، اضغط لفتحها"), MainActivity.TAB_ADHKAR)
            WAKE -> Triple(t("أذكار الاستيقاظ"), t("اضغط لفتح أذكار الاستيقاظ"), MainActivity.TAB_WAKE)
            EVENING -> Triple(t("أذكار المساء"), t("وقت أذكار المساء، اضغط لفتحها"), MainActivity.TAB_ADHKAR)
            KAHF -> Triple(t("سورة الكهف"), t("يوم الجمعة: اقرأ سورة الكهف، وأكثر من الصلاة على النبي ﷺ"), MainActivity.TAB_KAHF)
            DUHA -> Triple(t("صلاة الضحى"), t("وقت صلاة الضحى، ركعتان أو أكثر"), null)
            WITR -> Triple(t("الوتر"), t("لا تنسَ الوتر قبل أن تنام"), null)
            FAST -> {
                val today = PrayerRepo.today(ctx)
                val eve = fastEve(at, listOf(today.minusDays(1), today).map { it to PrayerRepo.timesFor(ctx, it) }) ?: today
                Triple(t("صيام الغد"), t("غداً {0}، يُستحب صيامه", fastNames(ctx, eve.plusDays(1)).joinToString(t(" و"))), null)
            }
            SUHOOR -> Triple(t("السحور"), t("قرب الفجر: تسحّروا فإن في السحور بركة"), null)
            IFTAR -> Triple(t("الإفطار"), t("حان وقت الإفطار، تقبّل الله صيامك"), null)
            WIRD -> Triple(t("ورد اليوم من الختمة"), Khatma.line(ctx, PrayerRepo.today(ctx)) ?: t("افتح المصحف لورد اليوم"), MainActivity.TAB_QURAN)
            HIFZ -> Triple(t("مراجعة الحفظ"), t("وقت مراجعة محفوظك، اضغط لفتح مراجعة المحفوظ"), MainActivity.TAB_HIFZ)
            LAST_THIRD -> Triple(t("الثلث الأخير من الليل"), t("بدأ الثلث الأخير: وقت قيام الليل والدعاء"), null)
            else -> Triple(t("ساعة الإجابة"), t("آخر ساعة من يوم الجمعة قبل المغرب، أكثر فيها من الدعاء"), null)
        }
        val open = PendingIntent.getActivity(
            ctx, 20 + kind,
            Intent(ctx, MainActivity::class.java).apply {
                if (tab != null) putExtra(MainActivity.EXTRA_TAB, tab)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setColor(ContextCompat.getColor(ctx, R.color.notify_gold))
            .setContentTitle((if (test) t("تجربة · ") else "") + title)
            .setContentText(text)
            // The qiyam and Duha reminders: one of their hadiths or verses under the line, opened up.
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                when (kind) {
                    LAST_THIRD -> text + "\n\n" + AdhanTexts.forNight(ctx, System.currentTimeMillis() / 60_000 * 60_000)
                    DUHA -> text + "\n\n" + AdhanTexts.forDuha(ctx, System.currentTimeMillis() / 60_000 * 60_000)
                    else -> text
                },
            ))
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setTimeoutAfter(3 * 3_600_000L)
            .setAutoCancel(true)
            .setLocalOnly(kind in WatchPlan.NUDGES && WearLink.watchExtras(ctx))
            .build()
        Notifier.post(ctx, ID + kind, n)
    }
}
