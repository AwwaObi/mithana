package com.adhan.widget

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.content.res.Configuration
import android.widget.RemoteViews

/**
 * One provider per entry in the widget picker; they only differ in their default size
 * (the prayer_widget_..._info.xml files). Every widget is drawn by size, so all of them share this code.
 */
open class PrayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        runInBackground(this) {
            try {
                ids.forEach { updateSafely(ctx, mgr, it) }
            } finally {
                UpdateScheduler.scheduleNext(ctx)
            }
        }
    }

    /** Called by the launcher whenever the user resizes the widget. */
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) {
        HiddenWidgets.show(ctx, id)
        runInBackground(this) {
            updateWidget(ctx, mgr, id)
            // The new size may show a dhikr or the iqama bar, or stop showing it: redraw times change.
            UpdateScheduler.scheduleNext(ctx)
        }
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        ids.forEach { WidgetStyle.delete(ctx, it); HiddenWidgets.show(ctx, it) }
    }

    override fun onRestored(ctx: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        runCatching { WidgetStyle.moveRestored(ctx, oldWidgetIds, newWidgetIds) }
    }

    override fun onDisabled(ctx: Context) {
        // Only this picker entry has no widgets left; others may still need the alarm.
        if (ids(ctx).isEmpty()) UpdateScheduler.cancel(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_REFRESH) {
            runInBackground(this) { updateAllNow(ctx) }
            return
        }
        val id = when (intent.action) {
            WidgetPin.ACTION_PINNED -> intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID,
            )
            ACTION_DHIKR_COUNT, ACTION_NEXT_DHIKR, ACTION_NEXT_TEXT, ACTION_TOGGLE_PRAYER, ACTION_TOGGLE_SUNNAH, ACTION_SWAP_TRAVEL ->
                intent.getIntExtra(EXTRA_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            else -> return
        }
        val mgr = AppWidgetManager.getInstance(ctx)
        val provider = mgr.getAppWidgetInfo(id)?.provider ?: return
        if (provider.packageName != ctx.packageName || PROVIDERS.none { it.name == provider.className }) return
        // The change and its redraw together, in order, off the main thread.
        runInBackground(this) { handle(ctx, mgr, intent, id) }
    }

    private fun handle(ctx: Context, mgr: AppWidgetManager, intent: Intent, id: Int) {
        if (intent.action == ACTION_DHIKR_COUNT) {
            val style = WidgetStyle.load(ctx, id)
            style.dhikrCount = (style.dhikrCount + 1).coerceAtMost(9999)
            style.write(ctx, "$id.")
            updateWidget(ctx, mgr, id)
        }
        if (intent.action == ACTION_NEXT_DHIKR) {
            val style = WidgetStyle.load(ctx, id)
            style.dhikrIndex += 1
            style.write(ctx, "$id.")
            updateWidget(ctx, mgr, id)
        }
        if (intent.action == ACTION_NEXT_TEXT) {
            // The next ayah / hadith / dua; it stays for the rest of the day, then the day's own one returns.
            val style = WidgetStyle.load(ctx, id)
            style.textIndex = WidgetRenderer.textOffset(ctx, style) + 1
            style.textDay = WidgetRenderer.textToday(ctx)
            style.write(ctx, "$id.")
            updateWidget(ctx, mgr, id)
        }
        if (intent.action == ACTION_TOGGLE_PRAYER) {
            val prayer = intent.getIntExtra(EXTRA_PRAYER, -1)
            if (prayer in 0..5 && prayer != PrayerCalculator.SUNRISE) {
                val today = PrayerRepo.today(ctx)
                PrayerLog.toggle(ctx, today, prayer)
                if (PrayerLog.isChecked(ctx, today, prayer)) PrayerCheck.dismiss(ctx, today, prayer)
                updateAllNow(ctx)
            }
        }
        if (intent.action == ACTION_TOGGLE_SUNNAH) {
            val key = intent.getIntExtra(EXTRA_PRAYER, -1)
            if (key in 0..11) {
                Sunnah.toggle(ctx, Sunnah.day(ctx), key)
                updateAllNow(ctx)  // every rawatib widget shows the same day
            }
        }
        // A widget just added from the app: it takes the design chosen there.
        if (intent.action == WidgetPin.ACTION_PINNED) {
            val layout = intent.getIntExtra(WidgetPin.EXTRA_LAYOUT, WidgetStyle.LAYOUT_AUTO)
            WidgetStyle.load(ctx, id).apply { this.layout = layout }.save(ctx, id)
            updateWidget(ctx, mgr, id)
            // The design decides what it shows (dhikr, iqama bar, clock…), so its redraw times too.
            UpdateScheduler.scheduleNext(ctx)
        }
        if (intent.action == ACTION_SWAP_TRAVEL) {
            val away = AppPrefs.travel(ctx)
            if (away != null) {
                val home = AppPrefs.location(ctx)
                AppPrefs.setLocation(ctx, away.name, away.lat, away.lng, away.zoneId.id)
                AppPrefs.setTravel(ctx, City(home.name, home.lat, home.lng, home.zoneId.id))
                timesChanged(ctx, now = true)
                AlertScheduler.scheduleNext(ctx)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.adhan.widget.REFRESH"
        const val ACTION_DHIKR_COUNT = "com.adhan.widget.DHIKR_COUNT"
        const val ACTION_NEXT_DHIKR = "com.adhan.widget.NEXT_DHIKR"
        /** A tap on a widget's text (ayah, hadith, dua): the next one. */
        const val ACTION_NEXT_TEXT = "com.adhan.widget.NEXT_TEXT"
        const val ACTION_TOGGLE_PRAYER = "com.adhan.widget.TOGGLE_PRAYER"
        const val ACTION_SWAP_TRAVEL = "com.adhan.widget.SWAP_TRAVEL"
        const val ACTION_TOGGLE_SUNNAH = "com.adhan.widget.TOGGLE_SUNNAH"
        /** A tap set to do nothing (Widgets tab «لا شيء»): received and ignored. */
        const val ACTION_NO_TAP = "com.adhan.widget.NO_TAP"
        const val EXTRA_ID = "widget_id"
        const val EXTRA_PRAYER = "widget_prayer"

        val PROVIDERS = listOf(
            PrayerWidgetProvider::class.java,
            PrayerWidgetSmall::class.java,
            PrayerWidgetStrip::class.java,
            PrayerWidgetMini::class.java,
            PrayerWidgetBanner::class.java,
            PrayerWidgetTall::class.java,
            PrayerWidgetSquare::class.java,
            PrayerWidgetBoard::class.java,
            PrayerWidgetWide::class.java,
            PrayerWidgetLarge::class.java,
            PrayerWidgetWide3::class.java,
            PrayerWidgetWide4::class.java,
            PrayerWidgetFull::class.java,
        )

        /** Every placed widget, from all picker entries. */
        fun ids(ctx: Context): IntArray {
            val mgr = AppWidgetManager.getInstance(ctx)
            return HiddenWidgets.filter(ctx, PROVIDERS.flatMap { mgr.getAppWidgetIds(ComponentName(ctx, it)).toList() }.toIntArray())
        }

        /** One background thread for [refreshLayout]: its redraws never run on the caller's (often the UI) thread, nor two at once. */
        private val layoutRefresher = java.util.concurrent.Executors.newSingleThreadExecutor()

        /**
         * Redraws only the placed widgets of design [layout] (when what only they show changed), in
         * the background: it is called while reading in the Mushaf, page after page.
         */
        fun refreshLayout(ctx: Context, layout: Int) {
            val app = ctx.applicationContext
            layoutRefresher.execute { refreshLayoutNow(app, layout) }
        }

        /** [refreshLayout] on the caller's thread (a receiver's own background work, under goAsync). */
        fun refreshLayoutNow(ctx: Context, layout: Int) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(ctx)
                ids(ctx).filter { WidgetStyle.load(ctx, it).layout == layout }.forEach { updateWidget(ctx, mgr, it) }
            }
        }

        /**
         * Runs [work] on the widgets' background thread and keeps [receiver] alive (goAsync) until
         * it ends: drawing widgets is too slow for the main thread.
         */
        fun runInBackground(receiver: BroadcastReceiver, work: () -> Unit) {
            val pending = receiver.goAsync()
            layoutRefresher.execute {
                try {
                    work()
                } finally {
                    pending.finish()
                }
            }
        }

        /** Redraws every placed widget, in the background (it is often called from the UI thread). */
        fun updateAll(ctx: Context) {
            val app = ctx.applicationContext
            layoutRefresher.execute { updateAllNow(app) }
        }

        /** Redraws one widget, in the background. */
        fun updateOne(ctx: Context, id: Int) {
            val app = ctx.applicationContext
            layoutRefresher.execute { updateWidget(app, AppWidgetManager.getInstance(app), id) }
        }

        /**
         * The place or the times changed (a city, the travel city, the method, the user's minutes, a
         * restore, a clock or language change): every widget that follows the times, the khatma's
         * share per prayer too. Not for the regular redraws ([ACTION_REFRESH]): the khatma widget
         * keeps its own alarm at each prayer. [now]: on the caller's thread (a receiver's background work).
         */
        fun timesChanged(ctx: Context, now: Boolean = false) {
            if (now) updateAllNow(ctx) else updateAll(ctx)
            KhatmaPageWidget.refresh(ctx)
        }

        /** [updateAll] on the caller's thread: a receiver's background work, or just before the process ends. */
        fun updateAllNow(ctx: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(ctx)
                ids(ctx).forEach { updateSafely(ctx, mgr, it) }
            } finally {
                // Always, so the widgets keep moving on even after one failed to draw.
                UpdateScheduler.scheduleNext(ctx)
            }
        }

        /** [updateWidget], but one widget that can't be drawn never stops the others. */
        fun updateSafely(ctx: Context, mgr: AppWidgetManager, id: Int) {
            runCatching { updateWidget(ctx, mgr, id) }
                .onFailure { android.util.Log.w("PrayerWidget", "widget $id not drawn", it) }
        }

        /**
         * The sizes (dp) widget [id] is shown at. Android 12+: the exact sizes the home screen
         * uses (portrait, landscape). Older phones: estimate the current orientation from its size range.
         * [exact] is false for that guess.
         */
        @SuppressLint("InlinedApi")
        fun sizesOf(ctx: Context, mgr: AppWidgetManager, id: Int): Pair<List<android.util.SizeF>, Boolean> {
            val opts = mgr.getAppWidgetOptions(id)
            if (WidgetRenderer.supportsExactWidgetSizes(AppPrefs.legacyWidgetCompatibility(ctx), Build.VERSION.SDK_INT)) {
                val sizes = runCatching {
                    // The compat call also works on Android 12 (the typed getter is Android 13+).
                    androidx.core.os.BundleCompat.getParcelableArrayList(
                        opts, AppWidgetManager.OPTION_APPWIDGET_SIZES, android.util.SizeF::class.java,
                    )
                }.getOrNull()?.filter { it.width > 0 && it.height > 0 }?.distinct()?.take(4)
                if (!sizes.isNullOrEmpty()) return sizes to true
            }
            val landscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val minW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val maxW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            val minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val maxH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val w = (if (landscape) maxW else minW).takeIf { it > 0 }
                ?: (if (landscape) minW else maxW).takeIf { it > 0 } ?: 250
            val h = (if (landscape) minH else maxH).takeIf { it > 0 }
                ?: (if (landscape) maxH else minH).takeIf { it > 0 } ?: 110
            return listOf(android.util.SizeF(w.toFloat(), h.toFloat())) to false
        }

        fun updateWidget(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val style = WidgetStyle.load(ctx, id)
            style.widgetId = id
            if (style.showTimeColors) style.applyTimeColors(ctx)
            val image = WidgetStyle.imageFile(ctx, id)
            val (sizes, exact) = sizesOf(ctx, mgr, id)
            // Only when the weather is really on the widget (a bottom line set to it counts).
            if (sizes.any {
                    val (w, h) = WidgetRenderer.innerSize(ctx, style, it.width.toInt(), it.height.toInt())
                    WidgetRenderer.showsWeather(style, w, h)
                }) WeatherRepo.refreshIfNeeded(ctx)
            // One drawing per exact size, so a widget drawn as a picture keeps its live countdown
            // exactly in place instead of being stretched to a guessed size.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                exact && WidgetRenderer.supportsExactWidgetSizes(AppPrefs.legacyWidgetCompatibility(ctx), Build.VERSION.SDK_INT)
            ) {
                val views = sizes.associateWith { s ->
                    WidgetRenderer.build(ctx, style, s.width.toInt(), s.height.toInt(), image)
                }
                try {
                    mgr.updateAppWidget(id, RemoteViews(views))
                } catch (e: IllegalArgumentException) {
                    // The sizes' pictures together passed the launcher's memory limit: one drawing
                    // (the first size) still keeps the widget up to date instead of frozen.
                    if (views.size <= 1) throw e
                    mgr.updateAppWidget(id, views.getValue(sizes[0]))
                }
                return
            }
            val s = sizes[0]
            // One drawing for every shape the launcher gives it: the text stays live ([WidgetOutline.addBehind]).
            mgr.updateAppWidget(id, WidgetRenderer.build(ctx, style, s.width.toInt(), s.height.toInt(), image, exactSize = false))
        }

        /** Whether any placed widget shows what [shows] asks about, at any size it is shown at. */
        fun anyShows(ctx: Context, shows: (WidgetStyle, Int, Int) -> Boolean): Boolean {
            val mgr = AppWidgetManager.getInstance(ctx)
            return ids(ctx).any { id ->
                val style = WidgetStyle.load(ctx, id)
                // At the room the widget has inside its home-screen margin, as it is drawn.
                sizesOf(ctx, mgr, id).first.any {
                    val (w, h) = WidgetRenderer.innerSize(ctx, style, it.width.toInt(), it.height.toInt())
                    shows(style, w, h)
                }
            }
        }
    }
}
