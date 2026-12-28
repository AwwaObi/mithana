package com.adhan.widget.wear

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.adhan.widget.AdhkarReset
import com.adhan.widget.HafsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private class Dhikr(val text: String, val repeat: Int)

/** «أذكار الصباح والمساء», the phone's own texts, and what is left of each; they start over at Fajr and at Asr, as there. */
private object Adhkar {
    /** The section's place in adhkar.json, and in [AdhkarReset]. */
    private const val CHAPTER = 0

    fun read(ctx: Context): List<Dhikr> {
        val items = JSONObject(ctx.assets.open("adhkar.json").bufferedReader().readText())
            .getJSONArray("chapters").getJSONObject(CHAPTER).getJSONArray("items")
        return (0 until items.length()).map { items.getJSONObject(it) }.map { Dhikr(it.getString("text"), it.getInt("repeat")) }
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("adhkar", Context.MODE_PRIVATE)

    /** The last time to start over. */
    fun since(ctx: Context, now: Long = System.currentTimeMillis()): Long {
        val place = WearSettings.place(ctx)
        val today = java.time.Instant.ofEpochMilli(now).atZone(place.zone).toLocalDate()
        return AdhkarReset.since(CHAPTER, DayTimes.compute(today, place), DayTimes.compute(today.minusDays(1), place), now)
    }

    /** The counts are from before the time to start over. */
    fun stale(ctx: Context) = sp(ctx).getLong("at", 0L) < since(ctx)

    fun left(ctx: Context, items: List<Dhikr>): List<Int> {
        val saved = sp(ctx).getString("left", "")!!.split(',').mapNotNull { it.toIntOrNull() }
        if (saved.size != items.size || stale(ctx)) return items.map { it.repeat }
        return saved.mapIndexed { i, n -> n.coerceIn(0, items[i].repeat) }
    }

    fun save(ctx: Context, left: List<Int>) =
        sp(ctx).edit().putString("left", left.joinToString(",")).putLong("at", System.currentTimeMillis()).apply()
}

private val HAFS = FontFamily(Font(R.font.kfgqpc_hafs))

/** The Quran inside a dhikr in the mushaf's own font and in gold, as on the phone. */
private fun withVerses(text: String): AnnotatedString = buildAnnotatedString {
    var from = 0
    for (m in Regex("﴿[^﴾]*﴾").findAll(text)) {
        append(text.substring(from, m.range.first))
        withStyle(SpanStyle(fontFamily = HAFS, color = WearColors.gold)) { append(HafsText.convert(m.value)) }
        from = m.range.last + 1
    }
    append(text.substring(from))
}

/** One dhikr at a time: a tap on it counts, and the next one comes when it is done. */
@Composable
internal fun AdhkarScreen() {
    val ctx = LocalContext.current
    val items by produceState<List<Dhikr>?>(null) { value = withContext(Dispatchers.IO) { Adhkar.read(ctx) } }
    val all = items ?: return Box(Modifier.fillMaxSize().background(WearColors.bg))
    var left by remember { mutableStateOf(Adhkar.left(ctx, all)) }
    // The first not finished; past the last one, the end.
    fun unfinished() = left.indexOfFirst { it > 0 }.let { if (it < 0) all.size else it }
    var at by remember { mutableIntStateOf(unfinished()) }
    // Left open since before Fajr or Asr: on return it starts over, from the first.
    var since by remember { mutableLongStateOf(Adhkar.since(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val last = Adhkar.since(ctx)
        if (last != since) { since = last; left = Adhkar.left(ctx, all); at = unfinished() }
    }
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(at) { scroll.scrollTo(0); runCatching { focus.requestFocus() } }
    KeepOn(left to at)

    // Past the last one: back to one that was skipped, and the end only when none was.
    fun next() { at = if (at < all.lastIndex) at + 1 else unfinished() }

    fun count() {
        // Open across Fajr or Asr: it starts over first.
        val now = if (Adhkar.stale(ctx) && left.any { n -> n > 0 } && left != all.map { it.repeat }) all.map { it.repeat } else left
        if (now[at] == 0) return next()
        left = now.toMutableList().also { it[at]-- }
        Adhkar.save(ctx, left)
        val done = left[at] == 0
        tick(ctx, done)
        if (done) at = (at + 1 until all.size).firstOrNull { left[it] > 0 } ?: unfinished()
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        if (at >= all.size) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(s * 0.05f)) {
                BasicText(
                    stringResource(R.string.finished_fmt, stringResource(R.string.adhkar)),
                    style = style((s * 0.07f).sp(), bold = false), modifier = Modifier.widthIn(max = s * 0.74f),
                )
                ActionRow(s, stringResource(R.string.restart_count)) { left = all.map { it.repeat }; Adhkar.save(ctx, left); at = 0 }
            }
            return@BoxWithConstraints
        }
        val item = all[at]
        val bar = maxOf(s * 0.23f, 48.dp)
        Column(
            Modifier.fillMaxSize().padding(bottom = bar).rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus)
                .verticalScroll(scroll).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { count() }
                .heightIn(min = maxHeight - bar).padding(top = s * 0.07f, bottom = s * 0.06f),
            horizontalAlignment = Alignment.CenterHorizontally,
            // A short one in the middle, not up at the rim.
            verticalArrangement = Arrangement.Center,
        ) {
            BasicText(
                stringResource(R.string.of_fmt, WearText.digits(ctx, "${at + 1}"), WearText.digits(ctx, "${all.size}")),
                style = style((s * 0.055f).sp(), WearColors.text.copy(alpha = 0.7f), bold = false),
            )
            BasicText(
                remember(item) { withVerses(item.text) },
                style = style((s * 0.082f).sp(), bold = false, family = AMIRI).copy(textDirection = TextDirection.Rtl),
                modifier = Modifier.padding(top = s * 0.03f).widthIn(max = s * 0.78f),
            )
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Step("‹", stringResource(R.string.previous), at > 0) { at-- }
            val n = WearText.digits(ctx, "${left[at]}")
            Box(Modifier.size(s * 0.24f, bar).clickable(role = Role.Button) { count() }, contentAlignment = Alignment.Center) {
                BasicText(n, style = style((s * 0.12f).sp(), WearColors.gold))
            }
            Step("›", stringResource(R.string.next), true) { next() }
        }
        ScrollBar(scroll)
    }
}

/** To the dhikr before or after; the sign turns with the language's direction by itself. */
@Composable
private fun Step(sign: String, name: String, on: Boolean, onTap: () -> Unit) = Box(
    Modifier.size(48.dp).clickable(enabled = on, role = Role.Button, onClick = onTap).semantics { contentDescription = name },
    contentAlignment = Alignment.Center,
) { BasicText(sign, style = style(22.dp.sp(), WearColors.text.copy(alpha = if (on) 0.9f else 0.25f))) }
