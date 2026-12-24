package com.adhan.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import androidx.core.text.HtmlCompat
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The khatma on the home screen (5×4 or any rectangle): the page of the Mushaf where today's
 * wird goes on. Each tap counts that page as read and shows the next. When the wird is done it
 * says so, with a benefit from the ayahs just read, from Tafsir al-Sa'di as written (fetched
 * once from Quran.com, like the tafsir in the reader). With «by prayer» the day's pages are
 * shared over the five prayers, each share opening at its adhan.
 */
class KhatmaPageWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = renderAsync(ctx, ids)

    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, options: Bundle?) {
        HiddenWidgets.show(ctx, id)
        renderAsync(ctx, intArrayOf(id))
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_NEXT -> {
                val page = intent.getIntExtra(EXTRA_PAGE, -1)
                val id = intent.getIntExtra(EXTRA_ID, -1)
                // A page cut into parts: the tap shows its next part; the last part counts the page.
                var counted = false
                if (page >= 0 && id >= 0 && !intent.getBooleanExtra(EXTRA_LAST, true)) {
                    // After the part that was on the widget: a second quick tap on it skips none.
                    setPart(ctx, id, page, intent.getIntExtra(EXTRA_PART, partOf(ctx, id, page)) + 1)
                } else if (page >= 0) {
                    Khatma.markRead(ctx, page)
                    if (id >= 0) setPart(ctx, id, page, 0)
                    counted = true
                }
                // «تقدم المصحف» follows in the same background work, kept alive by goAsync.
                renderAsync(ctx, ids(ctx), progress = counted)
            }
            ACTION_REFRESH -> renderAsync(ctx, ids(ctx))
            // «فائدة أخرى»: the shown benefit stays until another one is fetched.
            ACTION_LESSON -> {
                lessonPrefs(ctx).edit().putBoolean("more", true).apply()
                renderAsync(ctx, ids(ctx))
            }
            else -> super.onReceive(ctx, intent)
        }
    }

    /** Redraws [ids] off the main thread; [progress]: the «تقدم المصحف» widgets too. */
    private fun renderAsync(ctx: Context, ids: IntArray, progress: Boolean = false) {
        if (ids.isEmpty() && !progress) return
        val pending = goAsync()
        val app = ctx.applicationContext
        thread(name = "KhatmaWidget") {
            try {
                if (progress) PrayerWidgetProvider.refreshLayoutNow(app, WidgetStyle.LAYOUT_QURAN_PROGRESS)
                if (ids.isNotEmpty()) render(app, ids)
            } catch (e: Exception) {
                // A page that can't be drawn never ends the app: the widget keeps what it shows.
                android.util.Log.w("KhatmaWidget", "not drawn", e)
            } finally {
                pending.finish()
            }
        }
    }

    /** What the widget shows now. */
    sealed class Show {
        object NoPlan : Show()
        object Finished : Show()
        /** [first]..[last]: the pages open now; [title]: «ورد اليوم» or the prayer's share; [left]: of those, the pages not read yet (pages read out of order count as read). */
        class Page(val page: Int, val first: Int, val last: Int, val title: String, val left: Int = last - page + 1) : Show()
        /** The share is read. [next]: the prayer whose share comes next, or null at the end of the day. */
        class Done(val title: String, val next: String?, val lessonKey: String, val pages: IntRange) : Show()
        /** By prayer, before Fajr: nothing is open yet. */
        object BeforeFajr : Show()
        /** By prayer, a short wird: no page is open yet; the first one opens at [prayer]. */
        class Upcoming(val prayer: String) : Show()
    }

    companion object {
        const val ACTION_NEXT = "com.adhan.widget.KHATMA_NEXT"
        const val ACTION_REFRESH = "com.adhan.widget.KHATMA_REFRESH"
        const val ACTION_LESSON = "com.adhan.widget.KHATMA_LESSON"
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_ID = "widget"
        private const val EXTRA_LAST = "last_part"
        private const val EXTRA_PART = "part"
        private const val MAX_SIDE = 1080f

        /** Depth of the widget's chamfered corners. */
        private const val CORNER_DP = 7f

        // ---- the user's look: background, text size, and how a page is shown ----

        /** A background: [paper] 0 follows the phone (the parchment by day, dark green by night). */
        class Paper(val key: String, val label: String, val paper: Int, val ink: Int, val accent: Int, val dim: Int)

        val PAPERS: List<Paper> get() = listOf(
            Paper("auto", t("حسب الجوال"), 0, 0, 0, 0),
            Paper("parchment", t("ورقي"), 0xFFF2EADB.toInt(), 0xFF302B24.toInt(), 0xFF765C3D.toInt(), 0xFF665A4A.toInt()),
            Paper("ivory", t("عاجي"), 0xFFFBF6EA.toInt(), 0xFF2B2620.toInt(), 0xFF8A6A35.toInt(), 0xFF6E6352.toInt()),
            Paper("white", t("أبيض"), 0xFFFFFFFF.toInt(), 0xFF1F1F1F.toInt(), 0xFF2E6B4F.toInt(), 0xFF5F6461.toInt()),
            Paper("green", t("أخضر داكن"), 0xFF242822.toInt(), 0xFFE0DACC.toInt(), 0xFFD4B36A.toInt(), 0xFFB0AB9C.toInt()),
            Paper("navy", t("كحلي"), 0xFF141B2D.toInt(), 0xFFE3E6EE.toInt(), 0xFFD9B872.toInt(), 0xFFA3AABB.toInt()),
            Paper("black", t("أسود"), 0xFF000000.toInt(), 0xFFEDE8DC.toInt(), 0xFFD4B36A.toInt(), 0xFFA8A396.toInt()),
        )

        /** Text sizes (sp at the widget's scale); 0 fills the widget. */
        val SIZES = intArrayOf(0, 16, 20, 24, 28)
        fun sizeLabel(sp: Int) = when (sp) {
            0 -> t("تلقائي")
            16 -> t("صغير")
            20 -> t("متوسط")
            24 -> t("كبير")
            else -> t("كبير جداً")
        }

        /** One Mushaf page per view (King Fahd pages), or the page cut into parts at the chosen size. */
        const val SPLIT_MUSHAF = 0
        const val SPLIT_BY_SIZE = 1

        /**
         * «حسب الجوال»: the app's identity colours, light or dark with the phone.
         */
        private fun autoPaper(night: Boolean): Paper {
            // The app's identity, like the prayer widgets: cream by day, navy by night.
            return if (night) Paper("auto", "", 0xFF121726.toInt(), 0xFFECE9E2.toInt(), 0xFFE0B84F.toInt(), 0xFFA9A49A.toInt())
            else Paper("auto", "", 0xFFF6F2EA.toInt(), 0xFF1C1B19.toInt(), 0xFF83631F.toInt(), 0xFF6B655A.toInt())
        }

        /** The colours drawn now: the chosen background, or the phone's. */
        private fun colours(ctx: Context): Paper {
            return PAPERS.firstOrNull { it.key == paperKey(ctx) }?.takeIf { it.paper != 0 } ?: autoPaper(WidgetStyle.systemNight(ctx))
        }

        private fun look(ctx: Context) = ctx.getSharedPreferences("khatma_widget", Context.MODE_PRIVATE)
        fun paperKey(ctx: Context) = look(ctx).getString("paper", "auto") ?: "auto"
        fun textSize(ctx: Context) = look(ctx).getInt("text_sp", 0)
        fun split(ctx: Context) = look(ctx).getInt("split", SPLIT_MUSHAF)
        fun setPaper(ctx: Context, key: String) { look(ctx).edit().putString("paper", key).apply(); refresh(ctx) }
        fun setTextSize(ctx: Context, sp: Int) { look(ctx).edit().putInt("text_sp", sp).apply(); refresh(ctx) }
        fun setSplit(ctx: Context, v: Int) { look(ctx).edit().putInt("split", v).apply(); refresh(ctx) }

        /** The part of [page] widget [id] is on (a page cut by text size); 0 once the page changes. */
        private fun partOf(ctx: Context, id: Int, page: Int): Int =
            if (look(ctx).getInt("part_page_$id", -1) == page) look(ctx).getInt("part_$id", 0) else 0

        private fun setPart(ctx: Context, id: Int, page: Int, part: Int) {
            look(ctx).edit().putInt("part_page_$id", page).putInt("part_$id", part).apply()
        }
        private val ORDER = intArrayOf(
            PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR,
            PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA,
        )

        fun ids(ctx: Context): IntArray {
            val manager = PrayerWidgetProvider.manager(ctx) ?: return IntArray(0)
            return HiddenWidgets.filter(ctx, manager.getAppWidgetIds(ComponentName(ctx, KhatmaPageWidget::class.java)))
        }

        /** After reading in the app or changing the plan. */
        fun refresh(ctx: Context) {
            // «تقدم المصحف» shows the same wird: it follows every change too.
            PrayerWidgetProvider.refreshLayout(ctx, WidgetStyle.LAYOUT_QURAN_PROGRESS)
            if (ids(ctx).isEmpty()) return
            ctx.sendBroadcast(Intent(ctx, KhatmaPageWidget::class.java).setAction(ACTION_REFRESH))
        }

        /** Pure, for the tests: the [k]-th of five shares (0 = Fajr) of the pages [from]..[to]. */
        fun share(from: Int, to: Int, k: Int): IntRange {
            val n = to - from + 1
            return (from + n * k / 5) until (from + n * (k + 1) / 5)
        }

        /** Pure: the share open at [now] (0 = Fajr … 4 = Isha), -1 before Fajr. */
        fun currentShare(times: LongArray, now: Long): Int = ORDER.indexOfLast { times[it] <= now }

        fun show(ctx: Context, today: LocalDate, now: Long): Show {
            val d = Khatma.today(ctx, today) ?: return Show.NoPlan
            if (Khatma.finished(ctx)) return Show.Finished
            val read = Khatma.readPages(ctx)
            val dayKey = "${Khatma.startedAt(ctx)}:${today.toEpochDay()}"
            if (!Khatma.byPrayer(ctx)) {
                val next = Khatma.firstUnread(read, d.from, d.to)
                return if (next != null) Show.Page(next, d.from, d.to, t("ورد اليوم ({0} من {1})", d.day, d.days), Khatma.unread(read, d.from, d.to))
                else Show.Done(t("تم قراءة ورد اليوم"), null, "$dayKey:${d.from}-${d.to}", d.from..d.to)
            }
            val times = PrayerRepo.timesFor(ctx, today)
            val k = currentShare(times, now)
            if (k < 0) return Show.BeforeFajr
            // Missed shares stay open: the reading catches up to the end of this prayer's share.
            var k2 = k
            while (k2 > 0 && share(d.from, d.to, k2).isEmpty()) k2--
            val mine = share(d.from, d.to, k2)
            // Fewer than five pages: this and every earlier share are empty, so nothing was due yet.
            if (mine.isEmpty()) {
                val j = (k + 1..4).firstOrNull { !share(d.from, d.to, it).isEmpty() }
                if (j != null) return Show.Upcoming(PrayerRepo.name(ORDER[j], today))
            }
            val last = if (mine.isEmpty()) d.from - 1 else mine.last
            // Named after the prayer whose share it is ([k2]: this prayer's may be empty, the pages
            // being an earlier prayer's), and its benefit kept under that share, so it isn't made twice.
            val name = PrayerRepo.name(ORDER[k2], today)
            val next = Khatma.firstUnread(read, d.from, last)
            if (next != null) return Show.Page(next, d.from, last, t("ورد {0}", name), Khatma.unread(read, d.from, last))
            val nextName = (k + 1..4).firstOrNull { !share(d.from, d.to, it).isEmpty() }?.let { PrayerRepo.name(ORDER[it], today) }
            val shareRead = if (mine.isEmpty()) d.from..d.from else mine
            return Show.Done(t("تم ورد {0}", name), nextName, "$dayKey:$k2:${shareRead.first}-${shareRead.last}", shareRead)
        }

        /** One at a time: of two quick taps, the older page would otherwise be sent last now and then. */
        @Synchronized
        private fun render(ctx: Context, ids: IntArray) {
            QuranData.load(ctx)
            val today = PrayerRepo.today(ctx)
            val now = System.currentTimeMillis()
            val show = show(ctx, today, now)
            val manager = PrayerWidgetProvider.manager(ctx) ?: return
            for (id in ids) {
                WidgetFit.send(ctx, manager, id) { fullW, fullH, _ ->
                    val rv = RemoteViews(ctx.packageName, R.layout.widget_khatma_page)
                    // A small clear margin so the launcher's corner rounding misses the cut corners and border.
                    val inset = BackgroundRenderer.clipInsetDp(ctx, CORNER_DP, true)
                    val px = (inset * ctx.resources.displayMetrics.density).roundToInt()
                    rv.setViewPadding(R.id.khatma_root, px, px, px, px)
                    val wDp = (fullW - 2 * inset).coerceAtLeast(1)
                    val hDp = (fullH - 2 * inset).coerceAtLeast(1)
                    val part = if (show is Show.Page) partOf(ctx, id, show.page) else 0
                    val drawn = draw(ctx, show, wDp, hDp, part)
                    rv.setImageViewBitmap(R.id.khatma_image, drawn.bitmap)
                    rv.setContentDescription(R.id.khatma_image, listOf(describe(show), drawn.spoken.take(1500)).filter { it.isNotBlank() }.joinToString("\n"))
                    val tap = when (show) {
                        is Show.Page -> PendingIntent.getBroadcast(
                            ctx, 70 + id,
                            Intent(ctx, KhatmaPageWidget::class.java).setAction(ACTION_NEXT).putExtra(EXTRA_PAGE, show.page)
                                // A tap of its own for each size: a page may take more parts at one than at another.
                                .setData(android.net.Uri.parse("mithana:khatma/$id/${fullW}x$fullH"))
                                .putExtra(EXTRA_ID, id).putExtra(EXTRA_LAST, drawn.part >= drawn.parts - 1)
                                .putExtra(EXTRA_PART, drawn.part),
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        )
                        else -> openApp(ctx, id, plan = show == Show.NoPlan)
                    }
                    rv.setOnClickPendingIntent(R.id.khatma_image, tap)
                    rv.setOnClickPendingIntent(R.id.khatma_open, openApp(ctx, id, plan = show == Show.NoPlan))
                    rv.setInt(R.id.khatma_open, "setColorFilter", colours(ctx).accent)
                    if (show is Show.Done && hasLesson(ctx, show)) {
                        rv.setViewVisibility(R.id.khatma_more, View.VISIBLE)
                        rv.setTextViewText(R.id.khatma_more,
                            if (lessonPrefs(ctx).getBoolean("more", false)) t("جاري جلب فائدة…") else t("فائدة أخرى ↻"))
                        rv.setTextColor(R.id.khatma_more, colours(ctx).accent)
                        rv.setOnClickPendingIntent(R.id.khatma_more, PendingIntent.getBroadcast(
                            ctx, 68, Intent(ctx, KhatmaPageWidget::class.java).setAction(ACTION_LESSON),
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        ))
                    } else {
                        rv.setViewVisibility(R.id.khatma_more, View.GONE)
                    }
                    rv
                }
            }
            // The benefit comes from the internet: never here (a widget broadcast in the background has
            // no network and a few seconds only), but in a job the phone runs when it allows the network.
            if (show is Show.Done && (!hasLesson(ctx, show) || lessonPrefs(ctx).getBoolean("more", false))) {
                KhatmaLessonJob.schedule(ctx)
            }
            scheduleNext(ctx, today, now)
        }

        /** The job's work: the benefit for the share read now, when it is still wanted. */
        internal fun fetchLessonNow(ctx: Context): Boolean {
            QuranData.load(ctx)
            val show = show(ctx, PrayerRepo.today(ctx), System.currentTimeMillis())
            return show !is Show.Done || fetchLesson(ctx, show)
        }

        /** [preview] into [view], drawn off the main thread (the Mushaf's text may still have to be read). */
        fun previewInto(view: android.widget.ImageView, wDp: Int, hDp: Int) {
            val app = view.context
            thread(name = "KhatmaPreview") {
                val bitmap = runCatching { preview(app, wDp, hDp) }.getOrNull() ?: return@thread
                view.post { view.setImageBitmap(bitmap) }
            }
        }

        /** The widget as it would look now, for the gallery. */
        private fun preview(ctx: Context, wDp: Int, hDp: Int): Bitmap {
            QuranData.load(ctx)
            return draw(ctx, show(ctx, PrayerRepo.today(ctx), System.currentTimeMillis()), wDp, hDp, 0).bitmap
        }

        /** A sample page drawn with the current look, for the customise screen (works without a plan). */
        fun samplePreview(ctx: Context, wDp: Int, hDp: Int): Bitmap {
            QuranData.load(ctx)
            val live = show(ctx, PrayerRepo.today(ctx), System.currentTimeMillis())
            val sample = live as? Show.Page ?: Show.Page(Khatma.from(ctx), Khatma.from(ctx), Khatma.from(ctx) + 19, t("ورد اليوم"))
            return draw(ctx, sample, wDp, hDp, 0).bitmap
        }

        private class Drawn(val bitmap: Bitmap, val part: Int, val parts: Int, val spoken: String)

        /** Opens the wird; with no khatma plan yet, the plan's settings so one can be started. */
        private fun openApp(ctx: Context, id: Int, plan: Boolean = false) = PendingIntent.getActivity(
            ctx, (if (plan) 270 else 170) + id,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, if (plan) MainActivity.TAB_PLAN else MainActivity.TAB_WIRD)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Wakes the widget (inexactly) at the next prayer, when a new share opens, and after midnight. */
        private fun scheduleNext(ctx: Context, today: LocalDate, now: Long) {
            val times = PrayerRepo.timesFor(ctx, today)
            val zone = AppPrefs.location(ctx).zoneId
            val midnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 60_000L
            val at = ORDER.map { times[it] }.firstOrNull { it > now } ?: midnight
            val pi = PendingIntent.getBroadcast(
                ctx, 69, Intent(ctx, KhatmaPageWidget::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val am = ctx.getSystemService(AlarmManager::class.java)
            // Before Android 12 it must not take the adhan's alarm on a dozing phone ([UpdateScheduler]).
            if (android.os.Build.VERSION.SDK_INT < 31) am.set(AlarmManager.RTC, min(at, midnight), pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC, min(at, midnight), pi)
        }

        private fun describe(show: Show) = when (show) {
            is Show.Page -> t("{0}: صفحة {1}، اضغط للصفحة التالية", show.title, QuranData.arabicDigits(show.page + 1))
            is Show.Done -> show.title
            Show.NoPlan -> t("لا توجد خطة ختمة")
            Show.Finished -> t("ختمت القرآن، تقبّل الله منك")
            Show.BeforeFajr -> t("يبدأ ورد الفجر عند الأذان")
            is Show.Upcoming -> t("ورد {0} يبدأ عند الأذان", show.prayer)
        }

        // ---- the benefit after the wird ----

        private fun lessonPrefs(ctx: Context) = ctx.getSharedPreferences("khatma_widget", Context.MODE_PRIVATE)

        /** The ayahs (indexes) of the pages just read. */
        private fun lessonAyahs(pages: IntRange): IntRange {
            val first = QuranData.pages[pages.first.coerceIn(0, Khatma.PAGES - 1)]
            val end = QuranData.pages.getOrElse(pages.last + 1) { QuranData.ayahs.size }
            return first until end.coerceAtLeast(first + 1)
        }

        /** A benefit is shown for [done] (the «فائدة أخرى» button goes with it). */
        private fun hasLesson(ctx: Context, done: Show.Done): Boolean {
            val p = lessonPrefs(ctx)
            return p.getString("key", null) == done.lessonKey && p.getString("text", null) != null
        }

        /** How many past benefits are kept so the next one differs from them. */
        private const val RECENT = 40

        /**
         * A benefit from a random ayah of the pages just read, picked once for this share (the
         * same all day for it) and different from the recent ones: al-Sa'di often explains a few
         * ayahs in one passage, so the text itself is compared, not only the ayah. Returns false
         * when nothing could be loaded (no network): the job tries again later.
         */
        private fun fetchLesson(ctx: Context, done: Show.Done): Boolean {
            val p = lessonPrefs(ctx)
            val key = done.lessonKey
            val more = p.getBoolean("more", false)
            if (p.getString("key", null) == key && p.getString("text", null) != null && !more) return true
            val recent = p.getString("recent", "").orEmpty().split(',').filter { it.isNotEmpty() }
            val saadi = Tafsir.SOURCES.first { it.key == "saadi" }
            val tried = HashSet<Int>()
            var picked: Pair<Int, String>? = null
            var fallback: Pair<Int, String>? = null
            val ayahs = lessonAyahs(done.pages)
            repeat(6) {
                if (picked != null || tried.size >= ayahs.count()) return@repeat
                val ayah = generateSequence { ayahs.random() }.first { it !in tried }.also { tried += it }
                val sura = QuranData.suraOf(ayah)
                val entry = runCatching { Tafsir.load(ctx, saadi, sura + 1, ayah - QuranData.suras[sura].start + 1) }.getOrNull()
                    ?: return@repeat
                val text = HtmlCompat.fromHtml(entry.html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
                if (text.isEmpty()) return@repeat
                if (fallback == null) fallback = ayah to text
                if (text.hashCode().toString() !in recent) picked = ayah to text
            }
            // Asked for another: the one shown now stays when nothing new is found (offline, or one short share).
            val (ayah, text) = picked ?: fallback?.takeIf { !more || p.getString("key", null) != key } ?: run {
                // Nothing loaded (no network yet): the job tries again later.
                if (fallback == null) return false
                // Loaded, but nothing new for this short share: the one shown stays.
                p.edit().putBoolean("more", false).apply()
                refresh(ctx)
                return true
            }
            val kept = (recent + text.hashCode().toString()).takeLast(RECENT).joinToString(",")
            p.edit().putString("key", key).putInt("ayah", ayah).putString("text", text).putString("recent", kept)
                .putBoolean("more", false).apply()
            refresh(ctx)
            return true
        }

        /** The tafsir's own words, cut at a sentence end when long (never reworded). */
        internal fun excerpt(text: String, maxChars: Int): String {
            if (text.length <= maxChars) return text
            val cut = text.substring(0, maxChars)
            val end = listOf(cut.lastIndexOf('.'), cut.lastIndexOf('؛'), cut.lastIndexOf('،')).max()
            return (if (end > maxChars / 3) cut.substring(0, end + 1) else cut.trimEnd()) + " …"
        }

        // ---- drawing ----

        private fun draw(ctx: Context, show: Show, wDp: Int, hDp: Int, part: Int): Drawn {
            val density = ctx.resources.displayMetrics.density
            val scale = min(density, MAX_SIDE / max(wDp, hDp)) * (BackgroundRenderer.detail.get() ?: 1f)
            val w = max(1, (wDp * scale).roundToInt())
            val h = max(1, (hDp * scale).roundToInt())
            val colours = colours(ctx)
            val paper = colours.paper
            val ink = colours.ink
            val accent = colours.accent
            val dim = colours.dim
            var shownPart = 0
            var parts = 1
            // What the picture says, for TalkBack (the picture itself has no text to read).
            var spoken = ""

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paper }
            // The app's chamfered corners, like the other widgets.
            c.drawPath(BackgroundRenderer.outline(RectF(0f, 0f, w.toFloat(), h.toFloat()), CORNER_DP * scale, true), bg)
            c.drawPath(BackgroundRenderer.outline(RectF(scale, scale, w - scale, h - scale), (CORNER_DP - 0.5f) * scale, true),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * scale; color = (accent and 0x00FFFFFF) or 0x55000000 })

            val ui = ResourcesCompat.getFont(ctx, R.font.amiri) ?: Typeface.DEFAULT
            val quran = runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull() ?: ui
            val pad = 14 * scale
            fun small(color: Int, sp: Float, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = sp * scale
                typeface = if (bold) Typeface.create(ui, Typeface.BOLD) else ui
                textAlign = Paint.Align.CENTER
            }
            /** One centred line, smaller when it is wider than [room]. */
            fun line(text: String, y: Float, p: TextPaint, room: Float = w - 2 * pad) {
                val wide = p.measureText(text)
                if (wide > room) p.textSize = p.textSize * room / wide
                c.drawText(text, w / 2f, y, p)
            }
            // The header line; the corner (top-left) holds the button that opens the app.
            val header = when (show) {
                is Show.Page -> show.title
                else -> t("ورد الختمة")
            }
            val hp = small(accent, 13f, bold = true)
            val top = pad + hp.textSize * 1.6f
            line(header, pad + hp.textSize * 0.9f, hp, w - 2 * 44 * scale)

            when (show) {
                is Show.Page -> {
                    val fp = small(dim, 11f)
                    val area = RectF(pad, top, w - pad, h - pad - fp.textSize * 1.6f)
                    val text = pageText(show.page, accent)
                    val sp = textSize(ctx)
                    val footerPart: String
                    if (split(ctx) == SPLIT_BY_SIZE) {
                        // The page at the chosen size, cut where it no longer fits: a tap shows the next part.
                        val px = (if (sp > 0) sp else 20) * scale
                        val cuts = cutIntoParts(text, area, quran, px)
                        parts = cuts.size
                        shownPart = part.coerceIn(0, parts - 1)
                        val (s, e) = cuts[shownPart]
                        drawAt(c, text.subSequence(s, e), area, quran, ink, px)
                        spoken = text.subSequence(s, e).toString()
                        footerPart = if (parts > 1) t(" · الجزء {0} من {1}", QuranData.arabicDigits(shownPart + 1), QuranData.arabicDigits(parts)) else ""
                    } else {
                        // The whole King Fahd page, as large as fits (the text size is for cut pages only).
                        drawFitted(c, text, area, quran, ink, 7f * scale, 26f * scale)
                        spoken = text.toString()
                        footerPart = ""
                    }
                    val footer = t("صفحة {0} · باقي {1} · اضغط للتالية",
                        QuranData.arabicDigits(show.page + 1), QuranData.arabicDigits(show.left)) + footerPart
                    line(footer, h - pad, fp)
                }
                is Show.Done -> {
                    val title = small(accent, 18f, bold = true)
                    var y = top + title.textSize * 1.6f
                    line(show.title + " ✓", top + title.textSize, title)
                    if (show.next != null) {
                        val np = small(dim, 12f)
                        val below = y + np.textSize * 1.8f
                        line(t("ورد {0} يبدأ عند الأذان", show.next), y + np.textSize, np)
                        y = below
                    }
                    val p = lessonPrefs(ctx)
                    val text = p.getString("text", null)?.takeIf { p.getString("key", null) == show.lessonKey }
                    val lesson = SpannableStringBuilder()
                    if (text != null) {
                        val ayah = p.getInt("ayah", 0)
                        val sura = QuranData.suraOf(ayah)
                        val ref = t("فائدة من وردك · {0}: {1}", QuranData.suras[sura].name, QuranData.arabicDigits(ayah - QuranData.suras[sura].start + 1))
                        lesson.append(ref).also { it.setSpan(ForegroundColorSpan(accent), 0, it.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                        lesson.append("\n").append(excerpt(text, 700)).append("\n")
                        val s = lesson.length
                        lesson.append(t("— تفسير السعدي"))
                        lesson.setSpan(ForegroundColorSpan(dim), s, lesson.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        lesson.setSpan(RelativeSizeSpan(0.8f), s, lesson.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    } else {
                        lesson.append(t("تظهر هنا فائدة من الآيات التي قرأتها عند الاتصال بالإنترنت"))
                    }
                    // Room under the benefit for «فائدة أخرى» (khatma_more: 36dp high, 4dp off the edge).
                    val bottom = if (text != null) h - 40 * scale else h - pad
                    drawFitted(c, lesson, RectF(pad, y, w - pad, bottom), ui, ink, 7f * scale, 17f * scale)
                    spoken = lesson.toString()
                }
                else -> {
                    val msg = when (show) {
                        Show.NoPlan -> t("ابدأ خطة ختمة من «خيارات القراءة» في المصحف، ويظهر هنا وردك صفحة صفحة")
                        Show.Finished -> t("ختمت القرآن، تقبّل الله منك")
                        is Show.Upcoming -> t("ورد {0} يبدأ عند الأذان", show.prayer)
                        else -> t("يبدأ ورد الفجر عند الأذان")
                    }
                    drawFitted(c, SpannableStringBuilder(msg), RectF(pad, top, w - pad, h - pad), ui, ink, 8f * scale, 18f * scale)
                }
            }
            return Drawn(out, shownPart, parts, spoken)
        }

        private fun pageLayout(text: CharSequence, width: Int, font: Typeface, color: Int, px: Float): StaticLayout {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = font
                this.color = color
                textSize = px
            }
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setLineSpacing(0f, 1.12f)
                .setIncludePad(false)
                .build()
        }

        /** Where [text] at [px] breaks into parts that each fit [area]: whole lines, (start, end) offsets. */
        private fun cutIntoParts(text: CharSequence, area: RectF, font: Typeface, px: Float): List<Pair<Int, Int>> {
            val l = pageLayout(text, area.width().toInt(), font, 0, px)
            val out = ArrayList<Pair<Int, Int>>()
            var first = 0
            while (first < l.lineCount) {
                val top = l.getLineTop(first)
                var last = first
                while (last + 1 < l.lineCount && l.getLineBottom(last + 1) - top <= area.height()) last++
                out += l.getLineStart(first) to l.getLineEnd(last)
                first = last + 1
            }
            return out.ifEmpty { listOf(0 to text.length) }
        }

        /** Draws [text] at [px], centred in [area]. */
        private fun drawAt(c: Canvas, text: CharSequence, area: RectF, font: Typeface, color: Int, px: Float) {
            val l = pageLayout(text, area.width().toInt(), font, color, px)
            c.save()
            c.clipRect(area)
            c.translate(area.left, area.top + max(0f, (area.height() - l.height) / 2))
            l.draw(c)
            c.restore()
        }

        /** The page's ayahs, with each surah's name (and basmala) where it starts. */
        private fun pageText(page: Int, accent: Int): CharSequence {
            val from = QuranData.pages[page]
            val to = QuranData.pages.getOrElse(page + 1) { QuranData.ayahs.size }
            val sb = SpannableStringBuilder()
            for (a in from until to) {
                val sura = QuranData.suraOf(a)
                if (a == QuranData.suras[sura].start) {
                    if (sb.isNotEmpty()) sb.append("\n")
                    val s = sb.length
                    sb.append("سورة ").append(QuranData.suras[sura].name).append("\n")
                    if (sura != 0 && sura != 8) sb.append(QuranData.basmala).append("\n")
                    sb.setSpan(ForegroundColorSpan(accent), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(0.85f), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                sb.append(QuranData.tied(QuranData.display(a)))
                val m = sb.length
                sb.append(" ﴿").append(QuranData.arabicDigits(a - QuranData.suras[sura].start + 1)).append("﴾ ")
                sb.setSpan(ForegroundColorSpan(accent), m, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return sb
        }

        /** Draws [text] centred in [area] at the largest size (between [minPx] and [maxPx]) that fits. */
        private fun drawFitted(c: Canvas, text: CharSequence, area: RectF, font: Typeface, color: Int, minPx: Float, maxPx: Float) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = font
                this.color = color
            }
            val width = area.width().toInt().coerceAtLeast(1)
            fun layout(px: Float): StaticLayout {
                paint.textSize = px
                return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(TextDirectionHeuristics.RTL)
                    .setLineSpacing(0f, 1.12f)
                    .setIncludePad(false)
                    .build()
            }
            var lo = minPx
            var hi = maxPx
            repeat(9) {
                val mid = (lo + hi) / 2
                if (layout(mid).height <= area.height()) lo = mid else hi = mid
            }
            val l = layout(lo)
            c.save()
            c.clipRect(area)
            c.translate(area.left, area.top + max(0f, (area.height() - l.height) / 2))
            l.draw(c)
            c.restore()
        }
    }
}
