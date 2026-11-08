package com.adhan.widget

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The voluntary fasts of a day, from its Hijri date and weekday: Arafah, Tasu'a and Ashura,
 * the white days (13th to 15th), Monday and Thursday, the first days of Dhul-Hijjah, and the six
 * of Shawwal. Never on the days fasting is not allowed (Eid al-Fitr, Eid al-Adha and the days of
 * Tashriq), and none in Ramadan, whose fast is its own.
 */
object Fasting {
    /** The names for [date] (Hijri [month] 1–12, [day]), or empty. */
    fun reasons(date: LocalDate, month: Int, day: Int): List<String> {
        if (month == 9) return emptyList()
        if (month == 10 && day == 1) return emptyList()
        if (month == 12 && day in 10..13) return emptyList()
        return buildList {
            when {
                month == 12 && day == 9 -> add(t("يوم عرفة"))
                month == 12 && day in 1..8 -> add(t("من العشر الأوائل من ذي الحجة"))
                month == 1 && day == 9 -> add(t("تاسوعاء"))
                month == 1 && day == 10 -> add(t("عاشوراء"))
                month == 10 && day == 2 -> add(t("أول الست من شوال"))
            }
            if (day in 13..15) add(t("من الأيام البيض"))
            when (date.dayOfWeek) {
                DayOfWeek.MONDAY -> add(t("الاثنين"))
                DayOfWeek.THURSDAY -> add(t("الخميس"))
                else -> Unit
            }
        }
    }

    fun reasons(date: LocalDate, zone: java.time.ZoneId): List<String> {
        val h = Hijri.parts(date, zone)
        return reasons(date, h.month, h.day)
    }
}
