package com.adhan.widget.wear

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.activity.compose.BackHandler
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The pages besides the times, opened from their own screen or from the watch face. */
enum class Tool(val title: Int, val icon: Int) {
    TASBIH(R.string.tasbih, R.drawable.ic_beads),
    QIBLA(R.string.qibla, R.drawable.ic_qibla),
    ADHKAR(R.string.adhkar, R.drawable.ic_sunrise),
}

/** The phone's font for dhikr. */
internal val AMIRI = FontFamily(Font(R.font.amiri_regular))

@Composable
fun ToolsScreen(scroll: ScrollState, onOpen: (Tool) -> Unit) = SettingsPage(stringResource(R.string.tools), scroll) { s ->
    for (tool in Tool.entries) {
        Row(
            Modifier.width(s * 0.8f).heightIn(min = 52.dp).background(WearColors.tile, ROW).clickable(role = Role.Button) { onOpen(tool) }
                .padding(horizontal = s * 0.05f, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(tool.icon, 24.dp, WearColors.gold)
            Spacer(Modifier.width(s * 0.04f))
            BasicText(stringResource(tool.title), style = style((s * 0.066f).sp(), bold = false).copy(textAlign = TextAlign.Start))
        }
    }
}

@Composable
internal fun Glyph(icon: Int, size: Dp, color: Color) =
    Image(painterResource(icon), null, Modifier.size(size), colorFilter = ColorFilter.tint(color))

@Composable
fun ToolScreen(tool: Tool) = when (tool) {
    Tool.TASBIH -> TasbihScreen()
    Tool.QIBLA -> QiblaScreen()
    Tool.ADHKAR -> AdhkarScreen()
}

/** The screen stays on for two minutes after the last [touch]: time to read, without draining a watch left open. */
@Composable
internal fun KeepOn(touch: Any?) {
    val view = LocalView.current
    LaunchedEffect(touch) { view.keepScreenOn = true; delay(120_000); view.keepScreenOn = false }
    DisposableEffect(Unit) { onDispose { view.keepScreenOn = false } }
}

/** A light tick for one count, a firm double one when the round or dhikr is complete. */
internal fun tick(ctx: Context, done: Boolean) {
    ctx.getSystemService(Vibrator::class.java)?.vibrate(
        VibrationEffect.createPredefined(if (done) VibrationEffect.EFFECT_DOUBLE_CLICK else VibrationEffect.EFFECT_CLICK),
    )
}

/**
 * Forward (clockwise) turns of the crown or bezel as single steps: one for a bezel's click, or as much of a smooth
 * crown. Turning back makes no step; it only undoes a step not yet complete.
 */
@Composable
internal fun Modifier.crownSteps(focus: FocusRequester, onStep: () -> Unit): Modifier {
    val step = with(LocalDensity.current) { 60.dp.toPx() }
    var turned by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    return onRotaryScrollEvent { e ->
        // Positive is clockwise, as when the crown scrolls a page forward.
        turned = (turned + e.verticalScrollPixels).coerceAtLeast(0f)
        if (turned >= step) { turned = 0f; onStep() }
        true
    }.focusRequester(focus).focusable()
}

/** The tasbih's phrase, target and count, kept between visits (the same choices as the phone's). */
private object Tasbih {
    val PHRASES = listOf("سبحان الله", "الحمد لله", "الله أكبر", "لا إله إلا الله", "أستغفر الله", "اللهم صلِّ على محمد")
    val TARGETS = listOf(33, 100, 0)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("tasbih", Context.MODE_PRIVATE)
    fun phrase(ctx: Context) = sp(ctx).getInt("phrase", 0).coerceIn(0, PHRASES.lastIndex)
    fun target(ctx: Context) = sp(ctx).getInt("target", 33)
    fun count(ctx: Context) = sp(ctx).getInt("count", 0)
    fun count(ctx: Context, n: Int) = sp(ctx).edit().putInt("count", n).apply()
    /** Another phrase or target starts from nothing. */
    fun choose(ctx: Context, phrase: Int, target: Int) = sp(ctx).edit().putInt("phrase", phrase).putInt("target", target).putInt("count", 0).apply()
}

/** A ring of beads round an octagon, as on the phone: a tap anywhere, or the crown, counts one. */
@Composable
private fun TasbihScreen() {
    val ctx = LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    if (choosing) {
        BackHandler { choosing = false }
        BasicSwipeToDismissBox(onDismissed = { choosing = false }) { isBackground -> if (!isBackground) TasbihChoices { choosing = false } }
        return
    }
    var count by remember { mutableIntStateOf(Tasbih.count(ctx)) }
    val target = Tasbih.target(ctx)
    val phrase = Tasbih.PHRASES[Tasbih.phrase(ctx)]
    KeepOn(count)
    fun add() {
        count++
        Tasbih.count(ctx, count)
        tick(ctx, target > 0 && count % target == 0)
    }
    val shown = WearText.digits(ctx, "${if (target > 0) count % target else count}")
    val under = if (target > 0) stringResource(R.string.rounds_fmt, WearText.digits(ctx, "${count / target}"))
        else stringResource(R.string.total_fmt, shown)
    val hint = stringResource(R.string.tap_tasbih)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(
        Modifier.fillMaxSize().background(WearColors.bg).crownSteps(remember { FocusRequester() }, ::add)
            .clickable(remember { MutableInteractionSource() }, indication = null) { add() }
            .semantics { contentDescription = hint; stateDescription = "$phrase، $shown، $under" },
    ) {
        val s = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) { beads(if (target > 0) target else 33, count % (if (target > 0) target else 33), rtl) }
        Column(
            Modifier.align(Alignment.Center).offset(y = -s * 0.05f).clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(phrase, style = style((s * 0.075f).sp(), bold = false, family = AMIRI), modifier = Modifier.widthIn(max = s * 0.56f))
            BasicText(shown, style = style((s * 0.17f).sp()))
            BasicText(under, style = style((s * 0.05f).sp(), WearColors.text.copy(alpha = 0.7f), bold = false))
        }
        val change = stringResource(R.string.settings)
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = s * 0.1f).size(48.dp).clickable(role = Role.Button) { choosing = true }
                .semantics { contentDescription = change },
            contentAlignment = Alignment.Center,
        ) { Glyph(R.drawable.ic_tune, 20.dp, WearColors.gold) }
    }
}

/** The beads counted in gold, the last one teal, and the long bead at the top where the round starts; the octagon inside. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.beads(beads: Int, done: Int, rtl: Boolean) {
    val c = Offset(size.width / 2, size.height / 2)
    val most = size.minDimension * 0.026f
    val ring = size.minDimension / 2 - most * 2f
    // The long bead takes the room of two.
    val step = (2 * PI / (beads + 2)).toFloat()
    val r = min(most, ring * step * 0.4f)
    for (i in 0 until beads) {
        val turn = step * (i + 1.5f) * if (rtl) -1 else 1
        val at = Offset(c.x + ring * sin(turn), c.y - ring * cos(turn))
        when {
            i == done - 1 -> drawCircle(WearColors.teal, r * 1.2f, at)
            i < done -> drawCircle(WearColors.gold, r, at)
            else -> drawCircle(WearColors.text.copy(alpha = 0.35f), r - 0.5.dp.toPx(), at, style = Stroke(1.dp.toPx()))
        }
    }
    val h = most * 1.5f
    val w = min(most * 0.75f, ring * step * 0.7f)
    drawPath(Path().apply {
        moveTo(c.x, c.y - ring - h)
        lineTo(c.x + w, c.y - ring - h * 0.45f); lineTo(c.x + w, c.y - ring + h * 0.45f); lineTo(c.x, c.y - ring + h)
        lineTo(c.x - w, c.y - ring + h * 0.45f); lineTo(c.x - w, c.y - ring - h * 0.45f)
        close()
    }, WearColors.gold)
    val inside = ring - most * 2.6f
    drawPath(Path().apply {
        for (k in 0 until 8) {
            val a = PI / 8 + k * PI / 4
            val x = c.x + inside * sin(a).toFloat()
            val y = c.y - inside * cos(a).toFloat()
            if (k == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }, WearColors.gold, style = Stroke(1.5.dp.toPx()))
}

@Composable
private fun TasbihChoices(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val phrase = Tasbih.phrase(ctx)
    val target = Tasbih.target(ctx)
    SettingsPage(stringResource(R.string.tasbih), scroll, Modifier.rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus)) { s ->
        ActionRow(s, stringResource(R.string.restart_count)) { Tasbih.count(ctx, 0); onDone() }
        Heading(s, R.string.count_target)
        for (t in Tasbih.TARGETS) {
            OptionRow(s, if (t == 0) stringResource(R.string.no_limit) else WearText.digits(ctx, "$t"), t == target) {
                if (t != target) Tasbih.choose(ctx, phrase, t)
                onDone()
            }
        }
        Heading(s, R.string.dhikr)
        Tasbih.PHRASES.forEachIndexed { i, name ->
            OptionRow(s, name, i == phrase) {
                if (i != phrase) Tasbih.choose(ctx, i, target)
                onDone()
            }
        }
    }
}
