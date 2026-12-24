package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import kotlin.math.max
import kotlin.math.min

/**
 * Quran text that can highlight ayahs with soft rounded marks drawn just around the words on
 * each line (not the whole line height with its wide spacing).
 */
class QuranTextView(ctx: Context) : AppCompatTextView(ctx) {
    /** Character ranges to highlight: start, end and colour. */
    var highlights: List<Triple<Int, Int, Int>> = emptyList()
        set(v) {
            field = v
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val region = android.graphics.Region()
    private val clip = android.graphics.Region()
    private val piece = android.graphics.Rect()
    private val path = android.graphics.Path()
    /** The highlight's corners: the app's small cut ([Shapes.SMALL]), not rounded. */
    private val cutSize = Shapes.SMALL * resources.displayMetrics.density
    private val cutPath = android.graphics.Path()

    private fun drawCut(canvas: Canvas, r: RectF) {
        val c = min(cutSize, min(r.width(), r.height()) / 2)
        cutPath.reset()
        cutPath.moveTo(r.left + c, r.top)
        cutPath.lineTo(r.right - c, r.top)
        cutPath.lineTo(r.right, r.top + c)
        cutPath.lineTo(r.right, r.bottom - c)
        cutPath.lineTo(r.right - c, r.bottom)
        cutPath.lineTo(r.left + c, r.bottom)
        cutPath.lineTo(r.left, r.bottom - c)
        cutPath.lineTo(r.left, r.top + c)
        cutPath.close()
        canvas.drawPath(cutPath, fill)
    }
    private val padX = 4 * resources.displayMetrics.density

    /**
     * Lines stretched to both edges of the page, as in the printed mushaf, by widening the spaces
     * between words (Android 8 and later; the last line of the text stays as it is).
     */
    var justified = false
        @android.annotation.SuppressLint("WrongConstant")  // Layout's constants equal LineBreaker's (API 29)
        set(v) {
            field = v
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                justificationMode = if (v) android.text.Layout.JUSTIFICATION_MODE_INTER_WORD else android.text.Layout.JUSTIFICATION_MODE_NONE
            }
        }

    /**
     * How a stretched line differs from where Android says its letters are: it draws the line
     * stretched, but still reports each letter's place as if it were not. [extra] is what every
     * space gained, [spaces] the middle of each space as reported, from the right.
     */
    private class Stretch(val extra: Float, val spaces: FloatArray)
    private var stretchOf: android.text.Layout? = null
    private val stretches = HashMap<Int, Stretch?>()

    private fun stretch(lay: android.text.Layout, line: Int): Stretch? {
        if (!justified || android.os.Build.VERSION.SDK_INT < 26) return null
        if (stretchOf !== lay) {
            stretchOf = lay
            stretches.clear()
        }
        return stretches.getOrPut(line) { measureStretch(lay, line) }
    }

    private fun measureStretch(lay: android.text.Layout, line: Int): Stretch? {
        val t = lay.text
        val start = lay.getLineStart(line)
        val end = lay.getLineEnd(line)
        // The last line, and one ended by a new line, are not stretched; neither is left-to-right text handled here.
        if (end >= t.length || end <= start || t[end - 1] == '\n' || lay.getParagraphDirection(line) != android.text.Layout.DIR_RIGHT_TO_LEFT) return null
        var shown = end
        while (shown > start && t[shown - 1] == ' ') shown--
        if (shown == end) return null
        var count = 0
        for (i in start until shown) if (t[i] == ' ') count++
        if (count == 0) return null
        // Measured, not assumed: on a system that reports stretched places this comes out as nothing.
        val reported = kotlin.math.abs(lay.getPrimaryHorizontal(start) - lay.getPrimaryHorizontal(shown))
        val extra = (lay.width - reported) / count
        if (kotlin.math.abs(extra) < 0.01f) return null
        val spaces = FloatArray(count)
        var n = 0
        for (i in start until shown) {
            if (t[i] == ' ') spaces[n++] = (lay.getPrimaryHorizontal(i) + lay.getPrimaryHorizontal(i + 1)) / 2
        }
        spaces.sortDescending()
        return Stretch(extra, spaces)
    }

    /** Where the reported place [x] on [line] is drawn: moved left by every stretched space to its right. */
    private fun drawnX(lay: android.text.Layout, line: Int, x: Float): Float {
        val s = stretch(lay, line) ?: return x
        var before = 0
        while (before < s.spaces.size && s.spaces[before] > x) before++
        return x - s.extra * before
    }

    /** The offset in the text at [x] (within the text's own area) on [line], as the line is drawn. */
    fun offsetAt(line: Int, x: Float): Int {
        val lay = layout ?: return 0
        val s = stretch(lay, line) ?: return lay.getOffsetForHorizontal(line, x)
        // Back from the drawn place to the reported one: add what the spaces to its right gained.
        var before = 0
        while (before < s.spaces.size && s.spaces[before] - s.extra * (before + 0.5f) > x) before++
        return lay.getOffsetForHorizontal(line, x + s.extra * before)
    }

    /**
     * The ayahs in the text: the first one's number, where each begins, which is selected, what is
     * read out for one (null: its words as shown), and what a tap and a hold on one do.
     */
    class Ayahs(
        val first: Int, val starts: IntArray, val selected: Int,
        val spoken: (Int) -> String?, val onTap: (Int) -> Unit, val onHold: (Int) -> Unit,
    )

    var ayahs: Ayahs? = null
        set(v) {
            field = v
            val n = nodes ?: AyahNodes().also {
                nodes = it
                ViewCompat.setAccessibilityDelegate(this, it)
            }
            n.invalidateRoot()
        }

    /** The ayah at a touch ([x], [y] in this view), or -1. */
    fun ayahAt(x: Float, y: Float): Int {
        val a = ayahs ?: return -1
        val lay = layout ?: return -1
        val offset = offsetAt(lay.getLineForVertical((y - totalPaddingTop).toInt()), x - totalPaddingLeft)
        var i = java.util.Arrays.binarySearch(a.starts, offset)
        if (i < 0) i = -i - 2
        return a.first + i.coerceIn(0, a.starts.lastIndex)
    }

    private var nodes: AyahNodes? = null

    /** Puts the screen reader on [ayah] (the text drawn again after a tap leaves it nowhere). */
    fun focusAyah(ayah: Int) {
        nodes?.getAccessibilityNodeProvider(this)?.performAction(ayah, AccessibilityNodeInfoCompat.ACTION_ACCESSIBILITY_FOCUS, null)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        nodes?.dispatchHoverEvent(event) == true || super.dispatchHoverEvent(event)

    /**
     * Each ayah is an item of its own for a screen reader: its double tap has no place on the
     * screen, so on one long text it could not tell which ayah is meant.
     */
    private inner class AyahNodes : ExploreByTouchHelper(this@QuranTextView) {
        override fun getVirtualViewAt(x: Float, y: Float): Int = ayahAt(x, y).let { if (it < 0) INVALID_ID else it }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            val a = ayahs ?: return
            for (i in a.starts.indices) ids.add(a.first + i)
        }

        override fun onPopulateNodeForHost(node: AccessibilityNodeInfoCompat) {
            node.text = ""
            node.isClickable = false
            node.isLongClickable = false
            node.isFocusable = false
            node.removeAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK)
            node.removeAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK)
            node.removeAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_FOCUS)
        }

        @Suppress("DEPRECATION")  // the helper works out the place on screen from this one
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val a = ayahs
            val lay = layout
            val i = id - (a?.first ?: 0)
            if (a == null || lay == null || i !in a.starts.indices) {
                // Asked for just as the text changed.
                node.contentDescription = ""
                node.setBoundsInParent(android.graphics.Rect(0, 0, 1, 1))
                return
            }
            val shown = lay.text
            val from = a.starts[i].coerceAtMost(shown.length)
            val to = (a.starts.getOrNull(i + 1) ?: shown.length).coerceIn(from, shown.length)
            node.text = a.spoken(id) ?: shown.subSequence(from, to).toString().trim()
            val l1 = lay.getLineForOffset(from)
            val l2 = lay.getLineForOffset(max(from, to - 1))
            var left = totalPaddingLeft.toFloat()
            var right = (width - totalPaddingRight).toFloat()
            if (l1 == l2) {
                val x1 = drawnX(lay, l1, lay.getPrimaryHorizontal(from))
                val x2 = drawnX(lay, l1, lay.getPrimaryHorizontal(max(from, to - 1)))
                right = left + max(x1, x2)
                left += min(x1, x2)
            }
            node.setBoundsInParent(android.graphics.Rect(
                left.toInt(), totalPaddingTop + lay.getLineTop(l1), max(right, left + 1).toInt(), totalPaddingTop + lay.getLineBottom(l2),
            ))
            // Ayahs share lines, so their places alone don't give the order.
            if (i > 0) node.setTraversalAfter(this@QuranTextView, id - 1)
            node.isSelected = id == a.selected
            node.isClickable = true
            node.isLongClickable = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            node.addAction(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK)
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, arguments: Bundle?): Boolean {
            val a = ayahs ?: return false
            if (id - a.first !in a.starts.indices) return false
            when (action) {
                AccessibilityNodeInfoCompat.ACTION_CLICK -> {
                    sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED)
                    a.onTap(id)
                }
                AccessibilityNodeInfoCompat.ACTION_LONG_CLICK -> a.onHold(id)
                else -> return false
            }
            return true
        }
    }

    override fun onDraw(canvas: Canvas) {
        val lay = layout
        if (lay != null && highlights.isNotEmpty()) {
            val fm = paint.fontMetrics
            canvas.save()
            canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
            for ((start, end, color) in highlights) {
                if (start >= end) continue
                fill.color = color
                for (line in lay.getLineForOffset(start)..lay.getLineForOffset(max(start, end - 1))) {
                    val ls = lay.getLineStart(line)
                    val le = lay.getLineEnd(line)
                    val s = max(start, ls)
                    val e = min(end, le)
                    if (s >= e) continue
                    // Android's own selection shape knows exactly where mixed Arabic and numbers sit;
                    // split it into its pieces (one per run of text) and round each one.
                    // Leave out spaces at the line's end, which the selection stretches to the edge.
                    var e2 = e
                    while (e2 > s && text[e2 - 1].isWhitespace()) e2--
                    if (e2 <= s) continue
                    path.reset()
                    lay.getSelectionPath(s, e2, path)
                    region.setPath(path, clip.apply { set(-10000, -10000, 10000, 10000) })
                    val it = android.graphics.RegionIterator(region)
                    val base = lay.getLineBaseline(line).toFloat()
                    while (it.next(piece)) {
                        if (piece.width() <= 0) continue
                        rect.set(drawnX(lay, line, piece.left.toFloat()) - padX, base + fm.ascent * 0.92f,
                            drawnX(lay, line, piece.right.toFloat()) + padX, base + fm.descent * 1.15f)
                        drawCut(canvas, rect)
                    }
                }
            }
            canvas.restore()
        }
        super.onDraw(canvas)
    }
}

/**
 * How the end-of-ayah marks look, chosen in the Quran screen: the mushaf medallion (default), the
 * classic sign of the Quran font, a frame from the ornaments font with the number inside, or a pair
 * of ornament brackets around the number.
 */
class AyahMarks(ctx: android.content.Context, val key: String) {
    val medallion: android.graphics.drawable.Drawable = ctx.getDrawable(R.drawable.ayah_marker)!!
    val ornaments: android.graphics.Typeface? =
        runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.ayah_ornaments) }.getOrNull()
    val gold = ctx.getColor(R.color.primary)
    /** Clean, classic digits for the ayah number (Amiri bold). */
    val numberFont: android.graphics.Typeface = android.graphics.Typeface.create(
        runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.amiri) }.getOrNull()
            ?: android.graphics.Typeface.SERIF,
        android.graphics.Typeface.BOLD,
    )
    val numberColor = 0xFF2B1F05.toInt()
    val ink = ctx.getColor(R.color.on_surface)
    /** Bookmarked ayahs: a ribbon and ring in this colour on their end mark. */
    val bookmark = 0xFFB3261E.toInt()

    companion object {
        const val MEDALLION = "medallion"
        const val CLASSIC = "classic"

        /** Ornament-font frames that hold the number (D and E are damaged in the font; B and a have a dot where the number goes). */
        private const val FRAMES = "CFGHbcdefgh"

        /** Ornament-font bracket pairs: left half, right half. */
        private val PAIRS = listOf("L" to "l", "M" to "m", "O" to "o")

        val ALL: List<String> = listOf(MEDALLION, CLASSIC) + FRAMES.map { "frame:$it" } + PAIRS.map { "pair:${it.first}${it.second}" }

        private fun prefs(ctx: android.content.Context) = ctx.getSharedPreferences("quran", android.content.Context.MODE_PRIVATE)
        /** The saved design, or the medallion when it was removed from the list. */
        fun load(ctx: android.content.Context): AyahMarks {
            val key = prefs(ctx).getString("marks.style", MEDALLION) ?: MEDALLION
            return AyahMarks(ctx, if (key in ALL) key else MEDALLION)
        }
        fun save(ctx: android.content.Context, key: String) = prefs(ctx).edit().putString("marks.style", key).apply()
    }
}

/**
 * One end-of-ayah mark, drawn in place of the ayah number's digits (which stay in the text).
 * [bookmarked]: a saved reading place, shown by a ribbon over the mark and a ring around it.
 */
class AyahMarkSpan(
    private val marks: AyahMarks,
    private val number: String,
    private val bookmarked: Boolean = false,
) : android.text.style.ReplacementSpan() {
    private val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyphBounds = android.graphics.Rect()
    private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbon = android.graphics.Path()

    /** Ribbon hanging over the mark's top, and a ring round it, centred at [cx]. */
    private fun drawBookmark(canvas: Canvas, cx: Float, centreY: Float, h: Float, w: Float) {
        ribbonPaint.color = marks.bookmark
        ribbonPaint.style = Paint.Style.STROKE
        ribbonPaint.strokeWidth = h * 0.07f
        canvas.drawOval(cx - w / 2 - h * 0.06f, centreY - h * 0.56f, cx + w / 2 + h * 0.06f, centreY + h * 0.56f, ribbonPaint)
        ribbonPaint.style = Paint.Style.FILL
        val rw = h * 0.16f
        val top = centreY - h * 0.78f
        val bottom = centreY - h * 0.36f
        ribbon.reset()
        ribbon.moveTo(cx - rw, top)
        ribbon.lineTo(cx + rw, top)
        ribbon.lineTo(cx + rw, bottom)
        ribbon.lineTo(cx, bottom - rw * 0.8f)
        ribbon.lineTo(cx - rw, bottom)
        ribbon.close()
        canvas.drawPath(ribbon, ribbonPaint)
    }

    private fun height(paint: Paint) = paint.textSize * 1.32f

    /** Scales an ornament [glyph] to height [h]; returns its width. */
    private fun glyphWidth(glyph: String, h: Float): Float {
        glyphPaint.typeface = marks.ornaments
        glyphPaint.textSize = 100f
        glyphPaint.getTextBounds(glyph, 0, glyph.length, glyphBounds)
        val scale = h / glyphBounds.height().coerceAtLeast(1)
        glyphPaint.textSize = 100f * scale
        glyphPaint.getTextBounds(glyph, 0, glyph.length, glyphBounds)
        return glyphBounds.width().toFloat()
    }

    /** Draws [glyph] at height [h] with its left edge at [left], centred on [centreY]. */
    private fun drawGlyph(canvas: Canvas, glyph: String, h: Float, left: Float, centreY: Float) {
        glyphWidth(glyph, h)
        glyphPaint.color = marks.gold
        canvas.drawText(glyph, left - glyphBounds.left, centreY - glyphBounds.exactCenterY(), glyphPaint)
    }

    private fun numberWidth(paint: Paint, size: Float): Float {
        numPaint.typeface = marks.numberFont
        numPaint.textSize = size
        return numPaint.measureText(number)
    }

    private fun width(paint: Paint): Float {
        val h = height(paint)
        val k = marks.key
        return when {
            k == AyahMarks.CLASSIC -> paint.measureText("۝$number")
            k.startsWith("frame:") -> maxOf(glyphWidth(k.substring(6), h), h * 0.8f)
            k.startsWith("pair:") -> glyphWidth(k.substring(5, 6), h) + glyphWidth(k.substring(6, 7), h) +
                numberWidth(paint, paint.textSize * 0.75f) + paint.textSize * 0.16f
            else -> h * (if (number.length >= 3) 0.98f else 0.86f)
        }
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return (width(paint) + paint.textSize * 0.12f).toInt()
    }

    override fun draw(
        canvas: Canvas, text: CharSequence?, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint,
    ) {
        val h = height(paint)
        val left = x + paint.textSize * 0.06f
        // Centred on the letters' middle, just above the baseline.
        val centreY = y - paint.textSize * 0.32f
        val k = marks.key
        /** [maxWidth]: the room inside the frame; a longer number (100 and up) is drawn smaller to fit. */
        fun number(cx: Float, size: Float, color: Int, maxWidth: Float = Float.MAX_VALUE) {
            numPaint.typeface = marks.numberFont
            numPaint.textSize = size
            val needed = numPaint.measureText(number)
            if (needed > maxWidth) numPaint.textSize = size * maxWidth / needed
            numPaint.color = if (color == marks.ink) marks.numberColor else color
            val textSize = numPaint.textSize
            val fm = numPaint.fontMetrics
            val baseY = centreY - (fm.ascent + fm.descent) / 2
            haloPaint.set(numPaint)
            haloPaint.style = Paint.Style.STROKE
            haloPaint.strokeWidth = textSize * 0.16f
            haloPaint.strokeJoin = Paint.Join.ROUND
            haloPaint.color = 0xFFF8F3E3.toInt()
            canvas.drawText(number, cx, baseY, haloPaint)
            canvas.drawText(number, cx, baseY, numPaint)
        }
        when {
            k == AyahMarks.CLASSIC -> {
                val old = paint.color
                paint.color = if (bookmarked) marks.bookmark else marks.gold
                canvas.drawText("۝$number", x, y.toFloat(), paint)
                paint.color = old
            }
            k.startsWith("frame:") -> {
                val glyph = k.substring(6)
                val w = maxOf(glyphWidth(glyph, h), h * 0.8f)
                drawGlyph(canvas, glyph, h, left + (w - glyphWidth(glyph, h)) / 2, centreY)
                number(left + w / 2, h * 0.47f, marks.ink, maxWidth = w * 0.5f)
            }
            k.startsWith("pair:") -> {
                val l = k.substring(5, 6)
                val r = k.substring(6, 7)
                val gap = paint.textSize * 0.08f
                val lw = glyphWidth(l, h)
                drawGlyph(canvas, l, h, left, centreY)
                val nw = numberWidth(paint, paint.textSize * 0.75f)
                number(left + lw + gap + nw / 2, paint.textSize * 0.75f, marks.ink)
                drawGlyph(canvas, r, h, left + lw + gap + nw + gap, centreY)
            }
            else -> {
                val w = h * (if (number.length >= 3) 0.98f else 0.86f)
                marks.medallion.setBounds(left.toInt(), (centreY - h / 2).toInt(), (left + w).toInt(), (centreY + h / 2).toInt())
                marks.medallion.draw(canvas)
                number(left + w / 2, h * 0.52f, marks.numberColor, maxWidth = w * 0.62f)
            }
        }
        if (bookmarked && k != AyahMarks.CLASSIC) drawBookmark(canvas, left + width(paint) / 2, centreY, h, width(paint))
    }
}
