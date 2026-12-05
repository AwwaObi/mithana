package com.adhan.widget.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

/** The phone app's colours on the watch's dark round screen. */
object WearColors {
    val bg = Color.Black             // Wear OS quality rule WO-V13: black behind apps and tiles
    val tile = Color(0xFF17305A)     // a card on the navy
    val gold = Color(0xFFE0B84F)     // ornament lines and the shown page
    val teal = Color(0xFF6FC2B8)     // «now»: the next prayer only
    val text = Color(0xFFF4EFE4)     // ivory text
    val lattice = Color(0x0DF4EFE4)  // the very faint zellige lattice
}

object WearFonts {
    val body = FontFamily(Font(R.font.almarai_regular, FontWeight.Normal), Font(R.font.almarai_bold, FontWeight.Bold))
    val kufi = FontFamily(Font(R.font.reemkufi_regular))
}

val PRAYER_NAMES = intArrayOf(R.string.fajr, R.string.sunrise, R.string.dhuhr, R.string.asr, R.string.maghrib, R.string.isha)

fun style(size: TextUnit, color: Color = WearColors.text, bold: Boolean = true, family: FontFamily = WearFonts.body) =
    TextStyle(color = color, fontSize = size, fontFamily = family, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)

/** «4:54» and its «ص/م» (AM/PM in other languages; nothing in 24-hour mode). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeText(ms: Long, zone: ZoneId, size: TextUnit, suffixSize: TextUnit, color: Color, gap: Dp = 6.dp, wrap: Boolean = false) {
    LocalConfiguration.current // recompose when the language changes
    val (number, suffix) = WearText.time(LocalContext.current, ms, zone)
    // [wrap]: in a narrow box (the grid's tiles at a large font size) «ص/م» goes under the number
    // instead of being cut.
    if (wrap && suffix != null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally), itemVerticalAlignment = Alignment.CenterVertically) {
            BasicText(number, style = style(size, color))
            BasicText(suffix, style = style(suffixSize, color))
        }
        return
    }
    // In a right-to-left language the number is first (on the right) and «ص» after it, on its left.
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(number, style = style(size, color))
        if (suffix != null) {
            Spacer(Modifier.width(gap))
            BasicText(suffix, style = style(suffixSize, color))
        }
    }
}

/** An eight-point star (two squares, one turned 45°) centred at [c] with corner radius [r]. */
fun starPath(c: Offset, r: Float): Path = Path().apply {
    val inner = r * 0.7654f // where the two squares' edges cross
    for (i in 0 until 16) {
        val a = Math.toRadians(-90.0 + i * 22.5)
        val rr = if (i % 2 == 0) r else inner
        val x = c.x + (rr * cos(a)).toFloat()
        val y = c.y + (rr * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** The faint zellige lattice behind every screen. */
fun DrawScope.lattice() {
    val step = size.minDimension / 6f
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) {
            drawPath(starPath(Offset(x, y), step * 0.42f), WearColors.lattice, style = Stroke(1.dp.toPx()))
            x += step
        }
        y += step
    }
}

/** A small gold line icon for each prayer (dawn, sunrise, noon, afternoon, sunset, night). */
@Composable
fun PrayerIcon(index: Int, modifier: Modifier, color: Color = WearColors.gold) {
    Canvas(modifier) {
        val s = size.minDimension
        val w = 1.8.dp.toPx()
        val st = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val cx = size.width / 2
        fun ray(c: Offset, angleDeg: Double, from: Float, to: Float) {
            val a = Math.toRadians(angleDeg)
            drawLine(color, Offset(c.x + from * cos(a).toFloat(), c.y + from * sin(a).toFloat()),
                Offset(c.x + to * cos(a).toFloat(), c.y + to * sin(a).toFloat()), w, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        fun horizonSun(rays: Boolean) {
            val hy = s * 0.68f
            val c = Offset(cx, hy)
            drawLine(color, Offset(s * 0.08f, hy), Offset(s * 0.92f, hy), w, androidx.compose.ui.graphics.StrokeCap.Round)
            drawArc(color, 180f, 180f, false, Offset(cx - s * 0.2f, hy - s * 0.2f), androidx.compose.ui.geometry.Size(s * 0.4f, s * 0.4f), style = st)
            if (rays) for (k in 0..4) ray(c, 180.0 + 22.5 + k * 33.75, s * 0.28f, s * 0.38f)
        }
        fun arrow(up: Boolean) {
            val top = s * 0.1f
            val bottom = s * 0.36f
            drawLine(color, Offset(cx, top), Offset(cx, bottom), w, androidx.compose.ui.graphics.StrokeCap.Round)
            val tip = if (up) top else bottom
            val dir = if (up) 1 else -1
            drawLine(color, Offset(cx, tip), Offset(cx - s * 0.08f, tip + dir * s * 0.08f), w, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(color, Offset(cx, tip), Offset(cx + s * 0.08f, tip + dir * s * 0.08f), w, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        when (index) {
            0 -> { horizonSun(rays = false); arrow(up = true) }
            1 -> horizonSun(rays = true)
            2, 3 -> {
                val c = if (index == 2) Offset(cx, s / 2) else Offset(cx, s * 0.44f)
                val r = if (index == 2) s * 0.2f else s * 0.16f
                drawCircle(color, r, c, style = st)
                val n = if (index == 2) 8 else 6
                for (k in 0 until n) ray(c, -90.0 + k * 360.0 / n, r + s * 0.1f, r + s * if (index == 2) 0.24f else 0.17f)
                if (index == 3) drawLine(color, Offset(s * 0.12f, s * 0.86f), Offset(s * 0.88f, s * 0.86f), w, androidx.compose.ui.graphics.StrokeCap.Round)
            }
            4 -> { horizonSun(rays = false); arrow(up = false) }
            else -> {
                // A crescent and a small star.
                val moon = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(s * 0.45f, s * 0.55f), s * 0.34f)) }
                val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(s * 0.6f, s * 0.45f), s * 0.3f)) }
                val crescent = Path().apply { op(moon, cut, androidx.compose.ui.graphics.PathOperation.Difference) }
                drawPath(crescent, color, style = st)
                drawPath(starPath(Offset(s * 0.74f, s * 0.28f), s * 0.1f), color, style = st)
            }
        }
    }
}
