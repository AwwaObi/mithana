package com.adhan.widget.wear

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.adhan.widget.CalcMethod
import com.adhan.widget.WatchPlan
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.delay

/** A setting with a list of its own ([ChoiceScreen]). */
enum class Choice(val title: Int) {
    REMINDER(R.string.before_adhan), STRENGTH(R.string.vibration), FIRST(R.string.first_screen),
    METHOD(R.string.calc_method), MINUTES(R.string.adjust_times)
}

/** Minutes offered before the adhan; null = as on the phone, 0 = none. */
private val REMINDERS = listOf(null, 0, 5, 10, 15, 20, 30)
private val STRENGTHS = listOf(R.string.light, R.string.regular, R.string.strong)
private val SCREENS = listOf(R.string.star, R.string.list, R.string.grid)

/** The watch's own settings, under the three screens of times. [version] changes when the phone's arrive. */
@Composable
fun SettingsScreen(scroll: ScrollState, note: Note?, version: Int, onChoose: (Choice) -> Unit) {
    val ctx = LocalContext.current
    var changed by remember { mutableIntStateOf(0) }
    SettingsPage(stringResource(R.string.settings), scroll) { s ->
        // Read again after a change here or on the phone.
        @Suppress("UNUSED_EXPRESSION") run { changed; version }
        fun save(set: () -> Unit) { set(); changed++; WearAlerts.refreshAll(ctx) }

        if (note != null) NoteRow(s, note)
        when {
            !WearSettings.hasPlace(ctx) -> Unit
            WearSettings.muted(ctx) -> NoteRow(s, Note(stringResource(R.string.phone_only), null))
            else -> {
                Heading(s, R.string.alerts)
                val before = WearSettings.reminderChoice(ctx)
                ValueRow(s, stringResource(Choice.REMINDER.title), reminderLabel(before)) { onChoose(Choice.REMINDER) }
                SwitchRow(s, stringResource(R.string.iqama), WearSettings.iqamaOn(ctx)) { save { WearSettings.setIqama(ctx, it) } }
                for (k in WatchPlan.NUDGES) {
                    SwitchRow(s, WearText.nudgeName(ctx, k), WearSettings.nudge(ctx, k)) { save { WearSettings.setNudge(ctx, k, it) } }
                }
                if (WearSettings.hasOwnChoices(ctx)) {
                    ActionRow(s, stringResource(R.string.follow_phone)) { save { WearSettings.followPhone(ctx) } }
                }
                Spacer(Modifier.height(s * 0.04f))
                ValueRow(s, stringResource(Choice.STRENGTH.title), stringResource(STRENGTHS[WearSettings.strength(ctx)])) { onChoose(Choice.STRENGTH) }
                if (WearAlerts.canAlert(ctx)) ActionRow(s, stringResource(R.string.test_alert)) { WearAlerts.test(ctx) }
            }
        }
        if (WearSettings.canSetTimes(ctx)) {
            Heading(s, R.string.times_short)
            val place = WearSettings.place(ctx)
            ValueRow(s, stringResource(Choice.METHOD.title), methodLabel(place.method)) { onChoose(Choice.METHOD) }
            val moved = place.adjust.count { it != 0 }
            ValueRow(s, stringResource(Choice.MINUTES.title), if (moved == 0) stringResource(R.string.no_adjust) else movedLabel(place.adjust)) {
                onChoose(Choice.MINUTES)
            }
        }
        Spacer(Modifier.height(s * 0.04f))
        ValueRow(s, stringResource(Choice.FIRST.title), stringResource(SCREENS[WearSettings.firstScreen(ctx)])) { onChoose(Choice.FIRST) }
    }
}

/** The values of one setting; choosing one closes the list. */
@Composable
fun ChoiceScreen(choice: Choice, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    SettingsPage(stringResource(choice.title), scroll, Modifier.rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus)) { s ->
        when (choice) {
            Choice.REMINDER -> for (m in REMINDERS) {
                OptionRow(s, reminderLabel(m), m == WearSettings.reminderChoice(ctx)) {
                    WearSettings.setReminder(ctx, m)
                    WearAlerts.refreshAll(ctx)
                    onDone()
                }
            }
            Choice.STRENGTH -> STRENGTHS.forEachIndexed { i, name ->
                OptionRow(s, stringResource(name), i == WearSettings.strength(ctx)) {
                    WearSettings.setStrength(ctx, i)
                    WearAlerts.feel(ctx)
                    WearAlerts.reportReady(ctx)  // the new strength's channel may be on where the last one's was off
                    onDone()
                }
            }
            Choice.FIRST -> SCREENS.forEachIndexed { i, name ->
                OptionRow(s, stringResource(name), i == WearSettings.firstScreen(ctx)) {
                    WearSettings.setFirstScreen(ctx, i)
                    onDone()
                }
            }
            Choice.METHOD -> for (m in listOf(null) + CalcMethod.entries) {
                OptionRow(s, methodLabel(m), m == WearSettings.place(ctx).method) {
                    WearSettings.setMethod(ctx, m)
                    timesSet(ctx)
                    onDone()
                }
            }
            Choice.MINUTES -> MinutesRows(s)
        }
    }
}

/** The new times take effect here, and go to the phone. */
private fun timesSet(ctx: Context) {
    WearAlerts.refreshAll(ctx)
    Sync.sendTimes(ctx)
}

/** Each of the six times with − and + of a minute, showing the time it makes today. */
@Composable
private fun MinutesRows(s: Dp) {
    val ctx = LocalContext.current
    var changed by remember { mutableIntStateOf(0) }
    val set = remember { intArrayOf(0) }  // the last [changed] that took effect
    fun settle() { if (set[0] != changed) { set[0] = changed; timesSet(ctx.applicationContext) } }
    // Once after a run of taps, not at each; and at once on leaving.
    LaunchedEffect(changed) { delay(1_500); settle() }
    DisposableEffect(Unit) { onDispose { settle() } }

    val place = remember(changed) { WearSettings.place(ctx) }
    val today = remember { LocalDate.now(place.zone) }
    val times = remember(changed) { DayTimes.compute(today, place) }
    fun put(i: Int, by: Int) {
        val now = WearSettings.place(ctx)
        val minutes = MutableList(6) { now.adjust.getOrElse(it) { 0 } }
        val v = (minutes[i] + by).coerceIn(DayTimes.minutesRange(today, i, now))
        if (v == minutes[i]) return
        minutes[i] = v
        WearSettings.setMinutes(ctx, minutes)
        changed++
    }
    for (i in times.indices) {
        val name = stringResource(PRAYER_NAMES[i])
        val moved = place.adjust.getOrElse(i) { 0 }
        Row(
            Modifier.width(s * 0.86f).heightIn(min = 52.dp).background(WearColors.tile, ROW),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepButton(s, "−", stringResource(R.string.earlier_fmt, name)) { put(i, -1) }
            Column(
                Modifier.weight(1f).padding(vertical = 4.dp).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(name, style = style((s * 0.062f).sp(), bold = false))
                BasicText(WearText.timeLine(ctx, times[i], place.zone), style = style((s * 0.055f).sp(), if (moved == 0) WearColors.text else WearColors.gold, bold = false))
                if (moved != 0) BasicText(movedText(moved), style = style((s * 0.05f).sp(), WearColors.gold, bold = false))
            }
            StepButton(s, "+", stringResource(R.string.later_fmt, name)) { put(i, 1) }
        }
    }
    if (place.adjust.any { it != 0 }) {
        ActionRow(s, stringResource(R.string.remove_adjust)) { WearSettings.setMinutes(ctx, List(6) { 0 }); changed++ }
    }
}

@Composable
private fun StepButton(s: Dp, sign: String, description: String, onTap: () -> Unit) = Box(
    Modifier.size(48.dp, 52.dp).clickable(role = Role.Button, onClick = onTap).semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
) { BasicText(sign, style = style((s * 0.1f).sp(), WearColors.gold), modifier = Modifier.clearAndSetSemantics {}) }

/** «+3», «−2», its sign kept before the number in Arabic too. */
@Composable
private fun movedText(minutes: Int): String {
    val sign = if (minutes > 0) "+" else "−"
    return "\u2066" + sign + WearText.digits(LocalContext.current, abs(minutes).toString()) + "\u2069"
}

/** The times that are moved: «الفجر +3، العشاء −2». */
@Composable
private fun movedLabel(adjust: List<Int>): String {
    val parts = ArrayList<String>()
    for (i in adjust.indices) if (adjust[i] != 0 && i < PRAYER_NAMES.size) parts += stringResource(PRAYER_NAMES[i]) + " " + movedText(adjust[i])
    return parts.joinToString(" · ")
}

/** A method's name; automatic says which one that is here. */
@Composable
private fun methodLabel(m: CalcMethod?): String {
    if (m != null) return stringResource(methodName(m))
    return stringResource(R.string.automatic) + " · " + stringResource(methodName(CalcMethod.forZone(WearSettings.place(LocalContext.current).zone.id)))
}

private fun methodName(m: CalcMethod) = when (m) {
    CalcMethod.UMM_AL_QURA -> R.string.method_umm_al_qura
    CalcMethod.MWL -> R.string.method_mwl
    CalcMethod.EGYPT -> R.string.method_egypt
    CalcMethod.KARACHI -> R.string.method_karachi
    CalcMethod.ISNA -> R.string.method_isna
    CalcMethod.GULF -> R.string.method_gulf
    CalcMethod.KUWAIT -> R.string.method_kuwait
    CalcMethod.QATAR -> R.string.method_qatar
    CalcMethod.SINGAPORE -> R.string.method_singapore
    CalcMethod.MOROCCO -> R.string.method_morocco
    CalcMethod.FRANCE -> R.string.method_france
    CalcMethod.RUSSIA -> R.string.method_russia
}

@Composable
private fun reminderLabel(minutes: Int?): String = when (minutes) {
    null -> stringResource(R.string.as_phone)
    0 -> stringResource(R.string.none)
    else -> WearText.minutes(LocalContext.current, minutes)
}

/** A title and rows that scroll; [content] gets the screen's size, which the rows take their share of. */
@Composable
internal fun SettingsPage(title: String, scroll: ScrollState, modifier: Modifier = Modifier, content: @Composable (Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) { lattice() }
        Column(
            // The last row can come up to the middle, clear of the round edge.
            modifier.fillMaxSize().verticalScroll(scroll).padding(top = s * 0.1f, bottom = s * 0.26f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(s * 0.02f),
        ) {
            BasicText(
                title, style = style((s * 0.08f).sp(), family = WearFonts.kufi, bold = false),
                modifier = Modifier.width(s * 0.6f).padding(bottom = s * 0.02f).semantics { heading() },
            )
            content(s)
        }
        ScrollBar(scroll)
    }
}

@Composable
internal fun Heading(s: Dp, text: Int) = BasicText(
    stringResource(text), style = style((s * 0.055f).sp(), WearColors.text.copy(alpha = 0.7f), bold = false),
    modifier = Modifier.width(s * 0.7f).padding(top = s * 0.03f).semantics { heading() },
)

internal val ROW = CutCornerShape(5.dp)

@Composable
private fun RowBox(s: Dp, modifier: Modifier, content: @Composable () -> Unit) = Row(
    Modifier.width(s * 0.8f).heightIn(min = 48.dp).background(WearColors.tile, ROW).then(modifier)
        .padding(horizontal = s * 0.05f, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
) { content() }

private val START = TextAlign.Start

@Composable
private fun SwitchRow(s: Dp, name: String, on: Boolean, onChange: (Boolean) -> Unit) =
    RowBox(s, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
        BasicText(name, style = style((s * 0.062f).sp(), bold = false).copy(textAlign = START), modifier = Modifier.width(s * 0.54f))
        // A cut-corner switch: gold with its thumb at the end when on.
        val shape = CutCornerShape(3.dp)
        Box(
            Modifier.size(30.dp, 18.dp)
                .then(if (on) Modifier.background(WearColors.gold, shape) else Modifier.border(1.5.dp, WearColors.text.copy(alpha = 0.6f), shape)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.offset(x = if (on) 15.dp else 4.dp).size(if (on) 12.dp else 10.dp)
                    .background(if (on) WearColors.bg else WearColors.text.copy(alpha = 0.6f), CutCornerShape(2.dp)),
            )
        }
    }

@Composable
private fun ValueRow(s: Dp, name: String, value: String, onTap: () -> Unit) = RowBox(s, Modifier.clickable(role = Role.Button, onClick = onTap)) {
    Column {
        BasicText(name, style = style((s * 0.062f).sp(), bold = false).copy(textAlign = START))
        BasicText(value, style = style((s * 0.055f).sp(), WearColors.gold, bold = false).copy(textAlign = START))
    }
}

@Composable
internal fun OptionRow(s: Dp, name: String, chosen: Boolean, onTap: () -> Unit) =
    RowBox(s, Modifier.then(if (chosen) Modifier.border(1.5.dp, WearColors.gold, ROW) else Modifier).selectable(chosen, role = Role.RadioButton, onClick = onTap)) {
        BasicText(name, style = style((s * 0.062f).sp(), if (chosen) WearColors.gold else WearColors.text, bold = chosen).copy(textAlign = START))
    }

@Composable
internal fun ActionRow(s: Dp, name: String, onTap: () -> Unit) = Box(
    Modifier.width(s * 0.8f).heightIn(min = 48.dp).border(1.dp, WearColors.gold, ROW).clickable(role = Role.Button, onClick = onTap)
        .padding(horizontal = s * 0.05f, vertical = 6.dp),
    contentAlignment = Alignment.Center,
) { BasicText(name, style = style((s * 0.062f).sp(), WearColors.gold, bold = false)) }

@Composable
private fun NoteRow(s: Dp, note: Note) = Box(
    Modifier.width(s * 0.72f).heightIn(min = if (note.onTap != null) 48.dp else 0.dp)
        .then(if (note.onTap != null) Modifier.clickable(role = Role.Button) { note.onTap.invoke() } else Modifier),
    contentAlignment = Alignment.Center,
) { BasicText(note.text, style = style((s * 0.055f).sp(), if (note.onTap != null) WearColors.gold else WearColors.text.copy(alpha = 0.7f), bold = false)) }
