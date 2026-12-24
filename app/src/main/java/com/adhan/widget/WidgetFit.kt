package com.adhan.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.util.SizeF
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The sizes a widget is drawn at, and sending them to the home screen.
 *
 * A widget drawn as a picture is right only at the size it was drawn for. Android 12+ takes one
 * drawing per size and shows the one that fits the widget's real place. Some home screens (a
 * tablet's, most of all) report another size than the real one, and the picture was stretched to
 * it: tall, narrow letters. There the widget is also drawn in smaller steps, and each drawing keeps
 * its own size in the middle of the place ([keepSize]), so no letter is ever stretched.
 */
object WidgetFit {
    /** Each step of width or height below what the home screen reported. */
    private val STEPS = listOf(0.87f, 0.75f, 0.64f, 0.52f)

    /** The most drawings Android takes for one widget. */
    private const val MOST = 15

    /** Home screens known to report their widgets' real sizes. */
    private val TRUSTED = setOf("samsung", "google")

    /** Set by checks only: whether this phone's home screen is taken as one that may misreport. */
    @Volatile internal var doubtForTest: Boolean? = null

    /** Whether the reported sizes may not be the real ones: tablets and open folds of the other makers. */
    private fun doubtful(ctx: Context): Boolean = doubtForTest
        ?: (ctx.resources.configuration.smallestScreenWidthDp >= WideScreen.MIN_DP && Build.MANUFACTURER.lowercase() !in TRUSTED)

    /**
     * The sizes to draw where the reported ones may be wrong, the likeliest first (pure, tested):
     * [reported], the other pairings of [widths] and [heights] (their least and most), then the
     * first one in steps, narrower and lower. The smallest is always among them, for a place
     * smaller than all the others.
     */
    fun candidates(reported: List<Pair<Int, Int>>, widths: Pair<Int, Int>, heights: Pair<Int, Int>): List<Pair<Int, Int>> {
        val (w, h) = reported.first()
        val pairs = listOf(
            widths.first to heights.second, widths.second to heights.first, widths.first to heights.first,
        ).filter { it.first > 0 && it.second > 0 }
        val steps = STEPS.flatMap { listOf((w * it).toInt() to h, w to (h * it).toInt()) }
        val out = ArrayList<Pair<Int, Int>>()
        for (s in reported + pairs + steps) {
            // Within a few dp of one already there: the same drawing.
            val near = out.any { abs(it.first - s.first) <= 4 && abs(it.second - s.second) <= 4 }
            if (!near && out.size < MOST - 1) out += s
        }
        out += (w * STEPS.last()).toInt() to (h * STEPS.last()).toInt()
        return out
    }

    /**
     * Draws widget [id] with [build] (its width and height in dp, and whether that size is exact) at
     * the sizes its home screen needs, and sends it.
     */
    fun send(ctx: Context, mgr: AppWidgetManager, id: Int, build: (Int, Int, Boolean) -> RemoteViews) {
        val (reported, exact) = PrayerWidgetProvider.sizesOf(ctx, mgr, id)
        val sizes = reported.map { it.width.toInt() to it.height.toInt() }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !WidgetRenderer.supportsExactWidgetSizes(AppPrefs.legacyWidgetCompatibility(ctx), Build.VERSION.SDK_INT)
        ) {
            // One drawing for every shape the launcher gives it: the text stays live ([WidgetOutline.addBehind]).
            val s = sizes[0]
            mgr.updateAppWidget(id, build(s.first, s.second, false).also { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) fillPlace(it) })
            return
        }
        // One drawing per size, so a widget drawn as a picture keeps its live countdown exactly in place.
        val boxed = !exact || doubtful(ctx)
        val all = if (!boxed) sizes else {
            val o = mgr.getAppWidgetOptions(id)
            candidates(
                sizes,
                o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) to o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
                o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) to o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT),
            )
        }
        val dm = ctx.resources.displayMetrics
        var tries = 0
        while (true) {
            // Android takes 1.5 screens of pixels for all the pictures together; which screen it
            // counts by (a fold has two) shows only when it refuses, and is remembered then.
            val limit = pixelLimit.takeIf { it > 0 } ?: (dm.widthPixels.toLong() * dm.heightPixels * 3 / 2)
            val room = limit * 0.86f / (dm.density * dm.density)
            val (some, detail) = if (boxed) plan(all, sizes, room) else all.take((4 shr tries).coerceAtLeast(1)) to 1f
            val views = LinkedHashMap<SizeF, RemoteViews>()
            try {
                for ((w, h) in some) {
                    BackgroundRenderer.detail.set(if (w to h in sizes) 1f else detail)
                    views[SizeF(w.toFloat(), h.toFloat())] = build(w, h, true).also { if (boxed) keepSize(it, w, h) else fillPlace(it) }
                }
            } finally {
                BackgroundRenderer.detail.remove()
            }
            try {
                mgr.updateAppWidget(id, if (views.size == 1) views.values.first() else RemoteViews(views))
                return
            } catch (e: IllegalArgumentException) {
                // Too many pixels: again within the limit it names, else with fewer; never left frozen.
                if (++tries > 3) throw e
                val named = Regex("max: (\\d+)").find(e.message.orEmpty())?.groupValues?.get(1)?.toLongOrNull()?.div(4)
                pixelLimit = if (named != null && (pixelLimit <= 0 || named < pixelLimit)) named else limit * 2 / 3
            }
        }
    }

    /** The pixels Android takes for one widget's pictures, once it has refused some; 0 = not known. */
    @Volatile private var pixelLimit = 0L

    /**
     * Which of [all] to draw within [room] dp², and how finely those not [reported] are drawn (pure,
     * tested): steps are left out before the pictures get too coarse.
     */
    fun plan(all: List<Pair<Int, Int>>, reported: List<Pair<Int, Int>>, room: Float): Pair<List<Pair<Int, Int>>, Float> {
        var some = all
        while (true) {
            val (real, others) = some.partition { it in reported }
            val left = (room - real.sumOf { it.first * it.second }).coerceAtLeast(0f)
            val detail = sqrt(left / others.sumOf { it.first * it.second }.coerceAtLeast(1))
            if (detail >= 0.7f || some.size <= 2) return some to detail.coerceIn(0.4f, 1f)
            some = thinned(some)
        }
    }

    /**
     * Fewer of [all] (pure, tested): every other pair of steps, narrower and lower alike. The first
     * stays, the likeliest size; and the last, the smallest: without it a small place would cut the widget.
     */
    fun <T> thinned(all: List<T>): List<T> =
        if (all.size <= 3) listOf(all.first(), all.last())
        else all.filterIndexed { i, _ -> i == 0 || i == all.lastIndex || (i - 1) / 2 % 2 == 1 }

    /**
     * [rv] stays [w]×[h] dp in the middle of the widget's place (Android centres a widget's outer
     * view), whatever that place is. Set on the outer view itself. Never by putting [rv] inside
     * another RemoteViews: one of those in a drawing per size crashes the whole phone (Android 15
     * fails to read it in its own process; seen on the emulator, 2026-12-23).
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun keepSize(rv: RemoteViews, w: Int, h: Int) {
        rv.setViewLayoutWidth(outer(rv), w.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
        rv.setViewLayoutHeight(outer(rv), h.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
    }

    /** Undoes [keepSize]: the launcher draws over the same views, so a size kept earlier would stay. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun fillPlace(rv: RemoteViews) {
        rv.setViewLayoutWidth(outer(rv), ViewGroup.LayoutParams.MATCH_PARENT.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        rv.setViewLayoutHeight(outer(rv), ViewGroup.LayoutParams.MATCH_PARENT.toFloat(), TypedValue.COMPLEX_UNIT_PX)
    }

    private fun outer(rv: RemoteViews) =
        if (rv.layoutId == R.layout.widget_khatma_page) R.id.khatma_root else android.R.id.background
}
