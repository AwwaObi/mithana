package com.adhan.widget.wear

import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInt32
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.adhan.widget.WatchFace
import com.google.common.util.concurrent.ListenableFuture
import java.time.Instant

/**
 * The next prayer on a tile: the Hijri date, its name, its time and a live countdown; after each
 * adhan, the same for its iqama first. One timeline entry per wait, so the tile moves on by itself.
 */
class NextPrayerTile : TileService() {
    private val version = "1"

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        CallbackToFutureAdapter.getFuture { c ->
            c.set(tile())
            "tile"
        }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        CallbackToFutureAdapter.getFuture { c ->
            c.set(ResourceBuilders.Resources.Builder().setVersion(version).build())
            "res"
        }

    private fun tile(): TileBuilders.Tile {
        // No place from the phone yet: what to do, rather than Makkah's times as if they were the
        // user's. The times come with the first settings (they ask for the tile again).
        if (!WearSettings.hasPlace(this)) {
            return TileBuilders.Tile.Builder()
                .setResourcesVersion(version)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(frame(message(getString(R.string.open_phone)))))
                .build()
        }
        val now = System.currentTimeMillis()
        val coming = DayTimes.spans(this, now, iqama = true)
        val timeline = TimelineBuilders.Timeline.Builder()
        var start = now
        for (s in coming) while (start < s.at) {
            // Midnight parts a wait in two: the date over it is the new day's.
            val today = WearText.today(this, start)
            val end = minOf(s.at, today.plusDays(1).atStartOfDay(WearSettings.zone(this)).toInstant().toEpochMilli())
            timeline.addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setValidity(TimelineBuilders.TimeInterval.Builder().setStartMillis(start).setEndMillis(end).build())
                    .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(layout(s, today)).build())
                    .build(),
            )
            start = end
        }
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(version)
            .setTileTimeline(timeline.build())
            // Ask again once the last entry ends (tomorrow's Isha at the latest).
            .setFreshnessIntervalMillis((start - now).coerceAtLeast(60 * 60_000L))
            .build()
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = true) =
        LayoutElementBuilders.Text.Builder()
            .setText(s)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(sp(size))
                    .setColor(argb(color))
                    .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                    .build(),
            )
            .build()

    /** «بعد 2:15», counted down by the watch itself (no wake-ups). */
    private fun countdown(at: Long): LayoutElementBuilders.Text {
        val fmt = getString(R.string.after_fmt)
        val before = fmt.substringBefore("%1\$s")
        val after = fmt.substringAfter("%1\$s", "")
        val left = DynamicInstant.platformTimeWithSecondsPrecision().durationUntil(DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(at + 59_999)))
        val two = DynamicInt32.IntFormatter.Builder().setMinIntegerDigits(2).build()
        val dyn = DynamicString.constant(before)
            .concat(left.hoursPart.format())
            .concat(DynamicString.constant(":"))
            .concat(left.minutesPart.format(two))
            .concat(DynamicString.constant(after))
        return LayoutElementBuilders.Text.Builder()
            .setText(
                TypeBuilders.StringProp.Builder(before.trim()).setDynamicValue(dyn).build(),
            )
            .setLayoutConstraintsForDynamicText(TypeBuilders.StringLayoutConstraint.Builder(before + "00:00" + after).build())
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder().setSize(sp(15f)).setColor(argb(IVORY_DIM)).build(),
            )
            .build()
    }

    /** [today]: the Hijri date at the top is that day's. */
    private fun layout(s: WatchFace.Span, today: java.time.LocalDate): LayoutElementBuilders.LayoutElement {
        val zone = WearSettings.place(this).zone
        val (number, suffix) = WearText.time(this, s.at, zone)
        // A tile's row isn't mirrored for right-to-left languages: put «ص/م» on the left there by hand.
        val rtl = resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val parts = buildList {
            // 34/20sp: still inside the round edge at the largest font size (sp grows with it).
            add(text(number, 34f, IVORY))
            if (suffix != null) {
                add(LayoutElementBuilders.Spacer.Builder().setWidth(dp(5f)).build())
                add(text(suffix, 20f, IVORY))
            }
        }.let { if (rtl) it.reversed() else it }
        val time = LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        parts.forEach { time.addContent(it) }
        val column = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text(WearText.hijri(this, today, "d MMMM"), 13f, IVORY_DIM, bold = false))
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
            .addContent(text(WearText.spanName(this, s), if (s.iqama) 18f else 22f, TEAL))
            .addContent(time.build())
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
            .addContent(countdown(s.at))
            .build()
        return frame(column)
    }

    /** A sentence, wrapped inside the round edge. */
    private fun message(s: String) = LayoutElementBuilders.Text.Builder()
        .setText(s)
        .setMaxLines(4)
        .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
        .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(16f)).setColor(argb(IVORY)).build())
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder().setPadding(
                ModifiersBuilders.Padding.Builder().setStart(dp(28f)).setEnd(dp(28f)).build(),
            ).build(),
        )
        .build()

    /** The tile's black ground, with [content] in the middle; a tap opens the app. */
    private fun frame(content: LayoutElementBuilders.LayoutElement): LayoutElementBuilders.LayoutElement {
        val open = ModifiersBuilders.Clickable.Builder()
            .setId("open")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .build(),
                    )
                    .build(),
            )
            .build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(open)
                    .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(BLACK)).build())
                    .build(),
            )
            .addContent(content)
            .build()
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val IVORY = 0xFFF4EFE4.toInt()
        const val IVORY_DIM = 0xB3F4EFE4.toInt()
        const val TEAL = 0xFF6FC2B8.toInt()
    }
}
