package com.adhan.widget.wear

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import java.time.Instant
import java.time.LocalDate

/**
 * The next prayer on a watch face. Short: «الظهر» over «11:40». Long: «الظهر 11:40 ص» with a
 * countdown the watch face counts itself. One timeline entry per coming prayer.
 */
class NextPrayerComplication : SuspendingTimelineComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val type = request.complicationType
        if (type != ComplicationType.SHORT_TEXT && type != ComplicationType.LONG_TEXT) return null
        // No place from the phone yet: nothing, rather than Makkah's times as if they were the user's.
        if (!WearSettings.hasPlace(this)) return ComplicationDataTimeline(NoDataComplicationData(), emptyList())
        val now = System.currentTimeMillis()
        val coming = DayTimes.upcoming(now, WearSettings.place(this))
        if (coming.isEmpty()) return null
        var start = now
        val entries = coming.drop(1).let { rest ->
            // The first prayer is the default; each later one takes over once the one before has come.
            start = coming.first().second
            rest.map { (i, at, date) ->
                val e = TimelineEntry(TimeInterval(Instant.ofEpochMilli(start), Instant.ofEpochMilli(at)), data(type, i, at, date))
                start = at
                e
            }
        }
        val (i0, at0, d0) = coming.first()
        return ComplicationDataTimeline(data(type, i0, at0, d0), entries)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type != ComplicationType.SHORT_TEXT && type != ComplicationType.LONG_TEXT) null else
        data(type, 2, System.currentTimeMillis() + 2 * 3_600_000L, LocalDate.now())

    /** [type] is SHORT_TEXT or LONG_TEXT (checked by the callers). */
    private fun data(type: ComplicationType, i: Int, at: Long, date: LocalDate): ComplicationData {
        val name = WearText.name(this, i, date)
        val zone = WearSettings.place(this).zone
        val desc = PlainComplicationText.Builder("$name ${WearText.timeLine(this, at, zone)}").build()
        val tap = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                PlainComplicationText.Builder(WearText.time(this, at, zone).first).build(), desc,
            ).setTitle(PlainComplicationText.Builder(name).build()).setTapAction(tap).build()
            else -> LongTextComplicationData.Builder(desc, desc)
                .setTitle(
                    TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.SHORT_DUAL_UNIT, CountDownTimeReference(Instant.ofEpochMilli(at))).build(),
                )
                .setTapAction(tap)
                .build()
        }
    }
}
