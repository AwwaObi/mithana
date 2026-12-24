package com.adhan.widget

import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint

/** A character within an ayah, needed only when a long ayah spans more than one screen. */
internal data class QuranReadingPoint(val ayah: Int, val character: Int = 0) : Comparable<QuranReadingPoint> {
    override fun compareTo(other: QuranReadingPoint): Int =
        if (ayah == other.ayah) character.compareTo(other.character) else ayah.compareTo(other.ayah)
}

internal data class QuranPageSlice(
    val start: QuranReadingPoint,
    val lastAyah: Int,
    val endCharacter: Int,
    val surahHeading: Int?,
)

/** [whole]: every slice starts and ends on an ayah's edge, so the page can be measured and fitted. */
internal data class QuranReaderPage(val slices: List<QuranPageSlice>, val whole: Boolean = true) {
    val start get() = slices.first().start
    val lastAyah get() = slices.last().lastAyah
}

/** Verse starts are relative to the paragraph, with a sentinel at the end. */
internal class QuranReadingParagraph(val firstAyah: Int, val text: CharSequence, private val starts: IntArray) {
    /** Where ayah [ayah] (numbered in the whole Quran) starts in [text]; one past the last is the end. */
    fun startOf(ayah: Int): Int = starts[ayah - firstAyah]

    fun boundaryAtOrBefore(offset: Int): Int = starts[indexAt(offset)]

    fun boundaryAtOrAfter(offset: Int): Int {
        val index = starts.binarySearch(offset)
        return starts[if (index >= 0) index else -index - 1]
    }

    fun pointAt(offset: Int): QuranReadingPoint {
        val index = indexAt(offset)
        return QuranReadingPoint(firstAyah + index, offset - starts[index])
    }

    private fun indexAt(offset: Int): Int {
        val index = starts.binarySearch(offset)
        return if (index >= 0) index else -index - 2
    }
}

/** Packs full ayahs where possible and uses a line break when one ayah exceeds a page. */
internal class QuranPagination(
    private val paint: TextPaint,
    private val width: Int,
    private val height: Int,
    private val paragraphPadding: Int,
    private val headingHeights: IntArray,
    private val lineSpacing: Float = QURAN_PAGE_LINE_SPACING,
) {
    /**
     * Pages at the paint's size. With [squeeze] below 1 a page that would end early (the next ayah
     * too long for what is left) takes further ayahs while the whole page fits at that scale.
     */
    fun build(
        paragraphAt: (Int) -> QuranReadingParagraph,
        squeeze: Float = 1f,
        surahOf: (Int) -> Int = { 0 },
    ): List<QuranReaderPage> {
        val pages = ArrayList<QuranReaderPage>()
        val slices = ArrayList<QuranPageSlice>()
        var usedHeight = 0
        var window = 280
        var whole = true

        fun nextPage() {
            pages += QuranReaderPage(slices.toList(), whole)
            slices.clear()
            usedHeight = 0
            whole = true
        }

        for (surah in headingHeights.indices) {
            val paragraph = paragraphAt(surah)
            var start = 0
            while (start < paragraph.text.length) {
                if (Thread.currentThread().isInterrupted) return emptyList()
                val headingHeight = if (start == 0) headingHeights[surah] else 0
                val room = height - usedHeight - headingHeight - paragraphPadding
                var fit = fit(paragraph, start, room, window)
                if (fit == null) {
                    if (slices.isNotEmpty()) {
                        nextPage()
                        continue
                    }
                    // A very short viewport can have less space than even the heading and one
                    // line. Retain that line at the requested size and let this page scroll.
                    val layout = probe(paragraph, start, window)
                    val end = layout.getLineEnd(0)
                    fit = Fit(end, layout.getLineBottom(0))
                }
                val onEdges = paragraph.boundaryAtOrBefore(start) == start && paragraph.boundaryAtOrBefore(fit.end) == fit.end
                if (squeeze < 1f && onEdges && fit.end < paragraph.text.length) {
                    paragraphs[surah] = paragraph
                    var end = fit.end
                    while (end < paragraph.text.length) {
                        val next = paragraph.boundaryAtOrAfter(end + 1)
                        val trial = slices + QuranPageSlice(paragraph.pointAt(start), paragraph.pointAt(next - 1).ayah, WHOLE_AYAH, surah.takeIf { start == 0 })
                        if (needed(QuranReaderPage(trial), squeeze, paragraphAt, surahOf) <= height) end = next else break
                    }
                    if (end != fit.end) fit = Fit(end, height - usedHeight - headingHeight - paragraphPadding)
                }
                if (!onEdges) whole = false
                val last = paragraph.pointAt(fit.end - 1)
                slices += QuranPageSlice(paragraph.pointAt(start), last.ayah, last.character + 1, surah.takeIf { start == 0 })
                usedHeight += headingHeight + paragraphPadding + fit.height
                if (start < fit.end && fit.end < paragraph.text.length) {
                    window = ((fit.end - start) * 3 / 2).coerceAtLeast(90)
                }
                start = fit.end
                if (start < paragraph.text.length) nextPage()
            }
            // Al-Fatiha has a page of its own, as in the printed mushaf.
            if (surah == 0 && slices.isNotEmpty()) nextPage()
        }
        if (slices.isNotEmpty()) nextPage()
        return pages
    }

    // ---- fixed pages (the King Fahd mushaf): each page's text sized to fill the height ----

    private val paragraphs = HashMap<Int, QuranReadingParagraph>()

    /** The height [page] needs with its text at [scale] times the paint's size. */
    private fun needed(page: QuranReaderPage, scale: Float, paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int): Int {
        val p = if (scale == 1f) paint else TextPaint(paint).apply { textSize = paint.textSize * scale }
        var total = 0
        for (slice in page.slices) {
            val surah = surahOf(slice.start.ayah)
            val par = paragraphs.getOrPut(surah) { paragraphAt(surah) }
            total += paragraphPadding + (slice.surahHeading?.let { headingHeights[it] } ?: 0)
            total += layout(par.text, par.startOf(slice.start.ayah), par.startOf(slice.lastAyah + 1), p).height
        }
        return total
    }

    /** Text grows about with the square of its size: the scale at which [page] would just fill. */
    private fun estimate(page: QuranReaderPage, paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int): Float {
        var fixed = 0
        for (slice in page.slices) fixed += paragraphPadding + (slice.surahHeading?.let { headingHeights[it] } ?: 0)
        val text = needed(page, 1f, paragraphAt, surahOf) - fixed
        return if (text <= 0) Float.MAX_VALUE else Math.sqrt(((height - fixed).coerceAtLeast(1)).toDouble() / text).toFloat()
    }

    /** The scale of a usual page, from a sample of [pages] (most hold about the same text). */
    fun usualScale(pages: List<QuranReaderPage>, paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int): Float {
        val sample = (pages.size / 10 until pages.size step (pages.size / 24).coerceAtLeast(1)).map { pages[it] }
        return sample.map { estimate(it, paragraphAt, surahOf) }.sorted()[sample.size / 2]
    }

    /**
     * [page]'s own scale, so its text fills the height (a few layouts, quick enough while binding).
     * Short pages (Al-Fatiha, surah openings) grow at most [maxGrowth] beyond [usual]; crowded
     * ones shrink down to [minScale].
     */
    fun pageScale(
        page: QuranReaderPage, usual: Float,
        paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int,
        minScale: Float, maxGrowth: Float = 1.6f, even: Boolean = false,
    ): Float {
        val s = fillScale(page, usual, paragraphAt, surahOf, minScale, maxGrowth)
        return if (even) evenScale(page, s, paragraphAt, surahOf, minScale) else s
    }

    /**
     * Lines are stretched to both edges by widening their spaces, so in a narrow column (half of an
     * open fold) a long word that moves to the next line leaves wide holes behind it. A slightly
     * smaller size breaks the lines elsewhere: the largest one from [fill] down without such holes,
     * or the one with the smallest.
     */
    private fun evenScale(
        page: QuranReaderPage, fill: Float,
        paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int, minScale: Float,
    ): Float {
        var best = fill
        var bestGap = Float.MAX_VALUE
        for (step in 0..EVEN_STEPS) {
            val s = fill * (1f - step * 0.03f)
            if (step > 0 && s < minScale) break
            val gap = widestGap(page, s, paragraphAt, surahOf)
            if (gap <= EVEN_GAP) return s
            if (gap < bestGap - 0.05f) { bestGap = gap; best = s }
        }
        return best
    }

    /** The most a space on [page] is widened by at [scale], as a share of the text size. */
    private fun widestGap(page: QuranReaderPage, scale: Float, paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int): Float {
        val p = TextPaint(paint).apply { textSize = paint.textSize * scale }
        var widest = 0f
        for (slice in page.slices) {
            val par = paragraphs.getOrPut(surahOf(slice.start.ayah)) { paragraphAt(surahOf(slice.start.ayah)) }
            val lay = layout(par.text, par.startOf(slice.start.ayah), par.startOf(slice.lastAyah + 1), p)
            // The last line stays as it is, centred.
            for (line in 0 until lay.lineCount - 1) {
                var end = lay.getLineEnd(line)
                val start = lay.getLineStart(line)
                while (end > start && lay.text[end - 1] == ' ') end--
                val spaces = (start until end).count { lay.text[it] == ' ' }
                if (spaces > 0) widest = maxOf(widest, (width - lay.getLineMax(line)) / spaces / p.textSize)
            }
        }
        return widest
    }

    private fun fillScale(
        page: QuranReaderPage, usual: Float,
        paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int,
        minScale: Float, maxGrowth: Float,
    ): Float {
        val cap = usual * maxGrowth
        var s = minOf(estimate(page, paragraphAt, surahOf), cap).coerceAtLeast(minScale)
        var shrunk = false
        while (s > minScale && needed(page, s, paragraphAt, surahOf) > height) {
            s = (s * 0.96f).coerceAtLeast(minScale)
            shrunk = true
        }
        // The estimate runs a little small: grow while the page still fits.
        if (!shrunk) repeat(3) {
            val bigger = s * 1.04f
            if (bigger <= cap && needed(page, bigger, paragraphAt, surahOf) <= height) s = bigger else return s
        }
        return s
    }

    private data class Fit(val end: Int, val height: Int)

    private fun fit(paragraph: QuranReadingParagraph, start: Int, room: Int, window: Int): Fit? {
        if (room <= 0) return null
        var layout = probe(paragraph, start, window)
        var end = layout.getLineEnd(layout.lineCount - 1)
        // Limit shaping to a window around the current page. Widen it on roomy displays.
        while (layout.height <= room && end < paragraph.text.length) {
            val next = paragraph.boundaryAtOrAfter((start + (end - start) * 2).coerceAtMost(paragraph.text.length))
            layout = layout(paragraph.text, start, next)
            end = next
        }
        if (layout.height <= room) return Fit(end, layout.height)

        for (line in layout.lineCount - 1 downTo 0) {
            if (layout.getLineTop(line) >= room) continue
            val lineEnd = layout.getLineEnd(line)
            val verseEnd = paragraph.boundaryAtOrBefore(lineEnd)
            val cut = if (verseEnd > start) verseEnd else lineEnd
            if (cut <= start) continue
            val height = layout(paragraph.text, start, cut).height
            if (height <= room) return Fit(cut, height)
        }
        return null
    }

    private fun probe(paragraph: QuranReadingParagraph, start: Int, window: Int): StaticLayout {
        val end = paragraph.boundaryAtOrAfter((start + window).coerceAtMost(paragraph.text.length))
        return layout(paragraph.text, start, end)
    }

    @android.annotation.SuppressLint("WrongConstant")  // Layout's constant equals LineBreaker's (API 29)
    private fun layout(text: CharSequence, start: Int, end: Int, paint: TextPaint = this.paint): StaticLayout =
        StaticLayout.Builder.obtain(text, start, end, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setLineSpacing(0f, lineSpacing)
            .apply {
                if (Build.VERSION.SDK_INT >= 28) setUseLineSpacingFromFallbacks(true)
            }
            .build()
}

internal const val QURAN_PAGE_LINE_SPACING = 1.18f

/** [QuranPagination.pageScale] with even lines: how many sizes it tries, and the widening it accepts. */
private const val EVEN_STEPS = 6
private const val EVEN_GAP = 0.45f

/** A slice's end that takes in its last ayah whole. */
internal const val WHOLE_AYAH = Int.MAX_VALUE

/**
 * The 604 pages of the King Fahd Complex's Madani mushaf: [pageStarts] holds each page's first
 * ayah and [suraStarts] each surah's, both numbered 0 until [ayahCount].
 */
internal fun madaniReaderPages(pageStarts: IntArray, suraStarts: IntArray, ayahCount: Int): List<QuranReaderPage> =
    pageStarts.indices.map { p ->
        val to = pageStarts.getOrElse(p + 1) { ayahCount }
        val slices = ArrayList<QuranPageSlice>()
        var a = pageStarts[p]
        while (a < to) {
            var surah = java.util.Arrays.binarySearch(suraStarts, a)
            if (surah < 0) surah = -surah - 2
            val end = minOf(to, suraStarts.getOrElse(surah + 1) { ayahCount })
            slices += QuranPageSlice(QuranReadingPoint(a), end - 1, WHOLE_AYAH, surah.takeIf { a == suraStarts[surah] })
            a = end
        }
        QuranReaderPage(slices)
    }
