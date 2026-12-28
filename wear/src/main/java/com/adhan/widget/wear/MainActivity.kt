package com.adhan.widget.wear

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.VerticalPageIndicator
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    /** The permission was asked for by a tap on the note, not on opening the app. */
    private var askedByTap = false

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        WearAlerts.reportReady(this)
        // Refused before: the watch no longer asks, so the tap leads to its settings.
        if (!allowed && askedByTap && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) openNotificationSettings()
        askedByTap = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        Sync.pull(this)
        WearAlerts.refreshAll(this)
        // Asked whether or not alerts are on yet: the settings may arrive later, in the background.
        if (Build.VERSION.SDK_INT >= 33 && !WearAlerts.canNotify(this)) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        opened = savedInstanceState?.getInt(OPENED) ?: 0
        // After a new intent the first one is still what a recreated activity gets.
        tool = toolOf(if (savedInstanceState == null) intent.getStringExtra(TOOL) else savedInstanceState.getString(TOOL))
        setContent { key(opened) { WearApp(tool, ::openExactAlarmSettings, ::allowNotifications, onSwipeClose = ::closeAfterSwipe) } }
    }

    /** The page asked for by the last intent, and how many of them began the app's screens anew. */
    private var tool by mutableStateOf<Tool?>(null)
    private var opened by mutableIntStateOf(0)

    private fun toolOf(name: String?) = Tool.entries.firstOrNull { it.name == name }

    /**
     * Opened again while still there. From the watch face, the tile or an alert it shows what was asked for,
     * not the page left open; from the list of apps it goes on where it was, unless that was a shortcut's page.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val asked = toolOf(intent.getStringExtra(TOOL))
        if (asked == tool && intent.action == Intent.ACTION_MAIN) return
        tool = asked
        opened++
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(TOOL, tool?.name)
        outState.putInt(OPENED, opened)
    }

    /** Back from the watch's settings (exact alarms, notifications): the phone hears what changed. */
    override fun onResume() {
        super.onResume()
        WearAlerts.reportReady(this)
    }

    /** After a swipe-to-close the screen has already slid away: no second (window) exit animation. */
    private fun closeAfterSwipe() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            finish()
        } else {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }.onFailure { openAppSettings() }  // not every watch has that page
    }

    private fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !WearAlerts.canNotify(this)) {
            askedByTap = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    private fun openNotificationSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }.onFailure { openAppSettings() }
    }

    private fun openAppSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
    }

    companion object {
        private const val TOOL = "tool"
        private const val OPENED = "opened"

        /** Opens the app, straight on [tool] when given one (from the watch face or a reminder). */
        fun open(ctx: Context, tool: Tool? = null): PendingIntent {
            val intent = Intent(ctx, MainActivity::class.java)
            // A new start each time, so the page asked for shows whatever was open before.
            if (tool != null) intent.putExtra(TOOL, tool.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            return PendingIntent.getActivity(ctx, if (tool == null) 0 else 1 + tool.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}

/**
 * Three views of today's times, one under the other (swipe up or turn the crown), then the adhkar and
 * qibla, and the settings. [tool]: the page opened straight away; leaving it leaves the app.
 */
@Composable
fun WearApp(tool: Tool?, onAllowExact: () -> Unit, onAllowNotifications: () -> Unit, onSwipeClose: () -> Unit) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Settings synced while the app is open, or permission given in Settings: read them again.
    var version by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { version++; now = System.currentTimeMillis() }
    DisposableEffect(ctx) {
        val saved = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
        WearSettings.sp(ctx).registerOnSharedPreferenceChangeListener(saved)
        onDispose { WearSettings.sp(ctx).unregisterOnSharedPreferenceChangeListener(saved) }
    }
    // Move on at each minute so the next prayer and the faded ones stay right.
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
            version++
        }
    }
    val day = remember(now / 60_000, version) { DayTimes.at(now, WearSettings.place(ctx)) }
    // The iqama of the prayer just called comes before the next prayer.
    val wait = remember(now / 60_000, version) { DayTimes.spans(ctx, now, iqama = true).firstOrNull() }
    val left = wait?.let { WearText.left(ctx, it.at, now) } ?: ""
    val afterLeft = stringResource(R.string.after_fmt, left)
    // Whose iqama: the star shows the next prayer's name above it.
    val iqamaOf = stringResource(R.string.iqama_of, wait?.let { WearText.name(ctx, it.prayer, it.date) } ?: "")
    val waitText = if (wait?.iqama == true) "$iqamaOf · $left" else afterLeft
    // Read as Compose resources: they follow a language change from the phone at once
    // (a context's getString inside remember would keep the old language).
    val openPhone = stringResource(R.string.open_phone)
    val allowExact = stringResource(R.string.allow_exact)
    val allowNotifications = stringResource(R.string.allow_notifications)
    val note = remember(version, openPhone, allowExact, allowNotifications) {
        when {
            !WearSettings.hasPlace(ctx) -> Note(openPhone, null)
            WearSettings.anyAlert(ctx) && !WearAlerts.canAlert(ctx) -> Note(allowNotifications, onAllowNotifications)
            WearSettings.anyAlert(ctx) && !WearAlerts.canExact(ctx) -> Note(allowExact, onAllowExact)
            else -> null
        }
    }
    // Swipe right to close from every screen (WO-V3); the window's own swipe is off in the theme.
    // The list and grid close through this box. The star screen closes by itself (StarScreen):
    // the box is off there, as it took quick swipes meant to turn its pages.
    AppScaffold(timeText = {}) {
        val pager = rememberPagerState(initialPage = remember { WearSettings.firstScreen(ctx) }, pageCount = { PAGES })
        val listScroll = rememberScrollState()
        val gridScroll = rememberScrollState()
        val toolsScroll = rememberScrollState()
        val settingsScroll = rememberScrollState()
        fun scrollOf(page: Int) = when (page) { 1 -> listScroll; 2 -> gridScroll; 3 -> toolsScroll; 4 -> settingsScroll; else -> null }
        // The tasbih, qibla or adhkar, over everything.
        var using by rememberSaveable { mutableStateOf(tool) }
        using?.let {
            // From the watch face, leaving it goes back there.
            fun leave() { if (tool != null) onSwipeClose() else using = null }
            BackHandler(onBack = ::leave)
            BasicSwipeToDismissBox(onDismissed = ::leave) { isBackground -> if (!isBackground) ToolScreen(it) }
            return@AppScaffold
        }
        // A setting's list of values, over everything: a swipe or back returns to the settings.
        var choosing by remember { mutableStateOf<Choice?>(null) }
        fun chosen() { choosing = null; version++ }  // the times may be others now
        BackHandler(enabled = choosing != null) { chosen() }
        choosing?.let { choice ->
            BasicSwipeToDismissBox(onDismissed = ::chosen) { isBackground ->
                if (!isBackground) ChoiceScreen(choice, ::chosen)
            }
            return@AppScaffold
        }
        BasicSwipeToDismissBox(onDismissed = onSwipeClose, userSwipeEnabled = pager.currentPage != 0) { isBackground ->
            if (!isBackground) {
                val focus = remember { FocusRequester() }
                val scope = rememberCoroutineScope()
                val pageStep = with(LocalDensity.current) { 60.dp.toPx() }
                var turned by remember { mutableFloatStateOf(0f) }
                // Taken again on every page change: the pager moves focus to the page it shows.
                LaunchedEffect(pager.currentPage) { runCatching { focus.requestFocus() } }
                VerticalPager(
                    state = pager,
                    // The crown scrolls a list or grid made long by a large font first, then
                    // moves to the next or previous screen.
                    modifier = Modifier
                        .onRotaryScrollEvent { e ->
                            val d = e.verticalScrollPixels
                            val inner = scrollOf(pager.currentPage)
                            if (inner != null && (if (d > 0) inner.canScrollForward else inner.canScrollBackward)) {
                                turned = 0f
                                // At once, not in a launched scrollBy: a new one would cancel the last.
                                inner.dispatchRawDelta(d)
                            } else if (!pager.isScrollInProgress) {
                                turned += d
                                if (abs(turned) >= pageStep) {
                                    val to = (pager.currentPage + sign(turned).toInt()).coerceIn(0, PAGES - 1)
                                    turned = 0f
                                    scope.launch { pager.animateScrollToPage(to) }
                                }
                            }
                            true
                        }
                        .focusRequester(focus)
                        .focusable(),
                    rotaryScrollableBehavior = null,
                ) { page ->
                    when (page) {
                        0 -> StarScreen(day, waitText, note, onSwipeClose)
                        1 -> ListScreen(day, WearText.hijri(ctx, day.date, "d MMMM"), listScroll)
                        2 -> GridScreen(day, gridScroll)
                        3 -> ToolsScreen(toolsScroll) { using = it }
                        else -> SettingsScreen(settingsScroll, note, version) { choosing = it }
                    }
                }
                // Where this screen is among them, for a moment after it changes; a screen with a
                // scroll bar of its own has that instead.
                if (scrollOf(pager.currentPage)?.let { it.canScrollForward || it.canScrollBackward } != true) {
                    var shown by remember { mutableStateOf(true) }
                    LaunchedEffect(pager.currentPage, pager.isScrollInProgress) {
                        shown = true
                        if (!pager.isScrollInProgress) { delay(1_500); shown = false }
                    }
                    val alpha by animateFloatAsState(if (shown) 1f else 0f, label = "pages")
                    VerticalPageIndicator(pager, Modifier.align(Alignment.CenterEnd).alpha(alpha), selectedColor = WearColors.gold)
                }
            }
        }
    }
}

/** Star, list, grid, adhkar and qibla, settings. */
private const val PAGES = 5

/** A short line under the star: something the user should do (tap to do it, when [onTap] is set). */
class Note(val text: String, val onTap: (() -> Unit)?)
