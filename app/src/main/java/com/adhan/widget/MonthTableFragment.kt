package com.adhan.widget

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.concurrent.thread

/** The days of a Hijri month (pure, tested). */
object HijriMonth {
    /** All the days of the Hijri month [day] is in, given each day's Hijri month number. */
    fun days(day: LocalDate, monthOf: (LocalDate) -> Int): List<LocalDate> {
        val m = monthOf(day)
        var first = day
        while (monthOf(first.minusDays(1)) == m) first = first.minusDays(1)
        var last = day
        while (monthOf(last.plusDays(1)) == m) last = last.plusDays(1)
        return generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.toList()
    }
}

/**
 * «جدول الشهر»: the prayer times of a whole Hijri month, one row a day, today marked; in Ramadan
 * it is the imsakiya. Shared as an image of the table.
 */
class MonthTableFragment : Fragment(), WidePage, Refreshable {
    override val pageDp get() = 800

    private lateinit var box: LinearLayout
    private lateinit var toolbar: MaterialToolbar
    /** Any day of the month on show. */
    private var anchor: LocalDate? = null
    /** The day marked as today when the table was filled, and whether its month is the one on show. */
    private var drawn: LocalDate? = null
    private var onCurrentMonth = true
    /** What the table's times were worked out from ([basis]). */
    private var drawnFrom: List<Any?>? = null
    /** A picture is being made: a second tap waits for it. */
    private var sharing = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        // Made again by a change of width: the month chosen stays.
        anchor = savedInstanceState?.getLong("anchor")?.takeIf { it != 0L }?.let(LocalDate::ofEpochDay)
            ?: anchor.takeIf { !onCurrentMonth } ?: PrayerRepo.today(ctx)
        toolbar = MaterialToolbar(ctx).apply {
            setTitleTextAppearance(ctx, R.style.Text_TitleLarge)
            menu.add(t("مشاركة الجدول")).apply {
                setIcon(R.drawable.ic_share)
                androidx.core.view.MenuItemCompat.setIconTintList(this, android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.on_surface)))
                setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener { share(); true }
            }
        }
        backOnToolbar(toolbar)
        box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(24))
        }
        bind()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            addView(toolbar)
            addView(zelligeStrip(ctx))
            addView(ScrollView(ctx).apply { addView(box) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        // This month moves on by itself: only another one is kept.
        if (!onCurrentMonth) anchor?.let { out.putLong("anchor", it.toEpochDay()) }
    }

    override fun refresh() {
        if (view != null) bind()
    }

    /** The place, the method and the user's minutes: a widget's tap or the watch may change them meanwhile. */
    private fun basis(): List<Any?> = requireContext().let { listOf(AppPrefs.location(it), CalcPrefs.chosen(it), TimeAdjust.all(it).toList()) }

    /** Left open since another day: today's row moves on, and its month with it unless another was chosen. */
    override fun onResume() {
        super.onResume()
        val today = PrayerRepo.today(requireContext())
        if (today == drawn && basis() == drawnFrom) return
        if (onCurrentMonth) anchor = today
        bind()
    }

    private fun bind() {
        val ctx = requireContext()
        val loc = AppPrefs.location(ctx)
        val zone = loc.zoneId
        val today = PrayerRepo.today(ctx)
        val days = HijriMonth.days(anchor ?: today) { Hijri.parts(it, zone).month }
        drawn = today
        drawnFrom = basis()
        onCurrentMonth = today in days
        val first = days.first()
        val parts = Hijri.parts(first, zone)
        val ramadan = parts.month == 9
        val year = Hijri.year(first, zone)
        toolbar.title = if (ramadan) t("إمساكية رمضان {0}", year) else t("جدول الشهر")
        box.removeAllViews()

        // The month, with the ones before and after.
        box.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            fun step(back: Boolean) = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_arrow_back)
                if (!back) rotation = 180f
                tag = STEP
                contentDescription = if (back) t("الشهر السابق") else t("الشهر التالي")
                setOnClickListener {
                    anchor = if (back) days.first().minusDays(1) else days.last().plusDays(1)
                    bind()
                }
            }
            addView(step(back = true))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(TextView(ctx).apply {
                    text = t("{0} {1} هـ", parts.monthName, year)
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                    gravity = Gravity.CENTER
                })
                addView(TextView(ctx).apply {
                    text = loc.name
                    setTextAppearance(R.style.Text_BodySmall)
                    setTextColor(ctx.getColor(R.color.on_surface_variant))
                    gravity = Gravity.CENTER
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(step(back = false))
        })

        box.addView(table(days, today), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })
        box.addView(TextView(ctx).apply {
            text = if (ramadan) t("السحور حتى أذان الفجر، والإفطار عند أذان المغرب. الأوقات لمدينة {0}.", loc.name)
                else t("الأوقات لمدينة {0} بطريقة الحساب المختارة في الإعدادات.", loc.name)
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), 0)
        })
    }

    /** The table's usual text size: larger where the page is wide. */
    private val cellSp get() = if (WideScreen.isWide(requireContext())) 15f else CELL_SP

    /** The table itself: also what is drawn into the shared image. */
    private fun table(days: List<LocalDate>, today: LocalDate): LinearLayout {
        val ctx = requireContext()
        val zone = AppPrefs.location(ctx).zoneId
        val cols = listOf(1.55f, 1.1f, 1f, 1f, 1f, 1f, 1f, 1f)
        fun cell(text: String, weight: Float, bold: Boolean = false, color: Int = R.color.on_surface) = TextView(ctx).apply {
            this.text = text
            textSize = cellSp
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(ctx.getColor(color))
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        }
        fun rowOf(cells: List<TextView>, background: Int?) = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(9), dp(4), dp(9))
            if (background != null) this.background = Shapes.cut(ctx, Shapes.SMALL, ctx.getColor(background))
            cells.forEach { addView(it) }
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = Shapes.cut(ctx, Shapes.MEDIUM, ctx.getColor(R.color.surface), ctx.getColor(R.color.outline))
            // Once the width is known: with large text (or long day names) the whole table is set
            // a little smaller, one size for all of it, so no time is ever cut off.
            addOnLayoutChangeListener { v, left, _, right, _, oldLeft, _, oldRight, _ ->
                if (right - left != oldRight - oldLeft) v.post { if (isAdded && view != null) fitCells(this, cols) }
            }
            // The column names of an ordinary day: on a Friday name() calls Dhuhr «الجمعة».
            val plainDay = today.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
            val head = listOf(t("الهجري"), t("الميلادي")) + (0..5).map { PrayerRepo.name(it, plainDay) }
            addView(rowOf(head.mapIndexed { i, s -> cell(s, cols[i], bold = true, color = R.color.on_surface_variant) }, null))
            addView(thinStrip(ctx, top = 0, bottom = 4, side = 4))
            for (d in days) {
                val times = PrayerRepo.timesFor(ctx, d)
                val h = Hijri.parts(d, zone)
                val isToday = d == today
                val friday = d.dayOfWeek == DayOfWeek.FRIDAY
                // Today is the table's «now»: teal, as the next prayer is at home.
                val textColor = if (isToday) R.color.on_zellige_container else R.color.on_surface
                val cells = listOf(
                    cell(L.digits("${h.day}") + " " + java.time.format.DateTimeFormatter.ofPattern("EEE", L.locale).format(d), cols[0], bold = friday || isToday, color = textColor),
                    cell(L.digits("${d.dayOfMonth}/${d.monthValue}"), cols[1], color = if (isToday) R.color.on_zellige_container else R.color.on_surface_variant),
                ) + (0..5).map { i -> cell(PrayerRepo.formatTime(ctx, times[i]), cols[i + 2], bold = isToday, color = textColor) }
                addView(rowOf(cells, if (isToday) R.color.zellige_container else if (friday) R.color.surface_variant else null).apply {
                    contentDescription = t("{0}: {1}", PrayerRepo.dayName(d), cells.drop(2).joinToString(" · ") { it.text })
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                })
            }
        }
    }

    /** Sets the [table]'s text at the size where every cell fits its column (never above the usual one). */
    private fun fitCells(table: LinearLayout, cols: List<Float>) {
        val rows = (0 until table.childCount).mapNotNull { table.getChildAt(it) as? LinearLayout }
        val first = rows.firstOrNull() ?: return
        val room = first.width - first.paddingLeft - first.paddingRight
        if (room <= 0) return
        val full = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, cellSp, resources.displayMetrics)
        var fit = 1f
        for (row in rows) for (i in 0 until row.childCount) {
            val cell = row.getChildAt(i) as TextView
            val paint = android.text.TextPaint(cell.paint).apply { textSize = full }
            val wide = paint.measureText(cell.text.toString())
            val space = room * cols[i] / cols.sum() - dp(3)
            if (wide > space) fit = minOf(fit, space / wide)
        }
        for (row in rows) for (i in 0 until row.childCount) {
            (row.getChildAt(i) as TextView).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, full * fit)
        }
    }

    /** The month as a picture: its title, the table and where it is for, shared through the chooser. */
    private fun share() {
        if (sharing) return
        val ctx = requireContext()
        val width = box.width.takeIf { it > 0 } ?: return
        val title = TextView(ctx).apply {
            text = toolbar.title
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ctx.getColor(R.color.primary))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(16), dp(12), dp(4))
            measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            layout(0, 0, width, measuredHeight)
        }
        val bitmap = Bitmap.createBitmap(width, title.height + box.height, Bitmap.Config.ARGB_8888)
        // The arrows to the other months are for the screen only.
        val steps = listOfNotNull((box.getChildAt(0) as? ViewGroup)).flatMap { h -> (0 until h.childCount).map(h::getChildAt) }.filter { it.tag == STEP }
        steps.forEach { it.visibility = View.INVISIBLE }
        Canvas(bitmap).also {
            it.drawColor(ctx.getColor(R.color.bg))
            title.draw(it)
            it.translate(0f, title.height.toFloat())
            box.draw(it)
        }
        steps.forEach { it.visibility = View.VISIBLE }
        val text = toolbar.title.toString() + " · " + t("من تطبيق مِئذنة")
        val main = requireActivity()
        sharing = true
        // Packing the picture takes a moment: off the main thread.
        thread {
            val file = runCatching {
                File(File(ctx.cacheDir, "share").apply { mkdirs() }, "mithana-month.png").apply {
                    outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }.getOrNull()
            bitmap.recycle()
            main.runOnUiThread {
                sharing = false
                if (file == null || !isResumed) return@runOnUiThread
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file))
                    putExtra(Intent.EXTRA_TEXT, text)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, t("مشاركة الجدول")))
            }
        }
    }

    private companion object {
        const val CELL_SP = 12.5f
        const val STEP = "step"
    }
}
