package com.adhan.widget.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import android.view.MotionEvent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.GestureInclusion
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.ScrollIndicator
import kotlin.math.abs

/** Earlier prayers of the day fade, as on the phone. */
private const val PAST_ALPHA = 0.45f

/**
 * A share of the screen as a real sp size, so text grows with the watch's font size (WO-V1),
 * never under [min]: 12sp for what the user reads, 10sp for the rest (WO-V14).
 */
internal fun Dp.sp(min: Float = 12f): TextUnit = maxOf(value, min).sp

/** At least 48dp to touch, downwards into the empty tip under the text, which keeps its own height in the column. */
private fun Modifier.tallTouch() = layout { measurable, constraints ->
    val text = measurable.minIntrinsicHeight(constraints.maxWidth)
    val placed = measurable.measure(constraints.copy(minHeight = 48.dp.roundToPx().coerceAtMost(constraints.maxHeight)))
    layout(placed.width, text.coerceAtMost(placed.height)) { placed.place(0, 0) }
}

/** The scroll bar, only while there is more to scroll (WO-V8). */
@Composable
internal fun BoxScope.ScrollBar(state: ScrollState) {
    // canScroll…, not maxValue: maxValue is Int.MAX_VALUE until the first layout.
    if (state.canScrollForward || state.canScrollBackward) ScrollIndicator(state, Modifier.align(Alignment.CenterEnd))
}

/** One prayer at a time inside the eight-point star; swipe sideways for the others. [wait]: how long until the next one, under its time. */
@Composable
fun StarScreen(day: DayTimes, wait: String, note: Note?, onSwipeClose: () -> Unit) {
    val ctx = LocalContext.current
    val pager = rememberPagerState(initialPage = day.next, pageCount = { 6 })
    // Left open past a prayer: the screen moves on with it, unless another prayer is being looked at.
    var shownNext by remember { mutableIntStateOf(day.next) }
    LaunchedEffect(day.next) {
        val was = shownNext
        shownNext = day.next
        if (was != day.next && pager.currentPage == was) pager.animateScrollToPage(day.next)
    }
    // Bigger text leaves less room: the icon gives way so nothing reaches the round edge.
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    // A note needs room at the bottom, where the star narrows to its tip: the block moves up into
    // the top tip and tightens.
    val tight = note != null
    // Swipe-to-close (WO-V3) on this screen: a swipe right from the left edge on any page, and
    // left-to-right from anywhere on the first page (where a swipe right has no page to show).
    // The pager keeps these swipes, so they are watched here without being taken from it; the
    // screen follows the finger like the system's dismiss. Right-to-left a swipe right turns to the
    // next page, so there the edge is kept thin: a page swipe that starts near the rim stays one.
    // The edge is measured from the screen's own rim at the touch's height (round watches), and the
    // page "with nothing to show" on a swipe right is the first one left-to-right, the last one
    // right-to-left.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val round = LocalConfiguration.current.isScreenRound
    // Left-to-right: the Wear OS pager's own 15% edge (what reviewers and users expect; a back-page
    // swipe near the rim closes, as on every Wear pager). Right-to-left a swipe right is the way to
    // the next page, so the edge stays thin there; the page with nothing to show closes from anywhere.
    val edge = if (rtl) 0.065f else 0.15f
    val edgeOnly = remember(edge, round) { EdgeOnly(edge, round) }
    val slide = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val flingClose = with(LocalDensity.current) { 900.dp.toPx() }
    val closeGesture = Modifier.pointerInput(rtl, round) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (closing) return@awaitEachGesture
            val fromEdge = fromLeftRim(down.position, size.width.toFloat(), size.height.toFloat(), round) < size.width * edge
            val lastPage = if (rtl) pager.pageCount - 1 else 0
            if (!fromEdge && pager.currentPage != lastPage) return@awaitEachGesture
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            var dx = 0f
            var dy = 0f
            var lifted = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val c = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) {
                    // A real lift, not a cancel (another window, a palm): only that may close.
                    // Compose turns a cancel into a "release" too, but without ACTION_UP.
                    lifted = event.type == PointerEventType.Release &&
                        // (Its cancel comes with no MotionEvent at all, so null is not a lift.)
                        event.motionEvent?.actionMasked.let { it == MotionEvent.ACTION_UP || it == MotionEvent.ACTION_POINTER_UP }
                    break
                }
                velocity.addPosition(c.uptimeMillis, c.position)
                dx = c.position.x - down.position.x
                dy = c.position.y - down.position.y
                val follow = if (dx > 0 && abs(dy) < dx) dx else 0f
                scope.launch { slide.snapTo(follow) }
            }
            val sideways = dx > 0 && abs(dy) < dx / 2
            // Far enough, or a quick flick (as the system's dismiss).
            val far = dx > size.width * 0.3f
            val flick = dx > size.width * 0.15f && velocity.calculateVelocity().x > flingClose
            val close = lifted && sideways && (far || flick)
            if (close) closing = true
            scope.launch {
                if (close) {
                    // Closes even if this slide is cut short, but not when the screen itself goes away
                    // (the activity being recreated): then the scope is no longer active.
                    try { slide.animateTo(size.width.toFloat(), tween(150)) } catch (e: CancellationException) { if (!isActive) throw e }
                    onSwipeClose()
                } else {
                    slide.animateTo(0f)
                }
            }
        }
    }
    // The gesture sits outside the moving layer so the finger's position isn't moved with it.
    Box(Modifier.fillMaxSize().then(closeGesture)) {
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { translationX = slide.value }.background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)

        // The prayer's icon, name and time; the page marks and the note sit under it.
        @Composable
        fun Block(i: Int, shown: Boolean) {
            val now = i == day.next
            val color = if (now) WearColors.teal else WearColors.text
            Column(Modifier.alpha(if (shown) 1f else 0f).then(if (shown) Modifier else Modifier.clearAndSetSemantics {}), horizontalAlignment = Alignment.CenterHorizontally) {
                PrayerIcon(i, Modifier.size(s * (if (tight) 0.13f else 0.15f) / fontScale))
                Spacer(Modifier.height(s * (if (tight) 0.04f else 0.02f) / fontScale))
                // Held inside the star: a long name (fr, in, ms) wraps instead of reaching the edge.
                BasicText(WearText.name(ctx, i, day.date), style = style((s * 0.1f).sp(), color), modifier = Modifier.widthIn(max = s * 0.72f))
                TimeText(day.times[i], day.zone, (s * 0.15f).sp(), (s * 0.1f).sp(), color)
                // Its room is kept on the other pages, so the marks stay still; a note needs it more.
                if (!tight) Box(contentAlignment = Alignment.Center) {
                    val small = style((s * 0.06f).sp(), WearColors.text.copy(alpha = 0.8f), bold = false)
                    BasicText(" ", style = small, modifier = Modifier.clearAndSetSemantics {})
                    // One line, smaller if it must be: the marks under it have no room to move down.
                    if (now) BasicText(
                        wait, style = small, modifier = Modifier.widthIn(max = s * 0.62f), maxLines = 1,
                        autoSize = TextAutoSize.StepBased((9f / fontScale).sp, small.fontSize, 0.25.sp),
                    )
                }
            }
        }

        @Composable
        fun Marks(shown: Boolean) {
            // Page marks: small cut-corner squares; the shown one gold, the next prayer teal.
            Row(
                Modifier.padding(top = s * (if (tight) 0.035f else 0.05f)).alpha(if (shown) 1f else 0f)
                    .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
                horizontalArrangement = Arrangement.spacedBy(s * 0.025f),
            ) {
                for (i in 0 until 6) {
                    val current = i == pager.currentPage
                    val color = if (i == day.next && !current) WearColors.teal else WearColors.gold
                    val shape = CutCornerShape(1.dp)
                    Box(
                        Modifier.size(s * 0.04f)
                            .then(if (current || i == day.next) Modifier.background(color, shape) else Modifier)
                            .border(1.dp, if (current && i == day.next) WearColors.teal else color, shape),
                    )
                }
            }
        }

        @Composable
        fun NoteText(shown: Boolean) {
            if (note == null) return
            BasicText(
                note.text,
                // Gold only when it is something to tap (the design system keeps gold for actions).
                style = style((s * 0.045f).sp(), if (note.onTap != null) WearColors.gold else WearColors.text.copy(alpha = 0.7f), bold = false),
                // At most two lines: below that the star narrows to its tip (the texts are kept short).
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = s * 0.015f).width(s * 0.62f).alpha(if (shown) 1f else 0f)
                    .then(if (shown) Modifier else Modifier.clearAndSetSemantics {})
                    .then(if (shown && note.onTap != null) Modifier.tallTouch().clickable { note.onTap.invoke() } else Modifier),
            )
        }

        Canvas(Modifier.fillMaxSize()) {
            lattice()
            drawPath(starPath(Offset(size.width / 2, size.height / 2), size.minDimension * 0.47f), WearColors.gold, style = Stroke(2.dp.toPx()))
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            // A swipe from the left edge is left to the close gesture (StarScreen's outer box), not
            // turned into a page move (the default also let go of quick swipes mid-screen).
            gestureInclusion = edgeOnly,
        ) { i ->
            Column(
                Modifier.fillMaxSize().offset(y = if (tight) -s * 0.05f else 0.dp).alpha(if (day.past(i)) PAST_ALPHA else 1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Block(i, shown = true)
                Marks(shown = false)
                NoteText(shown = false)
            }
        }
        // The same column with only the marks and the note shown, so they always sit right under
        // the text whatever its size, and stay still while the pages move.
        Column(
            Modifier.fillMaxSize().offset(y = if (tight) -s * 0.05f else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Block(pager.currentPage, shown = false)
            Marks(shown = true)
            NoteText(shown = true)
        }
    }
    }
}

/** Today's six times as a list under an arch, headed by the Hijri date. */
@Composable
fun ListScreen(day: DayTimes, hijri: String, scroll: ScrollState) {
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        val screenH = maxHeight
        Canvas(Modifier.fillMaxSize()) { lattice() }
        // Scrolls only when a large font size makes the list taller than the screen.
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().heightIn(min = screenH)) {
                Canvas(Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    val top = Offset(w / 2, screenH.toPx() * 0.095f)
                    val gold = WearColors.gold
                    val line = Stroke(2.dp.toPx())
                    val starR = w * 0.045f
                    val sh = screenH.toPx()
                    // The arch: straight sides from the bottom edge, a small shoulder, then up to the star.
                    val arch = Path().apply {
                        for (side in listOf(-1f, 1f)) {
                            val x0 = w / 2 + side * w * 0.415f
                            val x1 = w / 2 + side * w * 0.385f
                            moveTo(x0, h)
                            lineTo(x0, sh * 0.44f)
                            quadraticTo(x0, sh * 0.40f, x1, sh * 0.39f)
                            cubicTo(x1, sh * 0.22f, w / 2 + side * w * 0.2f, sh * 0.12f, top.x + side * starR * 0.9f, top.y + starR * 0.5f)
                        }
                    }
                    drawPath(arch, gold, style = line)
                    drawPath(starPath(top, starR), WearColors.bg)
                    drawPath(starPath(top, starR), gold, style = line)
                }
                Column(
                    Modifier.fillMaxWidth().padding(top = s * 0.155f, bottom = s * 0.12f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val ctx = LocalContext.current
                    BasicText(hijri, style = style((s * 0.075f).sp(), family = WearFonts.kufi, bold = false), modifier = Modifier.width(s * 0.56f))
                    Spacer(Modifier.height(s * 0.01f))
                    for (i in 0 until 6) {
                        val now = i == day.next
                        val color = if (now) WearColors.teal else WearColors.text
                        Row(
                            Modifier.width(s * 0.64f).heightIn(min = s * 0.088f).alpha(if (day.past(i)) PAST_ALPHA else 1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText(WearText.name(ctx, i, day.date), style = style((s * 0.064f).sp(), color), modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(4.dp))
                            TimeText(day.times[i], day.zone, (s * 0.068f).sp(), (s * 0.05f).sp(), color, gap = 4.dp)
                        }
                        if (i < 5) Box(Modifier.width(s * 0.64f).height(1.dp).background(WearColors.gold.copy(alpha = 0.7f)))
                    }
                }
            }
        }
        ScrollBar(scroll)
    }
}

/** Six equal cut-corner tiles, two per row (Fajr and Sunrise first, at the reading start). */
@Composable
fun GridScreen(day: DayTimes, scroll: ScrollState) {
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) { lattice() }
        // Scrolls only when a large font size makes the tiles taller than the screen.
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(top = s * 0.1f, bottom = s * 0.1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Kept inside the round edge: a long title wraps instead of running off it.
            BasicText(stringResource(R.string.times_title), style = style((s * 0.08f).sp(), family = WearFonts.kufi, bold = false), modifier = Modifier.width(s * 0.76f))
            Spacer(Modifier.height(s * 0.03f))
            for (row in 0 until 3) {
                // Both tiles of a row take the taller one's height (one time may wrap its «ص/م»).
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(s * 0.025f)) {
                    for (col in 0 until 2) {
                        val i = row * 2 + col
                        val now = i == day.next
                        val shape = CutCornerShape(5.dp)  // a card: the medium cut (halved 2026-11-29)
                        Column(
                            Modifier.width(s * 0.33f).fillMaxHeight().heightIn(min = s * 0.185f)
                                .alpha(if (day.past(i)) PAST_ALPHA else 1f)
                                .background(if (now) WearColors.teal.copy(alpha = 0.18f) else WearColors.tile, shape)
                                .then(if (now) Modifier.border(1.5.dp, WearColors.teal, shape) else Modifier)
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            val color = if (now) WearColors.teal else WearColors.text
                            BasicText(WearText.name(LocalContext.current, i, day.date), style = style((s * 0.055f).sp(), color, bold = false))
                            TimeText(day.times[i], day.zone, (s * 0.07f).sp(), (s * 0.048f).sp(), color, gap = 3.dp, wrap = true)
                        }
                    }
                }
                if (row < 2) Spacer(Modifier.height(s * 0.025f))
            }
        }
        ScrollBar(scroll)
    }
}

/** The pager ignores a swipe only when it starts at the left edge (that one closes the app). */
private class EdgeOnly(private val fraction: Float, private val round: Boolean) : GestureInclusion {
    override fun ignoreGestureStart(offset: Offset, layoutCoordinates: LayoutCoordinates): Boolean {
        val w = layoutCoordinates.size.width.toFloat()
        return fromLeftRim(offset, w, layoutCoordinates.size.height.toFloat(), round) < w * fraction
    }
}

/**
 * How far [p] is from the screen's left rim. On a round screen: the distance to the rim along the
 * radius, and only on the left side (within about 50° of 9 o'clock); near the top and bottom the rim
 * isn't the left edge, so a touch there never counts.
 */
private fun fromLeftRim(p: Offset, w: Float, h: Float, round: Boolean): Float {
    if (!round) return p.x
    val r = minOf(w, h) / 2
    val dx = p.x - w / 2
    val dy = p.y - h / 2
    if (dx >= 0 || abs(dy) > -dx * 1.19f) return Float.MAX_VALUE // tan 50° ≈ 1.19
    return r - kotlin.math.sqrt(dx * dx + dy * dy)
}
