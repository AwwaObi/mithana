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

internal data class QuranReaderPage(val slices: List<QuranPageSlice>) {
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
) {
    fun build(paragraphAt: (Int) -> QuranReadingParagraph): List<QuranReaderPage> {
        val pages = ArrayList<QuranReaderPage>()
        val slices = ArrayList<QuranPageSlice>()
        var usedHeight = 0
        var window = 280

        fun nextPage() {
            pages += QuranReaderPage(slices.toList())
            slices.clear()
            usedHeight = 0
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

    /**
     * The text scale at which every one of [pages] fits: page text grows about with the square of
     * the size, so each page gives an estimate; the tightest pages are then laid out to confirm.
     */
    fun fittingScale(pages: List<QuranReaderPage>, paragraphAt: (Int) -> QuranReadingParagraph, surahOf: (Int) -> Int): Float {
        val paragraphs = HashMap<Int, QuranReadingParagraph>()
        fun paragraph(surah: Int) = paragraphs.getOrPut(surah) { paragraphAt(surah) }
        fun measure(page: QuranReaderPage, p: TextPaint): Pair<Int, Int> {
            var fixed = 0
            var text = 0
            for (slice in page.slices) {
                val par = paragraph(surahOf(slice.start.ayah))
                fixed += paragraphPadding + (slice.surahHeading?.let { headingHeights[it] } ?: 0)
                text += layout(par.text, par.startOf(slice.start.ayah), par.startOf(slice.lastAyah + 1), p).height
            }
            return fixed to text
        }
        val estimates = pages.map { page ->
            if (Thread.currentThread().isInterrupted) return 1f
            val (fixed, text) = measure(page, paint)
            if (text <= 0) Float.MAX_VALUE else Math.sqrt(((height - fixed).coerceAtLeast(1)).toDouble() / text).toFloat()
        }
        var scale = estimates.min()
        val tightest = estimates.indices.sortedBy { estimates[it] }.take(24)
        repeat(16) {
            if (Thread.currentThread().isInterrupted) return scale
            val p = TextPaint(paint).apply { textSize = paint.textSize * scale }
            if (tightest.all { i -> measure(pages[i], p).let { (fixed, text) -> fixed + text <= height } }) return scale
            scale *= 0.96f
        }
        return scale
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

    private fun layout(text: CharSequence, start: Int, end: Int, paint: TextPaint = this.paint): StaticLayout =
        StaticLayout.Builder.obtain(text, start, end, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setLineSpacing(0f, QURAN_PAGE_LINE_SPACING)
            .apply {
                if (Build.VERSION.SDK_INT >= 28) setUseLineSpacingFromFallbacks(true)
            }
            .build()
}

internal const val QURAN_PAGE_LINE_SPACING = 1.18f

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
