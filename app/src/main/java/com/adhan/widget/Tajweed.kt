package com.adhan.widget

import android.content.Context
import android.graphics.Typeface
import android.text.Spannable
import android.text.TextPaint
import android.text.style.ForegroundColorSpan

/**
 * Tajweed colours for the mushaf (riwayat Hafs), in the colours of the common colour-coded
 * masahif. The places come from the quran-tajweed data by Collin Fair (CC BY 4.0,
 * github.com/cpfair/quran-tajweed), lined up letter by letter with this app's Tanzil text:
 * assets/quran/tajweed.txt holds one line per ayah, each place as «rule start.end» in that ayah.
 */
object Tajweed {
    /** [short]: the few words under the mushaf in full screen; [name]/[explain]: the colour guide. */
    class Rule(val code: Char, val color: Int, val label: String, val short: String, val name: String, val explain: String)

    /** Their order is the legend's. */
    val rules: List<Rule> get() = listOf(
        Rule('L', 0xFF9C1C6E.toInt(), t("مدّ ٦ حركات لزوماً"), t("مدّ لازم ٦"), t("المدّ اللازم"),
            t("حرف مدّ بعده سكون أصلي ثابت في الوصل والوقف، مثل «ٱلضَّآلِّينَ» و«الٓمٓ». يُمدّ ست حركات دائماً.")),
        Rule('W', 0xFFE0177A.toInt(), t("مدّ واجب ٤ أو ٥ حركات"), t("مدّ واجب ٤–٥"), t("المدّ الواجب المتصل"),
            t("حرف مدّ بعده همزة في الكلمة نفسها، مثل «جَآءَ» و«ٱلسَّمَآءِ». يُمدّ أربع أو خمس حركات وجوباً.")),
        Rule('J', 0xFFEB7F1C.toInt(), t("مدّ ٢ أو ٤ أو ٦ جوازاً"), t("مدّ جائز ٢–٦"), t("المدّ الجائز"),
            t("يجوز فيه القصر والتوسط والطول: كالمدّ المنفصل (حرف مدّ آخر الكلمة وهمزة أول التي بعدها) مثل «بِمَآ أُنزِلَ»، والمدّ العارض للسكون عند الوقف.")),
        Rule('N', 0xFFD9A100.toInt(), t("مدّ حركتان"), t("مدّ حركتان"), t("المدّ الطبيعي"),
            t("يُمدّ حركتين فقط، كالألف الصغيرة في «ٱلرَّحْمَٰنِ» والواو الصغيرة بعد هاء الضمير في «لَهُۥ».")),
        Rule('G', 0xFF15A04A.toInt(), t("إخفاء، ومواقع الغنّة (حركتان)"), t("إخفاء وغنّة"), t("الإخفاء والغنّة"),
            t("صوت يخرج من الأنف بمقدار حركتين: في إخفاء النون الساكنة والتنوين والميم الساكنة، وفي النون والميم المشدّدتين، مثل «مِن قَبْلِ» و«إِنَّ» و«ثُمَّ».")),
        Rule('S', 0xFF9A9A9A.toInt(), t("إدغام، وما لا يُلفظ"), t("إدغام ولا يُلفظ"), t("الإدغام وما لا يُلفظ"),
            t("حروف تُكتب ولا تُنطق، كهمزة الوصل في الوصل واللام الشمسية، وحروف تُدغم فيما بعدها، مثل «ٱلشَّمْسِ» و«مِن رَّبِّهِمْ».")),
        Rule('Q', 0xFF1E9AD6.toInt(), t("قلقلة"), t("قلقلة"), t("القلقلة"),
            t("اهتزاز الصوت عند نطق أحد حروف «قطب جد» ساكناً، مثل «يَقْطَعُونَ»، وتكون أوضح عند الوقف مثل «أَحَدٌ».")),
    )

    /** Each rule's colour; the same in every language. */
    private val colours: Map<Char, Int> by lazy { rules.associate { it.code to it.color } }

    @Volatile private var lines: Array<String>? = null

    fun load(ctx: Context) {
        if (lines != null) return
        lines = ctx.assets.open("quran/tajweed.txt").bufferedReader().readLines().toTypedArray()
    }

    /**
     * Colours ayah [ayah] (0-based, in the whole text) inside [sb], where its displayed text
     * starts at [at]; [cut] letters were left off its start (the basmala shown in the header).
     * [face]: the font the text is shown in, which decides the words that need a [TajweedWord].
     * [widthsOnly]: for working out lines and pages, where only those words matter.
     */
    fun apply(sb: Spannable, ayah: Int, at: Int, cut: Int, length: Int, face: Typeface?, widthsOnly: Boolean = false) {
        val line = lines?.getOrNull(ayah) ?: return
        if (line.isEmpty() || length <= 0) return
        val colors = colours
        // The colour of each letter; 0 where there is none.
        val colour = IntArray(length)
        var any = false
        for (item in line.split(',')) {
            val color = colors[item[0]] ?: continue
            val dot = item.indexOf('.')
            val s = item.substring(1, dot).toInt() - cut
            val e = item.substring(dot + 1).toInt() - cut
            if (s < 0 || e > length || s >= e) continue
            java.util.Arrays.fill(colour, s, e, color)
            any = true
        }
        if (!any) return
        wholeLetters(sb, at, colour)
        var i = 0
        while (i < length) {
            if (isGap(sb[at + i])) {
                i++
                continue
            }
            var end = i
            while (end < length && !isGap(sb[at + end])) end++
            val runs = wordRuns(colour, i, end)
            if (runs != null && drawnWider(sb.subSequence(at + i, at + end).toString(), runs, face)) {
                sb.setSpan(TajweedWord(runs), at + i, at + end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else if (runs != null && !widthsOnly) {
                var from = i
                for (r in runs.indices step 2) {
                    val to = i + runs[r]
                    if (runs[r + 1] != 0) sb.setSpan(ForegroundColorSpan(runs[r + 1]), at + from, at + to, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    from = to
                }
            }
            i = end
        }
    }

    private fun isMark(c: Char) = Character.getType(c) == Character.NON_SPACING_MARK.toInt()

    /**
     * A letter and its marks take one colour: the letter's own, else its first coloured mark's.
     * Android draws each colour apart, so a mark coloured apart from its letter (the small alif
     * of a madd, say) lost its place on the letter and ran into the marks beside it.
     */
    internal fun wholeLetters(text: CharSequence, at: Int, colour: IntArray) {
        var s = 0
        val n = colour.size
        while (s < n) {
            var e = s + 1
            while (e < n && isMark(text[at + e])) e++
            if (e - s > 1) {
                var c = colour[s]
                if (c == 0) for (k in s + 1 until e) if (colour[k] != 0) { c = colour[k]; break }
                java.util.Arrays.fill(colour, s, e, c)
            }
            s = e
        }
    }

    private val wider = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private var probe: TextPaint? = null
    private var probeFace: Typeface? = null

    /**
     * Whether [word], drawn in its colours ([runs]), comes out wider than it is measured as plain
     * text: Android shapes each colour apart from its neighbours, which undoes the font's
     * joined forms across the colour's edge. Most words are the same either way and stay plain
     * coloured text; the wider ones are measured as drawn (a [TajweedWord]), or their line would
     * run past the screen's edge. Each spelling is tried once.
     */
    private fun drawnWider(word: String, runs: IntArray, face: Typeface?): Boolean {
        val key = buildString(word.length + runs.size * 10) {
            append(word)
            for (r in runs) append('|').append(r)
        }
        wider[key]?.let { return it }
        val result = synchronized(this) {
            if (probe == null || probeFace !== face) {
                probe = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = face
                    textSize = 64f
                }
                probeFace = face
                wider.clear()
            }
            val paint = probe!!
            val n = word.length
            val whole = paint.getRunAdvance(word, 0, n, 0, n, true, n)
            var pieces = 0f
            var from = 0
            for (r in runs.indices step 2) {
                val to = runs[r]
                if (to > from) pieces += paint.getRunAdvance(word, from, to, 0, n, true, to)
                from = to
            }
            pieces > whole + 0.05f
        }
        wider[key] = result
        return result
    }

    /** Words end at a space, or at the no-break space that ties a pause mark to its word. */
    private fun isGap(c: Char) = c == ' ' || c == '\u00A0'

    /** The word [from, to) as runs of one colour — pairs of (end within the word, colour) — or null when it has none. */
    private fun wordRuns(colour: IntArray, from: Int, to: Int): IntArray? {
        var coloured = false
        var count = 1
        for (k in from until to) {
            if (colour[k] != 0) coloured = true
            if (k > from && colour[k] != colour[k - 1]) count++
        }
        if (!coloured) return null
        val runs = IntArray(count * 2)
        var n = 0
        for (k in from until to) {
            if (k + 1 == to || colour[k + 1] != colour[k]) {
                runs[n++] = k + 1 - from
                runs[n++] = colour[k]
            }
        }
        return runs
    }
}

/**
 * A word that tajweed colours make wider. Android measures a line by its words as written, but
 * draws each colour as a piece of its own — shaped apart from its neighbours, so such a word comes
 * out wider than measured and a line that just fitted ran past the screen's edge. Here the word is
 * measured exactly as it is drawn, piece by piece, so every line fits.
 *
 * [runs]: pairs of (end within the word, colour), 0 for the text's own colour.
 */
class TajweedWord(private val runs: IntArray) : android.text.style.ReplacementSpan() {
    /**
     * While memorising, a word not shown yet keeps its width so the lines never move: null shows
     * the word, 0 leaves its place empty, any other colour draws a bar of the word's width.
     */
    var hidden: Int? = null

    /** The pieces' widths at one text size: working them out is the slow part, and a page is laid out many times. */
    private class Measured(val size: Float, val face: android.graphics.Typeface?, val widths: FloatArray, val total: Float)
    @Volatile private var latest: Measured? = null
    @Volatile private var earlier: Measured? = null

    private fun measured(paint: android.graphics.Paint, text: CharSequence, start: Int, end: Int): Measured {
        val size = paint.textSize
        val face = paint.typeface
        latest?.let { if (it.size == size && it.face === face) return it }
        earlier?.let { if (it.size == size && it.face === face) return it }
        val widths = FloatArray(runs.size / 2)
        var total = 0f
        var from = start
        for (i in runs.indices step 2) {
            val to = (start + runs[i]).coerceAtMost(end)
            if (to > from) widths[i / 2] = paint.getRunAdvance(text, from, to, start, end, true, to)
            total += widths[i / 2]
            from = to
        }
        return Measured(size, face, widths, total).also {
            earlier = latest
            latest = it
        }
    }

    override fun getSize(paint: android.graphics.Paint, text: CharSequence?, start: Int, end: Int, fm: android.graphics.Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return kotlin.math.ceil(measured(paint, text ?: return 0, start, end).total).toInt()
    }

    override fun draw(
        canvas: android.graphics.Canvas, text: CharSequence?, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: android.graphics.Paint,
    ) {
        text ?: return
        val base = paint.color
        val hide = hidden
        if (hide != null) {
            if (hide != 0) {
                val w = measured(paint, text, start, end).total
                val h = paint.textSize * 0.5f
                paint.color = hide
                canvas.drawRoundRect(android.graphics.RectF(x + 2, y - h, x + w - 2, y + h * 0.15f), h / 2, h / 2, paint)
                paint.color = base
            }
            return
        }
        // Right to left: each piece ends where the one before it began.
        val m = measured(paint, text, start, end)
        var edge = x + m.total
        var from = start
        for (i in runs.indices step 2) {
            val to = (start + runs[i]).coerceAtMost(end)
            if (to > from) {
                paint.color = if (runs[i + 1] != 0) runs[i + 1] else base
                edge -= m.widths[i / 2]
                canvas.drawTextRun(text, from, to, start, end, edge, y.toFloat(), true, paint)
            }
            from = to
        }
        paint.color = base
    }
}
