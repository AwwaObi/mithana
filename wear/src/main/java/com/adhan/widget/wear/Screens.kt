package com.adhan.widget.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState

/** Earlier prayers of the day fade, as on the phone. */
private const val PAST_ALPHA = 0.45f

@Composable
private fun Dp.sp(): TextUnit = with(LocalDensity.current) { this@sp.toSp() }

/** One prayer at a time inside the eight-point star; swipe sideways for the others. */
@Composable
fun StarScreen(day: DayTimes, note: Note?) {
    val ctx = LocalContext.current
    val pager = rememberPagerState(initialPage = day.next, pageCount = { 6 })
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) {
            lattice()
            drawPath(starPath(Offset(size.width / 2, size.height / 2), size.minDimension * 0.47f), WearColors.gold, style = Stroke(2.dp.toPx()))
        }
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { i ->
            val now = i == day.next
            Column(
                Modifier.fillMaxSize().alpha(if (day.past(i)) PAST_ALPHA else 1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PrayerIcon(i, Modifier.size(s * 0.17f))
                Spacer(Modifier.height(s * 0.04f))
                BasicText(WearText.name(ctx, i, day.date), style = style((s * 0.1f).sp(), if (now) WearColors.teal else WearColors.text))
                TimeText(day.times[i], day.zone, (s * 0.15f).sp(), (s * 0.1f).sp(), if (now) WearColors.teal else WearColors.text)
                Spacer(Modifier.height(s * 0.1f))
            }
        }
        // Page marks: small cut-corner squares; the shown one gold, the next prayer teal.
        Row(
            Modifier.align(Alignment.Center).offset(y = s * 0.24f),
            horizontalArrangement = Arrangement.spacedBy(s * 0.025f),
        ) {
            for (i in 0 until 6) {
                val shown = i == pager.currentPage
                val color = if (i == day.next && !shown) WearColors.teal else WearColors.gold
                val shape = CutCornerShape(1.dp)
                Box(
                    Modifier.size(s * 0.04f)
                        .then(if (shown || i == day.next) Modifier.background(color, shape) else Modifier)
                        .border(1.dp, if (shown && i == day.next) WearColors.teal else color, shape),
                )
            }
        }
        if (note != null) {
            BasicText(
                note.text,
                // Gold only when it is something to tap (the design system keeps gold for actions).
                style = style((s * 0.045f).sp(), if (note.onTap != null) WearColors.gold else WearColors.text.copy(alpha = 0.7f), bold = false),
                modifier = Modifier.align(Alignment.Center).offset(y = s * 0.33f).width(s * 0.5f)
                    .then(if (note.onTap != null) Modifier.clickable { note.onTap.invoke() } else Modifier),
            )
        }
    }
}

/** Today's six times as a list under an arch. */
@Composable
fun ListScreen(day: DayTimes) {
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) {
            lattice()
            val w = size.width
            val h = size.height
            val gold = WearColors.gold
            val line = Stroke(2.dp.toPx())
            val top = Offset(w / 2, h * 0.095f)
            val starR = w * 0.045f
            // The arch: straight sides from the bottom edge, a small shoulder, then up to the star.
            val arch = Path().apply {
                for (side in listOf(-1f, 1f)) {
                    val x0 = w / 2 + side * w * 0.415f
                    val x1 = w / 2 + side * w * 0.385f
                    moveTo(x0, h)
                    lineTo(x0, h * 0.44f)
                    quadraticTo(x0, h * 0.40f, x1, h * 0.39f)
                    cubicTo(x1, h * 0.22f, w / 2 + side * w * 0.2f, h * 0.12f, top.x + side * starR * 0.9f, top.y + starR * 0.5f)
                }
            }
            drawPath(arch, gold, style = line)
            drawPath(starPath(top, starR), WearColors.bg)
            drawPath(starPath(top, starR), gold, style = line)
        }
        Column(
            Modifier.fillMaxSize().padding(top = s * 0.155f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val ctx = LocalContext.current
            BasicText(stringResource(R.string.times_short), style = style((s * 0.085f).sp(), family = WearFonts.kufi, bold = false))
            Spacer(Modifier.height(s * 0.01f))
            for (i in 0 until 6) {
                val now = i == day.next
                val color = if (now) WearColors.teal else WearColors.text
                Row(
                    Modifier.width(s * 0.62f).height(s * 0.088f).alpha(if (day.past(i)) PAST_ALPHA else 1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(WearText.name(ctx, i, day.date), style = style((s * 0.064f).sp(), color))
                    TimeText(day.times[i], day.zone, (s * 0.068f).sp(), (s * 0.05f).sp(), color, gap = 4.dp)
                }
                if (i < 5) Box(Modifier.width(s * 0.64f).height(1.dp).background(WearColors.gold.copy(alpha = 0.7f)))
            }
        }
    }
}

/** Six equal cut-corner tiles, two per row (Fajr and Sunrise first, at the reading start). */
@Composable
fun GridScreen(day: DayTimes) {
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) { lattice() }
        Column(
            Modifier.fillMaxSize().padding(top = s * 0.1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(stringResource(R.string.times_title), style = style((s * 0.08f).sp(), family = WearFonts.kufi, bold = false))
            Spacer(Modifier.height(s * 0.03f))
            for (row in 0 until 3) {
                Row(horizontalArrangement = Arrangement.spacedBy(s * 0.025f)) {
                    for (col in 0 until 2) {
                        val i = row * 2 + col
                        val now = i == day.next
                        val shape = CutCornerShape(5.dp)  // a card: the medium cut (halved 2026-11-29)
                        Column(
                            Modifier.width(s * 0.33f).height(s * 0.185f)
                                .alpha(if (day.past(i)) PAST_ALPHA else 1f)
                                .background(if (now) WearColors.teal.copy(alpha = 0.18f) else WearColors.tile, shape)
                                .then(if (now) Modifier.border(1.5.dp, WearColors.teal, shape) else Modifier),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            val color = if (now) WearColors.teal else WearColors.text
                            BasicText(WearText.name(LocalContext.current, i, day.date), style = style((s * 0.055f).sp(), color, bold = false))
                            TimeText(day.times[i], day.zone, (s * 0.07f).sp(), (s * 0.048f).sp(), color, gap = 3.dp)
                        }
                    }
                }
                if (row < 2) Spacer(Modifier.height(s * 0.025f))
            }
        }
    }
}
