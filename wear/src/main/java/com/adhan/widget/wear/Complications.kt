package com.adhan.widget.wear

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import com.adhan.widget.PrayerCalculator
import com.adhan.widget.WatchFace
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** What Mithana offers a watch face; each kind has a class of its own, as the picker lists them by class. */
abstract class FaceSource : SuspendingTimelineComplicationDataSourceService() {
    /** [data] shows until [until], then the next one. */
    protected class Entry(val until: Long, val data: ComplicationData)

    protected abstract val types: Set<ComplicationType>

    /** From the phone's place, so nothing is shown before it comes, rather than Makkah's times as if they were the user's. */
    protected open val needsPlace = true

    protected abstract fun entries(type: ComplicationType, now: Long): List<Entry>
    protected abstract fun preview(type: ComplicationType, now: Long): ComplicationData

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val type = request.complicationType
        if (type !in types) return null
        if (needsPlace && !WearSettings.hasPlace(this)) return ComplicationDataTimeline(NoDataComplicationData(), emptyList())
        val all = entries(type, System.currentTimeMillis())
        val first = all.firstOrNull() ?: return null
        // The first is the default; each later one takes over once the one before has ended.
        return ComplicationDataTimeline(first.data, all.zipWithNext { a, b ->
            TimelineEntry(TimeInterval(Instant.ofEpochMilli(a.until), Instant.ofEpochMilli(b.until)), b.data)
        })
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type in types) preview(type, System.currentTimeMillis()) else null

    protected fun plain(s: String): ComplicationText = PlainComplicationText.Builder(s).build()

    /** «0:35», counted by the watch face itself. */
    protected fun countdown(at: Long, around: String? = null): ComplicationText =
        TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.STOPWATCH, CountDownTimeReference(Instant.ofEpochMilli(at)))
            .setMinimumTimeUnit(TimeUnit.MINUTES)
            .setDisplayAsNow(false)
            .apply { if (around != null) setText(around) }
            .build()

    /** [title] over [text]; [ring] is how full the ring round them is. */
    protected fun short(type: ComplicationType, title: String, text: ComplicationText, desc: ComplicationText, ring: Float = 0f): ComplicationData =
        if (type == ComplicationType.RANGED_VALUE) {
            RangedValueComplicationData.Builder(ring, 0f, 1f, desc).setTitle(plain(title)).setText(text).setTapAction(MainActivity.open(this)).build()
        } else {
            ShortTextComplicationData.Builder(text, desc).setTitle(plain(title)).setTapAction(MainActivity.open(this)).build()
        }

    protected fun long(text: ComplicationText, title: ComplicationText? = null): ComplicationData =
        LongTextComplicationData.Builder(text, text).setTitle(title).setTapAction(MainActivity.open(this)).build()

    companion object {
        private val ALL = listOf(
            NextPrayerComplication::class.java, TimeLeftComplication::class.java, IqamaComplication::class.java, HijriComplication::class.java,
            GregorianComplication::class.java, SunriseComplication::class.java, LastThirdComplication::class.java,
            TasbihComplication::class.java, QiblaComplication::class.java,
        )

        /** The times, the place or the language changed. */
        fun refresh(ctx: Context) = ALL.forEach {
            ComplicationDataSourceUpdateRequester.create(ctx, ComponentName(ctx, it)).requestUpdateAll()
        }
    }
}

/** The sources that wait for a prayer (or its iqama). */
abstract class WaitSource : FaceSource() {
    override val types = setOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT, ComplicationType.RANGED_VALUE)
    protected open val withIqama = false

    protected abstract fun data(type: ComplicationType, s: WatchFace.Span, ring: Float): ComplicationData

    override fun entries(type: ComplicationType, now: Long): List<Entry> =
        DayTimes.spans(this, now, withIqama).flatMapIndexed { i, s ->
            // A ring fills in steps, the next few waits only: the source is asked again at every prayer.
            if (type != ComplicationType.RANGED_VALUE || i >= STEPPED) return@flatMapIndexed listOf(Entry(s.at, data(type, s, s.gone(maxOf(now, s.from)))))
            (1..STEPS).map { s.from + (s.at - s.from) * it / STEPS }.filter { it > now }.map { until ->
                Entry(until, data(type, s, s.gone(until - (s.at - s.from) / STEPS)))
            }
        }

    override fun preview(type: ComplicationType, now: Long): ComplicationData =
        data(type, WatchFace.Span(now - 80 * 60_000L, now + 35 * 60_000L - 1, PrayerCalculator.DHUHR, WEDNESDAY, withIqama), 0.7f)

    private companion object {
        const val STEPS = 16
        const val STEPPED = 3
        /** Any day but Friday, whose Dhuhr has another name. */
        val WEDNESDAY: LocalDate = LocalDate.of(2026, 1, 7)
    }
}

/** The next prayer. Short: «الظهر» over «11:40». Long: «الظهر 11:40 ص» with a countdown. */
class NextPrayerComplication : WaitSource() {
    override fun data(type: ComplicationType, s: WatchFace.Span, ring: Float): ComplicationData {
        val name = WearText.name(this, s.prayer, s.date)
        val zone = WearSettings.place(this).zone
        val line = plain("$name ${WearText.timeLine(this, s.at, zone)}")
        return if (type == ComplicationType.LONG_TEXT) long(line, countdown(s.at))
        else short(type, name, plain(WearText.time(this, s.at, zone).first), line, ring)
    }

    /** The real one: a made-up time would look wrong beside its prayer's name. */
    override fun preview(type: ComplicationType, now: Long) = DayTimes.spans(this, now, iqama = false).first().let { data(type, it, it.gone(now)) }
}

/** The time left until the next prayer: «الظهر» over «0:35». */
open class TimeLeftComplication : WaitSource() {
    override fun data(type: ComplicationType, s: WatchFace.Span, ring: Float): ComplicationData {
        val left = countdown(s.at, getString(R.string.left_fmt, "^1", WearText.spanName(this, s)))
        if (type == ComplicationType.LONG_TEXT) return long(left)
        return short(type, if (s.iqama) getString(R.string.iqama) else WearText.name(this, s.prayer, s.date), countdown(s.at), left, ring)
    }
}

/** The same, and from each adhan to its iqama first. */
class IqamaComplication : TimeLeftComplication() {
    override val withIqama = true
}

/** A date: the day under its month. It turns at midnight, as on the phone. */
abstract class DateSource : FaceSource() {
    override val types = setOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT)
    override val needsPlace = false

    /** Whose midnight turns it. */
    protected open fun zone(): ZoneId = WearSettings.zone(this)

    protected abstract fun month(date: LocalDate): String
    protected abstract fun day(date: LocalDate): String
    protected abstract fun full(date: LocalDate): String

    private fun data(type: ComplicationType, date: LocalDate) = plain(full(date)).let {
        if (type == ComplicationType.LONG_TEXT) long(it) else short(type, month(date), plain(day(date)), it)
    }

    override fun entries(type: ComplicationType, now: Long): List<Entry> {
        val zone = zone()
        val today = today(now)
        return (0L..3L).map { today.plusDays(it) }.map { Entry(startOf(it.plusDays(1), zone), data(type, it)) }
    }

    override fun preview(type: ComplicationType, now: Long) = data(type, today(now))

    private fun today(now: Long) = Instant.ofEpochMilli(now).atZone(zone()).toLocalDate()

    private fun startOf(date: LocalDate, zone: ZoneId) = date.atStartOfDay(zone).toInstant().toEpochMilli()
}

class HijriComplication : DateSource() {
    override fun month(date: LocalDate) = WearText.hijriMonthShort(this, date)
    override fun day(date: LocalDate) = WearText.hijri(this, date, "d")
    override fun full(date: LocalDate) = WearText.hijri(this, date, "d MMMM y")
}

class GregorianComplication : DateSource() {
    /** The watch's own: it stands beside the watch's clock. */
    override fun zone(): ZoneId = ZoneId.systemDefault()

    override fun month(date: LocalDate) = WearText.gregorian(this, date, "MMM")
    override fun day(date: LocalDate) = WearText.gregorian(this, date, "d")
    override fun full(date: LocalDate) = WearText.gregorian(this, date, "EEEE d MMMM")
}

/** One time of the day or night that isn't a prayer's. */
abstract class MomentSource : FaceSource() {
    override val types = setOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT)
    protected abstract val shortName: Int
    protected abstract val fullName: Int

    /** Each day's time, and until when it is the one to show. */
    protected abstract fun moments(days: List<LongArray>): List<Pair<Long, Long>>

    private fun data(type: ComplicationType, at: Long): ComplicationData {
        val zone = WearSettings.place(this).zone
        val line = plain("${getString(fullName)} ${WearText.timeLine(this, at, zone)}")
        return if (type == ComplicationType.LONG_TEXT) long(line)
        else short(type, getString(shortName), plain(WearText.time(this, at, zone).first), line)
    }

    private fun coming(now: Long) = moments(DayTimes.days(now, WearSettings.place(this)).map { it.second }).filter { it.second > now }

    override fun entries(type: ComplicationType, now: Long) = coming(now).map { (at, until) -> Entry(until, data(type, at)) }

    override fun preview(type: ComplicationType, now: Long) = data(type, coming(now).first().first)
}

class SunriseComplication : MomentSource() {
    override val shortName = R.string.sunrise
    override val fullName = R.string.sunrise
    override fun moments(days: List<LongArray>) = days.map { it[PrayerCalculator.SUNRISE] to it[PrayerCalculator.SUNRISE] }
}

/** When the last third of the night begins; it stays until Fajr ends the night. */
class LastThirdComplication : MomentSource() {
    override val shortName = R.string.last_third_short
    override val fullName = R.string.last_third
    override fun moments(days: List<LongArray>) = days.zipWithNext { a, b ->
        val fajr = b[PrayerCalculator.FAJR]
        WatchFace.lastThird(a[PrayerCalculator.MAGHRIB], fajr) to fajr
    }
}

/** A page of the app one tap from the watch face. */
abstract class ShortcutSource(private val tool: Tool) : FaceSource() {
    override val types = setOf(ComplicationType.MONOCHROMATIC_IMAGE, ComplicationType.SMALL_IMAGE, ComplicationType.SHORT_TEXT)
    override val needsPlace = false

    override fun entries(type: ComplicationType, now: Long) = listOf(Entry(Long.MAX_VALUE, preview(type, now)))

    override fun preview(type: ComplicationType, now: Long): ComplicationData {
        val icon = Icon.createWithResource(this, tool.icon)
        val name = plain(getString(tool.title))
        val tap = MainActivity.open(this, tool)
        return when (type) {
            ComplicationType.SMALL_IMAGE ->
                SmallImageComplicationData.Builder(SmallImage.Builder(icon, SmallImageType.ICON).build(), name).setTapAction(tap).build()
            ComplicationType.SHORT_TEXT ->
                ShortTextComplicationData.Builder(name, name).setMonochromaticImage(MonochromaticImage.Builder(icon).build()).setTapAction(tap).build()
            else -> MonochromaticImageComplicationData.Builder(MonochromaticImage.Builder(icon).build(), name).setTapAction(tap).build()
        }
    }
}

class TasbihComplication : ShortcutSource(Tool.TASBIH)
class QiblaComplication : ShortcutSource(Tool.QIBLA)
