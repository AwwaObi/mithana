package com.adhan.widget

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.navigationrail.NavigationRailView
import java.util.Locale
import kotlin.concurrent.thread

/** Screens that show data from settings and need to redraw when settings change. */
interface Refreshable {
    fun refresh()
}

/**
 * Hosts the five daily destinations and owns location lookup. Settings opens from any main
 * destination, and qibla and other secondary screens open over their current tab.
 */
class MainActivity : AppCompatActivity() {

    /** Google Play updates inside the app; its bar sits above the bottom bar (not over the side rail). */
    val inAppUpdate = InAppUpdate(this) { barAnchor() }

    /** What a bar sits above: the bottom bar (not the side rail), unless full-screen reading hides it. */
    private fun barAnchor(): View? =
        if (::nav.isInitialized && nav !is NavigationRailView) navHolder().takeIf { it.visibility == View.VISIBLE } else null

    /** A bar on the unified system (navy panel, cut corners, gold action), above the bottom bar. */
    fun showBar(text: String, action: String, duration: Int, onAction: () -> Unit): com.google.android.material.snackbar.Snackbar? {
        val root = findViewById<View>(R.id.content) ?: return null
        val s = com.google.android.material.snackbar.Snackbar.make(root, text, duration)
            .setAction(action) { onAction() }
            .setTextColor(android.graphics.Color.WHITE)
            .setActionTextColor(ContextCompat.getColor(this, R.color.hero_gold))
        s.view.backgroundTintList = null
        s.view.background = Shapes.cut(this, Shapes.MEDIUM, ContextCompat.getColor(this, R.color.rail_navy))
        barAnchor()?.let { s.anchorView = it }
        s.show()
        return s
    }

    /** The screen on show reads its settings again. */
    fun refreshShown() {
        (supportFragmentManager.findFragmentById(R.id.content) as? Refreshable)?.refresh()
    }

    override fun onStart() {
        super.onStart()
        inAppUpdate.onStart()
        // The method or the minutes changed on the watch while the app is open.
        WearLink.onTimesTaken = { (supportFragmentManager.findFragmentById(R.id.content) as? Refreshable)?.refresh() }
    }

    override fun onStop() {
        inAppUpdate.onStop()
        WearLink.onTimesTaken = null
        super.onStop()
    }

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            when {
                result[Manifest.permission.ACCESS_FINE_LOCATION] == true -> fetchLocation()
                result[Manifest.permission.ACCESS_COARSE_LOCATION] == true -> {
                    toast(t("اخترت الموقع التقريبي، للدقة اختر «الموقع الدقيق»"))
                    fetchLocation()
                }
                else -> {
                    toast(t("لم يتم منح إذن الموقع"))
                    // «تحديث الموقع تلقائيًا» can't work without it: it doesn't stay on.
                    if (AutoLocation.on(this)) {
                        AutoLocation.setOn(this, false)
                        refreshShown()
                    }
                }
            }
        }

    // Results are handed back to whichever screen asked (only one request is open at a time). The
    // activity made again meanwhile (a turned phone, a killed process) has no such screen: it says so.
    private var notificationsCallback: ((Boolean) -> Unit)? = null
    private val notificationsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (notificationsCallback == null && granted) toast(t("تم السماح بالإشعارات، أعد المحاولة"))
            notificationsCallback?.invoke(granted)
            notificationsCallback = null
        }

    private var toneCallback: ((Uri?, String?) -> Unit)? = null
    private val tonePicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = if (result.resultCode == RESULT_OK && result.data != null) {
                IntentCompat.getParcelableExtra(result.data!!, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                null
            }
            val name = uri?.let { runCatching { RingtoneManager.getRingtone(this, it)?.getTitle(this) }.getOrNull() }
            if (toneCallback == null && uri != null) toast(t("لم يُحفظ الصوت، اختره مرة أخرى"))
            toneCallback?.invoke(uri, name)
            toneCallback = null
        }

    private var fileCallback: ((List<Uri>) -> Unit)? = null
    private val audioPicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (fileCallback == null && uris.isNotEmpty()) toast(t("لم يُحفظ الصوت، اختره مرة أخرى"))
            fileCallback?.invoke(uris)
            fileCallback = null
        }

    /** One or more audio files on the phone (long-press in the picker to select several). */
    fun pickAudioFiles(onPicked: (List<Uri>) -> Unit) {
        fileCallback = onPicked
        runCatching { audioPicker.launch(arrayOf("audio/*")) }.onFailure {
            fileCallback = null
            toast(t("ما فيه تطبيق ملفات لاختيار الصوت"))
        }
    }

    fun requestNotifications(onResult: (Boolean) -> Unit) {
        val granted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            onResult(true)
        } else {
            notificationsCallback = onResult
            notificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** System tone picker (ringtones, notification and alarm sounds). */
    fun pickTone(current: Uri?, onPicked: (Uri?, String?) -> Unit) {
        toneCallback = onPicked
        tonePicker.launch(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, t("اختر صوت الأذان"))
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppFonts.applyTo(this)
        super.onCreate(savedInstanceState)
        // The phone's language changed since the app started: its texts are read once, so it starts again.
        if (savedInstanceState != null && L.outdated(this) && !busyWork() && !QuranPlaybackService.loaded) {
            restartApp()
            return
        }
        AdhanApp.applyDarkAccent(this)
        enableEdgeToEdge()
        // A wide screen has the rail on the side, or a bar along the bottom if the user moved it there.
        // Too short for the rail's tabs (a phone turned sideways): always the bar, with no switch.
        val railFits = resources.configuration.screenHeightDp >= WideScreen.RAIL_MIN_HEIGHT_DP
        val barOnWide = WideScreen.isWide(this) && (WideScreen.navAtBottom(this) || !railFits)
        WideScreen.railShown = WideScreen.isWide(this) && !barOnWide && !WideScreen.railTucked(this)
        L.direct(window)
        setContentView(if (barOnWide) R.layout.activity_main_bar else R.layout.activity_main)
        AppFonts.enlargeTexts(window.decorView)

        val content = findViewById<View>(R.id.content)
        nav = findViewById(R.id.mainNav)
        // The button at the rail's foot (or the bar's end): the other place, then the screen made again.
        findViewById<View>(R.id.navSwitch)?.apply {
            if (!railFits) visibility = View.GONE
            contentDescription = if (barOnWide) t("انقل شريط التنقل إلى الجانب") else t("انقل شريط التنقل إلى الأسفل")
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
            setOnClickListener {
                WideScreen.setNavAtBottom(this@MainActivity, !barOnWide)
                WideScreen.setRailTucked(this@MainActivity, false)
                recreate()
            }
        }
        // The faint zellige lattice behind every screen but the Quran's (taken off below while one shows).
        val lattice = ZelligeLatticeDrawable.of(this)
        // With the rail, behind it too: the page shows above and below its panel.
        val page = if (nav is NavigationRailView) findViewById<View>(R.id.root) else content
        page.background = lattice
        ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
            // The camera cutout too: full-screen reading hides the status bar, and its buttons must stay clear of the camera.
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            // Beside the rail, its side's bars are the rail's (unless full-screen reading hides it).
            val side = nav is NavigationRailView && navHolder().visibility == View.VISIBLE
            val rail = side && railTuck?.tucked != true
            val railLeft = rail && v.layoutDirection == View.LAYOUT_DIRECTION_LTR
            val railRight = rail && !railLeft
            // Along the bottom: the tabs' bar is there, and clears the phone's own. With the rail on the
            // side nothing is, so the page ends above the phone's bar; and above the keyboard while it
            // is open, so what a search finds can all be reached.
            val under = if (side) maxOf(bars.bottom, insets.getInsets(barsAndDock()).bottom) else 0
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val tabs = if (nav !is NavigationRailView && navHolder().visibility == View.VISIBLE) navHolder().height else 0
            v.setPadding(if (railLeft) 0 else bars.left, bars.top, if (railRight) 0 else bars.right, maxOf(under, keyboard - tabs))
            insets
        }

        supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            // Before the new screen's view is made: it arranges itself by the room it will have.
            override fun onFragmentPreAttached(fm: FragmentManager, fragment: Fragment, context: Context) {
                if (fragment.id == R.id.content) fitRail(fragment)
            }

            override fun onFragmentStarted(fm: FragmentManager, fragment: Fragment) {
                if (fm.findFragmentById(R.id.content) !== fragment) return
                page.background = if (fragment !is QuranThemedFragment) lattice
                    else fragment.view?.background?.constantState?.newDrawable()  // its own paper, round the rail too
            }

            // On a wide screen each screen takes the width it uses, held to the middle; home and the
            // Quran reader lay themselves out (the day card and the two-page spread).
            override fun onFragmentViewCreated(fm: FragmentManager, fragment: Fragment, v: View, saved: Bundle?) {
                if (fragment.id != R.id.content) return  // the screens themselves, not their inner parts
                fitRail(fragment)  // back from a screen over it, or made again
                if (fragment is TimesFragment || fragment is QuranFragment) return
                WideScreen.center(v, (fragment as? WidePage)?.pageDp ?: WideScreen.MAX_DP)
            }
        }, false)
        // Back on another main destination returns to today's prayer times.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (supportFragmentManager.backStackEntryCount == 0 && nav.selectedItemId != R.id.nav_times) {
                    goHome()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
        // The rail's tabs stand together in a short panel ([RailBackground]) in the middle of the
        // side; the open one is on a teal tile, cut and edged in gold.
        (nav as? NavigationRailView)?.let { rail ->
            val d = resources.displayMetrics.density
            rail.isItemActiveIndicatorEnabled = false
            rail.itemBackground = android.graphics.drawable.StateListDrawable().apply {
                // Set in from the item's edges by a layer, not an inset drawable: that one counts as
                // padding and squeezes the names.
                val tile = Shapes.cut(this@MainActivity, Shapes.MEDIUM, getColor(R.color.rail_teal), getColor(R.color.quran_gold), 1f)
                addState(intArrayOf(android.R.attr.state_checked), android.graphics.drawable.LayerDrawable(arrayOf(tile)).apply {
                    setLayerInset(0, (6 * d).toInt(), (2 * d).toInt(), (6 * d).toInt(), (2 * d).toInt())
                })
                addState(intArrayOf(), android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            }
            // Tabs of one height, taller for large text; together they are the rail's height.
            val each = ((RAIL_ITEM_DP + 14 * (resources.configuration.fontScale - 1).coerceIn(0f, 1f)) * d).toInt()
            rail.itemMinimumHeight = each
            rail.layoutParams.height = each * rail.menu.size()
            findViewById<View>(R.id.navPanel).apply {
                background = RailBackground(d, getColor(R.color.rail_navy), getColor(R.color.quran_gold))
                val room = (RailBackground.ORNAMENT_DP * d).toInt()
                setPadding(0, room, 0, room)
            }
            findViewById<ImageView>(R.id.navHandle).setImageDrawable(
                RailHandleDrawable(d, getColor(R.color.rail_navy), getColor(R.color.quran_gold), resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL),
            )
            arranged = WideScreen.arrangement(this)
            val tuck = RailTuck(navHolder(), content) { ended -> if (!ended) refitScreen() else {
                val now = WideScreen.arrangement(this)
                rebuildScreen(changed = now != arranged)
                arranged = now
                // The page stands elsewhere in the window now, over another part of the lattice.
                supportFragmentManager.findFragmentById(R.id.content)?.view?.redrawBackdrops()
            } }
            railTuck = tuck
            if (WideScreen.railTucked(this)) tuck.set(true, animate = false)
            findViewById<View>(R.id.navHide).apply {
                contentDescription = t("أخفِ شريط التنقل")
                androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
                setOnClickListener { tuck.set(true, animate = true) }
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(nav) { v, insets ->
            if (v is NavigationRailView) {
                // The panel stands in the middle of what the bars leave on its side.
                val bars = insets.getInsets(
                    barsAndDock() or WindowInsetsCompat.Type.displayCutout(),
                )
                val ltr = v.layoutDirection == View.LAYOUT_DIRECTION_LTR
                navHolder().setPadding(if (ltr) bars.left else 0, bars.top, if (ltr) 0 else bars.right, bars.bottom)
            } else {
                // The phone's bars, and a tablet's own dock over the app where it is reported.
                // On a phone held sideways the buttons, or the camera, stand at the side.
                val bars = insets.getInsets(
                    barsAndDock() or WindowInsetsCompat.Type.displayCutout(),
                )
                // The bottom bar on a wide screen: its holder (with the button) clears the bars.
                navHolder().apply { setPadding(bars.left, paddingTop, bars.right, bars.bottom) }
            }
            insets
        }
        nav.setOnItemSelectedListener { item ->
            nav.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            show(
                when (item.itemId) {
                    R.id.nav_quran -> QuranFragment()
                    R.id.nav_adhkar -> AdhkarFragment()
                    R.id.nav_widgets -> WidgetsFragment()
                    R.id.nav_alerts -> AlertsFragment()
                    else -> TimesFragment()
                },
            )
            true
        }
        // Tapping the current destination again returns from a secondary screen.
        nav.setOnItemReselectedListener {
            if (supportFragmentManager.backStackEntryCount > 0) supportFragmentManager.popBackStack()
        }
        // Opened again from the recent apps, Android repeats the first intent: not what it asked for.
        val again = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (again || savedInstanceState != null) intent?.removeExtra(AutoLocation.EXTRA_REFRESH)
        // Prayer times is always the first screen; the Quran player's notification opens the Quran.
        var tour = false
        if (savedInstanceState == null) {
            show(TimesFragment())
            val command = intent?.getStringExtra(EXTRA_COMMAND)?.takeIf { !again }
            if (command != null) {
                // A command from the user's assistant ([CommandActivity]) comes before the tour.
                intent.removeExtra(EXTRA_COMMAND)
                content.post { CommandRunner.handle(this, command) }
            } else if (!again && intent?.getStringExtra(EXTRA_TAB) in setOf(TAB_QURAN, TAB_ADHKAR, TAB_WAKE, TAB_DAY_ADHKAR, TAB_KAHF, TAB_WIRD, TAB_PLAN, TAB_HIFZ, TAB_SUNAN, TAB_QIBLA, TAB_TASBIH)) {
                openFrom(intent)
            } else {
                tour = GuideFragment.shouldShow(this)
            }
        }
        // The first tour was cut short by the activity being made again: its offer is still due.
        if (GuideFragment.offerDue(this) && !GuideFragment.shouldShow(this)) content.post { offerAdhanOnce() }
        AlertScheduler.scheduleNext(this)
        // A look just applied from a command made the screen again: its undo shows now.
        content.post { CommandRunner.afterNewLook(this) }
        if (savedInstanceState == null) {
            // A real spotlight tour over the controls, not a slide deck; after «ما الجديد», not under it.
            val whatsNew = AppUpdates.showWhatsNew(this) { if (tour && !closingDialogs && !isFinishing && !isDestroyed) startTour() }
            if (tour && !whatsNew) content.post { startTour() }
            AlertPrefs.repairOwnSounds(this)
            showSoundLostNotice()
            AutoBackup.maybeRun(this)
            if (!GuideFragment.shouldShow(this)) AppUpdates.maybeAskReview(this, ask = !whatsNew)
        }
    }

    /** The bottom bar, or the side rail on a wide screen ([WideScreen]). */
    private lateinit var nav: NavigationBarView

    /** What full-screen reading hides: the bar with its side/bottom button (or the bar alone on a phone). */
    private fun navHolder(): View = findViewById(R.id.navHolder) ?: nav

    /** The side rail's hiding in the edge; null where there is no rail. */
    private var railTuck: RailTuck? = null

    /** What the screens last arranged themselves by ([WideScreen.arrangement]). */
    private var arranged: List<Boolean> = emptyList()

    /** The tour points at the rail's tabs: it stays out on every screen. */
    private var touring = false

    /**
     * The Quran takes the rail's room: it opens with the rail in its edge, and the handle brings it
     * back for that visit (the user, 2026-12-25). Every other screen has it as the user left it.
     */
    private fun fitRail(screen: Fragment) {
        val tuck = railTuck ?: return
        if (touring) return
        val quran = screen is QuranFragment
        tuck.keeps = !quran
        val hide = quran || WideScreen.railTucked(this)
        if (hide == tuck.tucked) return
        tuck.set(hide, animate = false, keep = false, tell = false)
        arranged = WideScreen.arrangement(this)
        ViewCompat.requestApplyInsets(findViewById(R.id.content))
    }

    /** The rail went or came back: the open screen takes the page's new width. */
    private fun refitScreen() {
        findViewById<View>(R.id.content).let(ViewCompat::requestApplyInsets)
        val shown = supportFragmentManager.findFragmentById(R.id.content) ?: return
        if (shown is TimesFragment || shown is QuranFragment) return
        shown.view?.let { WideScreen.center(it, (shown as? WidePage)?.pageDp ?: WideScreen.MAX_DP) }
    }

    /** A screen that chose its columns or its previews' size by the width is made again, where it was. */
    private fun rebuildScreen(changed: Boolean) {
        val fm = supportFragmentManager
        val shown = fm.findFragmentById(R.id.content) ?: return
        if (shown is QuranFragment || fm.isStateSaved || shown.view == null) return
        if (!changed && shown !is WidgetsFragment && shown !is WidgetShowcaseFragment) return
        fm.beginTransaction().detach(shown).commitNow()
        fm.beginTransaction().attach(shown).commitNow()
    }

    /** The phone's bars, and a tablet's own dock where it is reported: before Android 10 that report holds the open keyboard too. */
    private fun barsAndDock() = WindowInsetsCompat.Type.systemBars() or
        (if (android.os.Build.VERSION.SDK_INT >= 29) WindowInsetsCompat.Type.tappableElement() else 0)

    /** After a restore whose chosen sound stayed on the old phone: say so once, and offer to pick it. */
    fun showSoundLostNotice() {
        if (!AlertPrefs.takeSoundLostNotice(this)) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(t("صوت اخترته لم يُنقل"))
            .setMessage(t("كان محفوظًا في جوالك السابق، فرجع إلى صوت التطبيق. اختر صوتك مرة أخرى من التنبيهات."))
            .setPositiveButton(t("فتح التنبيهات")) { _, _ -> nav.selectedItemId = R.id.nav_alerts }
            .setNegativeButton(t("لاحقًا"), null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        // A language left for later: once nothing runs, it applies on coming back to the app.
        if (L.pendingLanguage(this) != null && !busyWork()) {
            // A recitation paused long ago is still there to take up: ask before ending it
            // (once; «لاحقًا» leaves the language for the app's next start).
            if (QuranPlaybackService.loaded) {
                if (!pausedLanguageAsked) {
                    pausedLanguageAsked = true
                    com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle(t("تغيير اللغة يعيد فتح التطبيق"))
                        .setMessage(t("عندك تلاوة موقوفة، وإعادة الفتح تنهيها. تعيد الفتح الآن باللغة الجديدة؟"))
                        .setPositiveButton(t("أعد الفتح الآن")) { _, _ ->
                            L.applyPendingLanguage(this)
                            restartApp()
                        }
                        .setNegativeButton(t("لاحقًا"), null)
                        .show()
                }
            } else {
                L.applyPendingLanguage(this)
                restartApp()
                return
            }
        }
        // Back from the phone's settings: notifications allowed again bring the countdown back.
        if (Ongoing.on(this)) Ongoing.update(this)
        if (intent?.getBooleanExtra(AutoLocation.EXTRA_REFRESH, false) == true) {
            intent.removeExtra(AutoLocation.EXTRA_REFRESH)
            useCurrentLocation()
        } else if (AutoLocation.due(this) && hasAnyLocation()) {
            AutoLocation.checked(this)
            quietLocation = true
            fetchLocation()
        }
    }

    /** A lookup started by «تحديث الموقع تلقائيًا»: no messages, and only a real move changes the place. */
    private var quietLocation = false

    /** Bumped when the user chooses a city: a location found for an older lookup is then dropped. */
    private var locationGen = 0
    /** [locationGen] when the current lookup began. */
    private var fetchGen = 0

    private fun hasAnyLocation() = hasFineLocation() ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun say(msg: String) {
        if (!quietLocation) toast(msg)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A language left for later applies now, as in [onResume]: what is asked for opens after the restart.
        if (L.pendingLanguage(this) != null && !busyWork() && !QuranPlaybackService.loaded) {
            L.applyPendingLanguage(this)
            restartApp(asked = intent)
            return
        }
        setIntent(intent)  // onResume reads the travel notification's request
        if (intent.hasExtra(EXTRA_COMMAND) || intent.hasExtra(EXTRA_TAB)) {
            // The player's notification over the open Quran moves nothing: what is open there stays.
            val stays = intent.getStringExtra(EXTRA_TAB) == TAB_QURAN && supportFragmentManager.findFragmentById(R.id.content) is QuranFragment
            if (!stays) closeDialogs()
            if (CoachTour.isRunning()) CoachTour.end()  // it would cover the page, then move away from it
        }
        // A page asked for a moment ago is in its place before this one is compared with it.
        supportFragmentManager.executePendingTransactions()
        intent.getStringExtra(EXTRA_COMMAND)?.let { command ->
            intent.removeExtra(EXTRA_COMMAND)
            CommandRunner.handle(this, command)
            return
        }
        val tab = intent.getStringExtra(EXTRA_TAB)
        val shown = supportFragmentManager.findFragmentById(R.id.content)
        if (tab == TAB_HOME) goHome()
        if (shown is AdhkarFragment) adhkarChapter(intent)?.let { shown.showChapter(it) }
        // The sunan page already open: to the asked group in place, not a second page on top.
        if (tab == TAB_SUNAN && shown is DailySunanFragment) intent.getStringExtra(EXTRA_SUNAN_GROUP)?.let { shown.scrollToGroup(it) }
        if ((tab == TAB_QURAN && shown !is QuranFragment) || tab == TAB_KAHF || tab == TAB_WIRD || tab == TAB_PLAN || tab == TAB_HIFZ || (tab == TAB_ADHKAR && shown !is AdhkarFragment) ||
            ((tab == TAB_WAKE || tab == TAB_DAY_ADHKAR) && shown !is AdhkarFragment) ||
            (tab == TAB_SUNAN && shown !is DailySunanFragment) ||
            (tab == TAB_QIBLA && shown !is QiblaFragment) || (tab == TAB_TASBIH && shown !is TasbihFragment)) {
            if (nav.selectedItemId != R.id.nav_times) nav.selectedItemId = R.id.nav_times
            openFrom(intent)
        }
    }

    /** [closeDialogs] is under way: what closes now was not answered by the user. */
    private var closingDialogs = false

    /** Closes the dialogs and sheets left open, as Back does: the page asked for would open under them. */
    private fun closeDialogs() {
        if (Build.VERSION.SDK_INT < 29) return
        closingDialogs = true
        android.view.inspector.WindowInspector.getGlobalWindowViews()
            .mapNotNull { it.findViewTreeOnBackPressedDispatcherOwner() as? Dialog }  // a dialog of ours is its own window's owner
            .filter { d -> generateSequence(d.context) { (it as? ContextWrapper)?.baseContext }.any { it === this } }
            .forEach { it.cancel() }
        window.decorView.post { closingDialogs = false }  // after their listeners, which are posted too
    }

    /** The adhkar section a reminder asks for; null leaves it to the time of day. */
    private fun adhkarChapter(intent: Intent): String? = when (intent.getStringExtra(EXTRA_TAB)) {
        TAB_WAKE -> AdhkarFragment.WAKE_TITLE
        TAB_DAY_ADHKAR -> AdhkarFragment.DAY_TITLE
        // A morning or evening reminder shown by an older version; the icon's shortcut has an action.
        TAB_ADHKAR -> AdhkarFragment.DAY_TITLE.takeIf { intent.action == null }
        else -> null
    }

    /** One of the TAB_… places, as a notification or a command asks. */
    fun openFrom(tab: String) = openFrom(Intent(Intent.ACTION_VIEW).putExtra(EXTRA_TAB, tab))

    /** The Quran tab at surah [index] (0 = al-Fatiha). */
    fun openSura(index: Int) = openQuranDestination(Bundle().apply { putInt(QuranFragment.ARG_SURA, index) })

    /** The Quran, the adhkar, or Surat al-Kahf, as a notification asks. */
    private fun openFrom(intent: Intent) = when (intent.getStringExtra(EXTRA_TAB)) {
        TAB_ADHKAR, TAB_WAKE, TAB_DAY_ADHKAR -> run { AdhkarFragment.openAt = adhkarChapter(intent); openAdhkar() }
        TAB_KAHF -> openQuranDestination(Bundle().apply { putInt(QuranFragment.ARG_SURA, 17) })
        TAB_WIRD -> openQuranDestination(Bundle().apply { putBoolean(QuranFragment.ARG_WIRD, true) })
        TAB_PLAN -> openQuranDestination(Bundle().apply { putBoolean(QuranFragment.ARG_PLAN, true) })
        TAB_HIFZ -> openQuranDestination(Bundle().apply { putBoolean(QuranFragment.ARG_HIFZ, true) })
        TAB_SUNAN -> push(DailySunanFragment().apply {
            intent.getStringExtra(EXTRA_SUNAN_GROUP)?.let { arguments = Bundle().apply { putString(DailySunanFragment.ARG_GROUP, it) } }
        })
        TAB_QIBLA -> openQibla()
        TAB_TASBIH -> push(TasbihFragment())
        else -> openQuran()
    }

    /** The home tab (the back arrow of the other tabs). */
    fun goHome() {
        tourOpenTab(R.id.nav_times)
    }

    /** Main destinations are always reachable in one tap, even from a secondary screen. */
    fun openQuran() = tourOpenTab(R.id.nav_quran)

    fun openKahf() = openQuranDestination(Bundle().apply { putInt(QuranFragment.ARG_SURA, 17) })

    fun openAdhkar() = tourOpenTab(R.id.nav_adhkar)

    fun openSettings() {
        if (supportFragmentManager.findFragmentById(R.id.content) !is SettingsFragment) push(SettingsFragment())
    }

    /**
     * The Quran tab itself, opened at [args] (the wird, the plan, al-Kahf …). Not a second Quran
     * screen over the tab's own: back then led to that one, at another page, instead of home.
     */
    private fun openQuranDestination(args: Bundle) {
        openQuran()
        supportFragmentManager.executePendingTransactions()
        show(QuranFragment().apply { arguments = args })
    }

    /** [saved]: straight to «محفوظاتي». */
    fun openHadith(saved: Boolean = false) =
        push(HadithFragment().apply { arguments = Bundle().apply { putBoolean(HadithFragment.ARG_SAVED, saved) } })

    fun openQibla() = push(QiblaFragment())

    /** [pick]: to add a widget, choosing its design first. */
    fun openGallery(pick: Boolean = false) =
        push(WidgetShowcaseFragment().apply { arguments = Bundle().apply { putBoolean(WidgetShowcaseFragment.ARG_PICK, pick) } })

    /**
     * Opens the real tab root, even when the same tab is already selected but a sub-screen
     * (Quran, gallery, …) is on top. Used by the guided tour.
     */
    fun tourOpenTab(id: Int) {
        val root = when (id) {
            R.id.nav_quran -> QuranFragment()
            R.id.nav_adhkar -> AdhkarFragment()
            R.id.nav_widgets -> WidgetsFragment()
            R.id.nav_alerts -> AlertsFragment()
            else -> TimesFragment()
        }
        if (nav.selectedItemId == id) {
            if (supportFragmentManager.findFragmentById(R.id.content)?.javaClass != root.javaClass) {
                show(root)
            }
        } else {
            nav.selectedItemId = id
        }
    }

    /** Called at launch (new install/update) and from Settings. */
    fun startTour() {
        // The adhan starts switched off: said plainly once, whether the tour was finished or skipped.
        // Not again when the tour comes back after an update: it was answered then.
        if (GuideFragment.neverSeen(this)) GuideFragment.setOfferDue(this, true)
        val hidden = railTuck?.tucked == true
        railTuck?.set(false, animate = false, keep = false)  // the tour points at the tabs
        touring = true
        CoachTour.start(this, tourSteps()) {
            touring = false
            GuideFragment.seen(this)
            tourOpenTab(R.id.nav_times)
            if (hidden) railTuck?.set(true, animate = true, keep = false)
            offerAdhanOnce()
        }
    }

    /** The offer the first tour ends with, if it has not been answered yet. */
    private fun offerAdhanOnce() {
        if (isFinishing || isDestroyed || !GuideFragment.offerDue(this)) return
        if (AlertPrefs.enabled(this)) GuideFragment.setOfferDue(this, false) else offerAdhan()
    }

    fun offerAdhan() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(t("تشغّل الأذان؟"))
            .setMessage(t("تنبيه الأذان موقوف الآن، فلن يؤذّن الجوال حتى تشغّله."))
            .setPositiveButton(t("شغّل الأذان")) { _, _ -> turnOnAdhan() }
            .setNegativeButton(t("لاحقاً"), null)
            // Answered (a turned phone takes the dialog away without this: it is asked again).
            .setOnDismissListener { if (!closingDialogs) GuideFragment.setOfferDue(this, false) }
            .show()
    }

    private fun tourSteps(): List<CoachTour.Step> {
        fun home(id: Int): View? = findViewById(id)
        fun screen(): View? = supportFragmentManager.findFragmentById(R.id.content)?.view
        fun current(id: Int): View? = screen()?.findViewById(id)
        fun cardOf(v: View?): View? {
            var p: View? = v
            while (p != null && p !is com.google.android.material.card.MaterialCardView) p = p.parent as? View
            return p ?: v
        }
        /** The settings-style card (grouped screens) that holds a row with this exact title. */
        fun cardTitled(title: String): View? = cardOf(screen()?.findText(title))
        fun first(type: Class<out View>): View? = screen()?.findFirst(type)
        fun listItem(list: View?, i: Int): View? = (list as? ViewGroup)?.getChildAt(i)
        return listOfNotNull(
            // ---- Home ----
            CoachTour.Step(
                t("أهلاً بك في مِئذنة"),
                t("جولة سريعة على كل شيء في التطبيق: نمرّ على كل جزء ونشرح فائدته. اضغط «التالي» للمتابعة، أو «تخطي» متى ما بغيت؛ وتقدر تعيدها من الإعدادات."),
                navigate = { tourOpenTab(R.id.nav_times) },
            ),
            CoachTour.Step(
                t("الصلاة القادمة"),
                t("أهم بطاقة: اسم الصلاة القادمة ووقت أذانها، وتحته وقت الإقامة. العداد الكبير يحسب الوقت الباقي على الأذان، وبعد الأذان يتحوّل تلقائياً لعدّ الوقت الباقي على الإقامة."),
                navigate = { tourOpenTab(R.id.nav_times) },
            ) { home(R.id.hero) },
            CoachTour.Step(
                t("شريط التقدّم"),
                t("يمتلئ من أذان الصلاة السابقة حتى أذان القادمة، فتعرف بنظرة كم مضى من الوقت بين الصلاتين."),
            ) { home(R.id.progress) },
            CoachTour.Step(
                t("مدينتك"),
                t("اضغط هنا لتختار مدينتك من القائمة (كل محافظات المملكة ومدن العالم الكبيرة، وتبحث باسم المدينة أو الدولة) أو تستخدم موقعك الحالي. الأوقات تُحسب على جوالك بطريقة بلدك (أم القرى في المملكة)، فتشتغل حتى بدون إنترنت."),
            ) { home(R.id.cityPill) },
            CoachTour.Step(
                t("التاريخ"),
                t("تاريخ اليوم بالهجري (تقويم أم القرى) وتحته الميلادي. اضغط عليه تفتح المناسبات القادمة: رمضان والعيدين وعرفة وعاشوراء، وأقرب صيام تطوع."),
            ) { home(R.id.tvDate) },
            CoachTour.Step(
                t("مسار الشمس"),
                t("القوس يوضح مكان الشمس الآن بين الشروق والغروب، مع وقت كل منهما."),
            ) { home(R.id.sunTrack) },
            CoachTour.Step(
                t("اختصارات سريعة"),
                t("بطاقات تفتح بضغطة: القبلة ببوصلة، والأحاديث، ومحفوظاتي، والمناسبات."),
            ) { home(R.id.quranPill)?.parent as? View },
            CoachTour.Step(
                t("حديث اليوم"),
                t("حديث كل يوم من صحيح البخاري وصحيح مسلم مع راويه ورقمه. اضغط عليه تفتح قائمة الأحاديث، واحفظ ما يعجبك بالنجمة في «محفوظاتي»."),
            ) { home(R.id.hadithCard) },
            CoachTour.Step(
                t("مواقيت اليوم"),
                t("كل صلوات اليوم بوقت الأذان والإقامة. الصلاة القادمة مظلّلة، واللي فاتت باهتة. مدة الإقامة تعدّلها لمسجدك من «التنبيهات»."),
            ) { home(R.id.todayCard) },
            CoachTour.Step(
                t("السنن"),
                t("الرواتب والسنن: السطر الأعلى يقولك سنة الوقت، واضغط على السنة لما تصليها. وتحتها عدّاد «قضاء الفوائت»."),
            ) { home(R.id.sunnahCard) },
            CoachTour.Step(
                t("صلواتي"),
                t("سجل صلواتك اليومية مع إحصائيات آخر الأيام وعدد أيامك المتتالية. ويسألك التطبيق بعد الأذان بنصف ساعة «هل صلّيت؟» وتسجّل من الإشعار."),
            ) { home(R.id.prayerLogShortcut) },
            CoachTour.Step(
                t("من هدي النبي ﷺ"),
                t("سنة من سنن النبي ﷺ كل يوم بحديثها من البخاري أو مسلم. اضغطها تفتح كل السنن مرتبة: الأكل والصلاة واللباس والنوم والسفر وغيرها، وتقدر تشاركها."),
            ) { home(R.id.dailySunnahCard) },
            CoachTour.Step(
                t("طريقة الحساب"),
                t("يوضح طريقة الحساب (أم القرى في المملكة، وطريقة بلدك خارجها، وتغيّرها من الإعدادات)، وينبّهك إذا كان وقت تقريبياً في المدن البعيدة شمالاً، وهل مدة الإقامة افتراضية أو من ضبطك."),
            ) { home(R.id.tvMethod) },
            CoachTour.Step(
                t("الأقسام"),
                t("التبويبات الرئيسية أمامك: الرئيسية، القرآن، الأذكار، الويدجت، والتنبيهات. الإعدادات من زر الترس أعلى الشاشة."),
            ) { home(R.id.mainNav) },
            // ---- Widgets ----
            CoachTour.Step(
                t("أضف ويدجت"),
                t("هنا كل تصاميم الويدجت بمعاينة حيّة: المواقيت والهجري والقبلة والطقس وغيرها. اختر تصميماً ومقاساً فيُضاف لشاشة جوالك الرئيسية، وتشوف الصلاة القادمة بدون ما تفتح التطبيق."),
                navigate = { tourOpenTab(R.id.nav_widgets) },
            ) { current(R.id.btnAdd) },
            CoachTour.Step(
                t("ويدجتاتك"),
                t("كل ويدجت على شاشتك يظهر هنا بمعاينة حيّة، وتحته زر «تخصيص» لتغيير الألوان والخلفية والخط والحجم وما يظهر فيه. اضغط على أي جزء في المعاينة لتعديله."),
            ) { listItem(current(R.id.list), 0) ?: current(R.id.listEmpty) },
            CoachTour.Step(
                t("نصائح"),
                t("طرق تغيير حجم الويدجت وشكله، وكيف تخليه يتحدّث في وقته."),
            ) { cardOf(current(R.id.tips)) },
            CoachTour.Step(
                t("إذا ظهر الويدجت غلط"),
                t("في بعض اللانشرات القديمة يظهر الويدجت مقصوصاً أو بمقاس غلط: فعّل هذا الخيار ليُرسم بمقاس واحد يناسب أغلب الشاشات."),
            ) { cardOf(current(R.id.swLegacy)) }.takeIf { WidgetRenderer.supportsExactWidgetSizes(false, Build.VERSION.SDK_INT) },
            // ---- Alerts ----
            CoachTour.Step(
                t("حالة التنبيهات"),
                t("إذا فيه شيء يمنع وصول الأذان، مثل الإشعارات الموقوفة أو تحسين البطارية، يظهر هنا مع زر لإصلاحه. و«فحص التنبيهات» يتأكد لك من كل شيء ويعرض آخر الأذانات."),
                navigate = { tourOpenTab(R.id.nav_alerts) },
            ) { cardTitled(t("فحص التنبيهات")) },
            CoachTour.Step(
                t("تنبيه الأذان"),
                t("المفتاح يشغّل الأذان عند دخول الوقت. لما تفعّله تظهر تحته: الصلوات اللي لها أذان، وصوت الأذان وصوت الفجر (الحرم، النبوي، الأقصى، أو صوت من جوالك، قصير أو كامل)، وزر لتجربته."),
            ) { cardTitled(t("تنبيه الأذان")) },
            CoachTour.Step(
                t("خيارات صوت الأذان"),
                t("تظهر بعد تفعيل الأذان، واضغطها لتفتح: مستوى الصوت، والاهتزاز، واحترام الوضع الصامت، ومكان توقف الأذان القصير."),
            ) { cardTitled(t("خيارات صوت الأذان")) ?: cardTitled(t("تنبيه الأذان")) },
            CoachTour.Step(
                t("التذكير قبل الأذان"),
                t("تنبيه مبكر قبل الأذان بالمدة اللي تختارها لكل صلاة لحالها (مثلاً 10 دقائق قبل الفجر)، بصوت واهتزاز تختارهم. يشتغل حتى لو الأذان موقوف."),
            ) { cardTitled(t("التذكير قبل الأذان")) },
            CoachTour.Step(
                t("الإقامة"),
                t("مدة الإقامة لكل صلاة حسب مسجدك (تظهر في الرئيسية والويدجت)، وتنبيه عند وقت الإقامة بصوت تختاره."),
            ) { cardTitled(t("تنبيه وقت الإقامة")) },
            CoachTour.Step(
                t("تصميت الجوال"),
                t("يصمت الجوال (هزاز أو صامت) من الأذان حتى بعد الإقامة بالمدة اللي تختارها، ثم يرجع كما كان. وللجمعة مدة خاصة."),
            ) { cardTitled(t("تصميت الجوال")) },
            // ---- Settings ----
            CoachTour.Step(
                t("الموقع"),
                t("مدينتك أو موقعك الحالي، ومدينة سفر لويدجت «مدينتان»، وطريقة الحساب (ووقت العصر يتبعها)، واسم مسجدك لويدجت «المسجد» (اختر أحد الحرمين تظهر صورته وأئمته)."),
                navigate = { openSettings() },
            ) { cardTitled(t("المدينة")) },
            CoachTour.Step(
                t("الشكل"),
                t("المظهر فاتح أو داكن أو حسب الجوال، وخط التطبيق (أكثر من 30 خطاً عربياً)، ونظام 24 ساعة."),
            ) { cardTitled(t("المظهر")) },
            CoachTour.Step(
                t("حتى يصل الأذان في وقته"),
                t("إذا ظهر هنا شيء غير مسموح، اضغطه: بعض الجوالات تؤخّر التنبيهات أو تتخطاها لتوفير البطارية."),
            ) { cardTitled(t("التنبيهات الدقيقة")) ?: cardTitled(t("تحسين البطارية")) ?: cardTitled(t("فحص التنبيهات")) },
            CoachTour.Step(
                t("المساعدة"),
                t("هذه الجولة تعيدها متى ما احتجتها، ودليل مكتوب مختصر. وتحتها: البحث عن تحديث، وسجل التحديثات بكل ما تغيّر في كل إصدار."),
            ) { cardTitled(t("الجولة التفاعلية")) },
            // ---- Quran ----
            CoachTour.Step(
                t("البحث في المصحف"),
                t("اضغط العدسة واكتب اسم السورة أو كلمات من الآية للانتقال لها مباشرة."),
                navigate = { openQuran() },
            ) { current(R.id.btnSearch) },
            CoachTour.Step(
                t("حجم الخط"),
                t("كبّر أو صغّر خط المصحف بضغطة، والرقم في الوسط هو الحجم الحالي. ومن «خيارات القراءة»: ألوان التجويد، والصفحة الورقية، ووضع الحفظ، وخطة الختمة."),
            ) { current(R.id.lblQuickFontSize)?.parent as? View },
            CoachTour.Step(
                t("مكان القراءة"),
                t("السورة والصفحة والجزء اللي تقرأ منها. اضغط الاسم لتفتح قائمة السور."),
            ) { current(R.id.placeBox) },
            CoachTour.Step(
                t("التنقّل"),
                t("قائمة السور، والأجزاء، والانتقال لآية برقمها. ومن «⋯» تطوي هذا الصف فتتسع الصفحة."),
            ) { current(R.id.btnSuras)?.parent as? View },
            CoachTour.Step(
                t("التنقّل السريع"),
                t("اسحب الشريط على طرف الشاشة لتتنقّل بين صفحات المصحف بسرعة، ويظهر لك رقم الصفحة. وتطفيه من إعدادات المصحف."),
            ) { current(R.id.scrubber) },
            CoachTour.Step(
                t("أدوات الآية"),
                t("اضغط على أي آية فيظهر شريط فيه: تشغيلها، وتفسيرها (الميسر وابن كثير والسعدي والطبري والقرطبي)، ونسخها، وحفظ علامة عندها، والانتقال للآية السابقة والتالية."),
            ) { listItem(current(R.id.list), 1) ?: listItem(current(R.id.list), 0) },
            // ---- Adhkar ----
            CoachTour.Step(
                t("الاستماع"),
                t("اضغط الآية ثم «استماع» فتبدأ التلاوة منها بصوت القارئ اللي تختاره، ومع «متواصل» تكمل ما بعدها حتى والتطبيق مغلق، مع أزرار في الإشعار. حمّل القارئ كاملاً للاستماع بدون إنترنت."),
            ) { listItem(current(R.id.list), 1) ?: listItem(current(R.id.list), 0) },
            CoachTour.Step(
                t("أقسام الأذكار"),
                t("من حصن المسلم: الصباح والمساء، وبعد الصلاة، والنوم، والاستيقاظ وغيرها، وقسم «أدعية جامعة». القسم المناسب لوقتك يُفتح تلقائياً."),
                navigate = { openAdhkar() },
            ) { screen()?.findViewWithTag(AdhkarFragment.SECTIONS_TAG) },
            CoachTour.Step(
                t("إعادة العد"),
                t("من قائمة الأقسام نفسها: «إعادة العد» يرجّع كل أذكار القسم من البداية."),
            ) { screen()?.findViewWithTag(AdhkarFragment.SECTIONS_TAG) },
            CoachTour.Step(
                t("العدّاد"),
                t("اضغط على الذكر كل ما قلته والرقم ينقص، وتقدر تعدّ بأزرار الصوت في جانب الجوال بدون ما تنظر للشاشة. لما يكتمل يتحوّل لـ«تم»، وأزرار الصوت تنتقل للذكر اللي بعده."),
            ) { listItem(first(androidx.recyclerview.widget.RecyclerView::class.java), 0) },
            CoachTour.Step(
                t("المسبحة"),
                t("من أعلى الشاشة نفسها افتح «المسبحة»: عدّاد حر تضغط عليه أو تعدّ بأزرار الصوت."),
            ) { first(com.google.android.material.appbar.MaterialToolbar::class.java) },
            // ---- Qibla ----
            CoachTour.Step(
                t("القبلة"),
                t("امسك الجوال مسطّحاً وأدِره حتى يتطابق المؤشر مع اتجاه الكعبة، ويهتز الجوال لما يضبط الاتجاه."),
                navigate = { openQibla() },
            ) { current(R.id.compass) },
            CoachTour.Step(
                t("دقة البوصلة"),
                t("إذا ظهرت الدقة ضعيفة، حرّك الجوال في الهواء على شكل رقم 8 مرتين أو ثلاث، وابتعد عن المعادن والمغناطيس."),
            ) { current(R.id.lblAccuracy) },
            CoachTour.Step(
                t("الزاوية والمسافة"),
                t("زاوية القبلة من الشمال بالدرجات (تنفعك مع أي بوصلة ثانية)، والمسافة من مدينتك إلى الكعبة."),
            ) { current(R.id.lblBearing)?.parent?.parent as? View },  // the row with both
            CoachTour.Step(
                t("أقرب المساجد"),
                t("المساجد القريبة منك مع المسافة، من خرائط OpenStreetMap. اضغط على المسجد تفتحه في الخرائط."),
            ) { screen()?.findText(t("أقرب المساجد")) },
            CoachTour.Step(
                t("انتهت الجولة"),
                t("هذا كل شيء. تقبّل الله منك. تقدر تعيد الجولة من الإعدادات ← «الجولة التفاعلية» متى ما بغيت."),
            ),
        )
    }

    /** Switches tab: the sub-screens of the old tab are dropped. */
    private fun show(fragment: Fragment) {
        val fm = supportFragmentManager
        if (fm.backStackEntryCount > 0) {
            fm.popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        fm.beginTransaction()
            .setCustomAnimations(R.anim.tab_enter, R.anim.tab_exit)
            .replace(R.id.content, fragment)
            .commit()
    }

    /** Opens a screen inside the current tab (e.g. alerts from settings); back returns. */
    fun push(fragment: Fragment) {
        fragment.arguments = (fragment.arguments ?: Bundle()).apply { putBoolean(ARG_SUB, true) }
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(R.anim.sub_enter, R.anim.sub_exit, R.anim.sub_pop_enter, R.anim.sub_pop_exit)
            .replace(R.id.content, fragment)
            .addToBackStack(null)
            .commit()
    }

    /** Switches to a main tab from inside the app (e.g. the alerts card on the times screen). */
    fun openTab(id: Int) {
        nav.selectedItemId = id
    }

    /** The button the screen took last ([onKeyDown]). */
    private var heldKey = 0

    /** The screen on show may use the volume buttons (the adhkar counter). */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        // While the adhan sounds, a volume button stops it first (the adhkar counter included).
        if (AdhanService.playing && AlertPrefs.volumeStops(this) &&
            (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            AdhanService.stop(this)
            heldKey = keyCode  // still held, it does nothing more
            return true
        }
        val handler = supportFragmentManager.findFragmentById(R.id.content) as? KeyHandler
        // A held button is one press for the screen (a count, a page), not one with every repeat.
        if (event.repeatCount > 0 && keyCode == heldKey) return true
        heldKey = if (handler != null && handler.onKey(keyCode)) keyCode else 0
        if (heldKey != 0) return true
        if (keyboardShortcut(keyCode, event, handler)) return true
        return super.onKeyDown(keyCode, event)
    }

    /**
     * Space is the screen's (play / pause, count) even while a button holds the keyboard focus,
     * which would take it as a press; Enter still presses the focused button.
     */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_SPACE && event.hasNoModifiers() &&
            currentFocus !is android.widget.EditText
        ) {
            val handler = supportFragmentManager.findFragmentById(R.id.content) as? KeyHandler
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                // Decided on the first press only: its repeats and release follow it either way.
                if (event.repeatCount == 0) spaceTaken = handler?.onKeyboardKey(event.keyCode, event) == true
                if (spaceTaken) return true
            } else if (event.action == android.view.KeyEvent.ACTION_UP && spaceTaken) {
                // Its release too, so the focused button never sees half a press.
                spaceTaken = false
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /** The last Space press went to the screen (its release goes there too). */
    private var spaceTaken = false

    /**
     * A physical keyboard (an open fold, a tablet, a Chromebook): Ctrl+1…5 the tabs, Ctrl+, the
     * settings, Ctrl+/ the list of shortcuts, Esc back; then the screen's own keys.
     */
    private fun keyboardShortcut(keyCode: Int, event: android.view.KeyEvent, handler: KeyHandler?): Boolean {
        val ctrl = event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
        if (ctrl) {
            val tab = keyCode - android.view.KeyEvent.KEYCODE_1
            if (tab in 0 until nav.menu.size()) {
                tourOpenTab(nav.menu.getItem(tab).itemId)
                return true
            }
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_COMMA -> {
                    openSettings()
                    return true
                }
                android.view.KeyEvent.KEYCODE_SLASH -> {
                    requestShowKeyboardShortcuts()
                    return true
                }
            }
        }
        if (keyCode == android.view.KeyEvent.KEYCODE_ESCAPE && event.hasNoModifiers()) {
            // Held down, it goes back once (its repeats would leave the app).
            if (event.repeatCount == 0) onBackPressedDispatcher.onBackPressed()
            return true
        }
        // Typing in a field: its keys are its own.
        if (currentFocus is android.widget.EditText) return false
        // A plain Space was offered to the screen already (dispatchKeyEvent).
        if (keyCode == android.view.KeyEvent.KEYCODE_SPACE && event.hasNoModifiers()) return false
        return handler?.onKeyboardKey(keyCode, event) == true
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>, menu: android.view.Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        val ctrl = android.view.KeyEvent.META_CTRL_ON
        val items = (0 until nav.menu.size()).map {
            android.view.KeyboardShortcutInfo(nav.menu.getItem(it).title, android.view.KeyEvent.KEYCODE_1 + it, ctrl)
        } + listOf(
            android.view.KeyboardShortcutInfo(t("الإعدادات"), android.view.KeyEvent.KEYCODE_COMMA, ctrl),
            android.view.KeyboardShortcutInfo(t("رجوع"), android.view.KeyEvent.KEYCODE_ESCAPE, 0),
            android.view.KeyboardShortcutInfo(t("اختصارات لوحة المفاتيح"), android.view.KeyEvent.KEYCODE_SLASH, ctrl),
        )
        data.add(android.view.KeyboardShortcutGroup(t("التنقل"), items))
        (supportFragmentManager.findFragmentById(R.id.content) as? KeyHandler)?.keyboardShortcuts()?.let(data::add)
    }

    /** Saves the change everywhere: current screen and every widget. */
    fun onSettingsChanged() {
        (supportFragmentManager.findFragmentById(R.id.content) as? Refreshable)?.refresh()
        PrayerWidgetProvider.timesChanged(this)
        AlertScheduler.scheduleNext(this)  // new city → new times
    }

    /** What waits for the place ([withCity]), and until when: an abandoned search never acts later. */
    private var afterPlace: (() -> Unit)? = null
    private var afterPlaceUntil = 0L

    /** Runs [then] with the user's own city: now if one was chosen, else once one is ([title]: the picker's). */
    fun withCity(title: String, then: () -> Unit) {
        if (AppPrefs.hasChosenLocation(this)) return then()
        CityPicker.show(this, title) {
            afterPlace = then
            afterPlaceUntil = android.os.SystemClock.elapsedRealtime() + 2 * 60_000L
        }
    }

    /**
     * Alerts are on but there is no city (a restored copy comes without the place): asked for, once
     * each time the app starts, when nothing else is on screen.
     */
    private fun askMissingPlace() {
        if (placeAsked || isFinishing || !hasWindowFocus() || CoachTour.isRunning() || GuideFragment.shouldShow(this)) return
        if (AppPrefs.hasChosenLocation(this)) return
        if (!AlertScheduler.followsPlace(this)) return
        placeAsked = true
        withCity(t("اختر مدينتك لتأتي التنبيهات في أوقاتها")) {}
    }

    /** The window has the focus again whenever a dialog or the permission sheet over it is gone. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // A moment later: one dialog may be opening the next.
        if (hasFocus && !placeAsked) window.decorView.postDelayed({ askMissingPlace() }, 400)
    }

    private fun placeReady() {
        val then = afterPlace ?: return
        afterPlace = null
        if (android.os.SystemClock.elapsedRealtime() < afterPlaceUntil) then()
    }

    /**
     * Switches the adhan on, with everything it needs, in order: a city, the notification
     * permission, then exact alarms. The one way to do it (the alerts tab, the first run, the
     * assistant's commands), so it is never «on» without being able to sound.
     */
    fun turnOnAdhan() = turnOnAlert { AlertPrefs.setEnabled(this, true) }

    /** Saves an alert that follows the times switched on ([save]), once all that is there. */
    fun turnOnAlert(save: () -> Unit) = withCity(t("اختر مدينتك لتأتي التنبيهات في أوقاتها")) { notifyThen(save) }

    private fun notifyThen(save: () -> Unit) = requestNotifications { granted ->
        // Before Android 13 there is nothing to ask, but they can still be off in the phone's settings.
        if (granted && Notifier.canNotify(this)) {
            save()
            askExactAlarms()
        } else {
            toast(t("لازم تسمح للتطبيق بالإشعارات"))
            openNotificationSettings()
        }
        AlertScheduler.scheduleNext(this)
        refreshShown()
    }

    fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
        } else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        runCatching { startActivity(intent) }.onFailure { toast(t("تعذّر فتح الإعدادات")) }
    }

    /** Alerts on time need «exact alarms», which Android 14+ leaves to the user: asked once here. */
    fun askExactAlarms() {
        if (UpdateScheduler.canExact(this)) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(t("حتى يجي الأذان في وقته بالضبط"))
            .setMessage(exactAlarmWarning())
            .setPositiveButton(t("السماح")) { _, _ -> openExactAlarmSettings() }
            .setNegativeButton(t("لاحقاً"), null)
            .show()
    }

    fun openExactAlarmSettings() {
        runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }.onFailure { toast(t("تعذّر فتح الإعدادات")) }
    }

    fun exactAlarmWarning() =
        t("قد تتأخر التنبيهات حتى ساعة في الظروف العادية، وقد يزيد التأخير مع توفير البطارية.")

    fun setCity(city: City) {
        // A location still being found (e.g. the quiet check on opening) must not replace the
        // city just chosen: its request ends here, and a name looked up for it is dropped.
        stopLocationRequest()
        quietLocation = false
        locationGen++
        AppPrefs.setLocation(this, city.name, city.lat, city.lng, city.zone)
        onSettingsChanged()
        placeReady()
    }

    // ---- current location ----

    private fun hasFineLocation() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun useCurrentLocation() {
        quietLocation = false
        if (hasFineLocation()) {
            fetchLocation()
        } else {
            locationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
    }

    /** The location request in progress (cancelled when a fallback starts and when the screen goes). */
    private var locationCancel: CancellationSignal? = null
    private var locationTimeout: Runnable? = null

    private fun stopLocationRequest() {
        locationCancel?.cancel()
        locationCancel = null
        locationTimeout?.let { window.decorView.removeCallbacks(it) }
        locationTimeout = null
    }

    override fun onDestroy() {
        stopLocationRequest()
        super.onDestroy()
    }

    /**
     * Finds where the phone is, quickly: prayer times hardly move with a few hundred metres (well
     * under a second), so a satellite-exact fix is not worth waiting for. A recent known fix is
     * used at once; otherwise the fused provider (Wi-Fi, cell towers and GPS together, Android 12+)
     * or the network answers in a second or two, and GPS is only the last resort (indoors it may
     * never answer). Called once permission is granted.
     */
    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        fetchGen = locationGen
        val lm = getSystemService(LocationManager::class.java)
        val fine = hasFineLocation()
        val known = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            addAll(listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER))
        }
        val last = known
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && isFresh(System.currentTimeMillis(), last.time, if (last.hasAccuracy()) last.accuracy else null)) {
            applyLocation(last)
            return
        }
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in lm.allProviders &&
                runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
            ) add(LocationManager.FUSED_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
            if (fine && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
        }
        if (providers.isEmpty()) {
            if (last != null && lastIsUsable(System.currentTimeMillis(), last)) applyLocation(last)
            else say(t("فعّل خدمة الموقع (GPS) أولاً"))
            return
        }
        say(t("جارٍ تحديد موقعك…"))
        requestFrom(lm, providers, 0, last)
    }

    /** Asks [providers] in turn; when the last one fails or times out, a usable last fix or a message. */
    @SuppressLint("MissingPermission")  // only reached from fetchLocation(), after permission
    private fun requestFrom(lm: LocationManager, providers: List<String>, i: Int, last: Location?) {
        stopLocationRequest()
        if (i >= providers.size) {
            if (last != null && lastIsUsable(System.currentTimeMillis(), last)) applyLocation(last)
            else say(t("تعذّر تحديد الموقع، جرّب في مكان مفتوح أو اختر مدينتك"))
            quietLocation = false
            return
        }
        val provider = providers[i]
        val cancel = CancellationSignal()
        var answered = false
        val timeout = Runnable {
            if (answered || isDestroyed) return@Runnable
            answered = true
            requestFrom(lm, providers, i + 1, last)  // e.g. no GPS fix indoors: try the network
        }
        locationCancel = cancel
        locationTimeout = timeout
        window.decorView.postDelayed(timeout, if (provider == LocationManager.GPS_PROVIDER) 20_000L else 8_000L)
        LocationManagerCompat.getCurrentLocation(
            lm, provider, cancel, ContextCompat.getMainExecutor(this),
        ) { loc: Location? ->
            if (answered || isDestroyed || isFinishing) return@getCurrentLocation
            answered = true
            if (loc != null) {
                stopLocationRequest()
                applyLocation(loc)
            } else {
                requestFrom(lm, providers, i + 1, last)
            }
        }
    }

    private fun applyLocation(loc: Location) {
        val quiet = quietLocation
        quietLocation = false
        // A city was chosen by hand since this lookup began: it stays.
        if (fetchGen != locationGen) return
        // The default city is not one the user has: near it too, the place found is saved.
        val home = AppPrefs.location(this).takeIf { AppPrefs.hasChosenLocation(this) }
        if (quiet && home != null && !AutoLocation.moved(home, loc.latitude, loc.longitude)) return
        val gen = locationGen
        // Arrived in the travel city: the city left behind takes its place, as a tap on the widget does.
        if (home != null && arrivedAt(AppPrefs.travel(this), home, loc.latitude, loc.longitude)) {
            AppPrefs.setTravel(this, AppPrefs.homeCity(this))
        }
        // The times follow the new place at once; the place's name (looked up online) comes after.
        AppPrefs.setLocation(this, t("موقعي"), loc.latitude, loc.longitude, null)
        onSettingsChanged()
        placeReady()
        thread {
            val name = cityName(loc)
            runOnUiThread {
                // The name is kept even if this activity was recreated meanwhile.
                val app = applicationContext
                val here = AppPrefs.location(app)
                val named = name != null && here.lat == loc.latitude && here.lng == loc.longitude
                if (name != null && named) AppPrefs.setLocation(app, name, loc.latitude, loc.longitude, null)
                if (isDestroyed || gen != locationGen) return@runOnUiThread
                if (named) onSettingsChanged()
                val shown = name ?: t("موقعي")
                toast(if (quiet) t("تم تحديث الموقع: {0}", shown) else t("تم تحديد الموقع: {0}", shown))
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun cityName(loc: Location): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(this, L.locale)
            .getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
        a?.subLocality ?: a?.locality ?: a?.subAdminArea ?: a?.adminArea
    }.getOrNull()

    /** A recitation sounds or a reciter downloads: a restart would stop it. */
    fun busyWork() = QuranPlaybackService.busy || ReciterDownloads.state?.running == true

    /**
     * A new language needs the app started again (texts are read once at start). Over a running
     * recitation or download the user chooses: now (it stops), or later (once it has ended).
     */
    /** [then]: a command to carry out once it is open again ([CommandRunner]); [kept]: what to do when it isn't restarted now. */
    fun changeLanguage(choice: Int, then: String? = null, kept: () -> Unit = {}) {
        // A recitation paused long ago is asked about too (a restart would end it).
        if (!busyWork() && !QuranPlaybackService.loaded) {
            L.setPendingLanguage(this, null)
            L.setLanguage(this, choice)
            restartApp(then)
            return
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(t("تغيير اللغة يعيد فتح التطبيق"))
            .setMessage(t("إعادة الفتح توقف التلاوة أو التحميل الجاري. تقدر تعيد الفتح الآن، أو تتغيّر اللغة لما ترجع للتطبيق بعد ما ينتهي."))
            .setPositiveButton(t("أعد الفتح الآن")) { _, _ ->
                L.setPendingLanguage(this, null)
                L.setLanguage(this, choice)
                restartApp(then)
            }
            .setNegativeButton(t("لاحقًا")) { _, _ ->
                L.setPendingLanguage(this, choice)
                // Just answered: coming back over the same paused recitation doesn't ask again.
                pausedLanguageAsked = true
                kept()
            }
            // Closed without an answer: the language stays, the rest of the command is still carried out.
            .setOnCancelListener { kept() }
            .show()
    }

    /**
     * Starts the app again from scratch, so every text is read again in the new language.
     * [asked]: the page or command it was being opened for.
     */
    fun restartApp(command: String? = null, asked: Intent? = null) {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (asked != null) intent.setAction(asked.action).putExtras(asked)
        if (command != null) intent.putExtra(EXTRA_COMMAND, command)
        startActivity(intent)
        PrayerWidgetProvider.updateAllNow(this)  // drawn before the process ends
        Runtime.getRuntime().exit(0)
    }

    fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        /** The pending language was offered over a paused recitation once in this run of the app. */
        private var pausedLanguageAsked = false

        /** The missing city was asked for once in this run of the app ([askMissingPlace]). */
        private var placeAsked = false

        /**
         * A last known fix still worth using when no new one comes: from the last day and within
         * 10 km (prayer times barely change over that distance).
         */
        fun lastIsUsable(now: Long, loc: Location) = lastIsUsable(now, loc.time, if (loc.hasAccuracy()) loc.accuracy else null)

        fun lastIsUsable(now: Long, time: Long, accuracy: Float?) =
            now - time in 0..24 * 3_600_000L && (accuracy == null || accuracy <= 10_000f)

        /**
         * A known fix good enough to use without asking again: from the last half hour and within
         * 2 km (a prayer time moves only a few seconds over that).
         */
        fun isFresh(now: Long, time: Long, accuracy: Float?) =
            now - time in 0..30 * 60_000L && (accuracy == null || accuracy <= 2_000f)

        /** The phone is now in the [travel] city, and [home] is another one. */
        internal fun arrivedAt(travel: LocationInfo?, home: LocationInfo, lat: Double, lng: Double): Boolean {
            fun same(c: LocationInfo) = TimeAdjust.distanceKm(c.lat, c.lng, lat, lng) <= TimeAdjust.SAME_CITY_KM
            return travel != null && same(travel) && !same(home)
        }

        const val EXTRA_TAB = "tab"
        /** A [Commands] link's part after `#`, passed on by [CommandActivity]. */
        const val EXTRA_COMMAND = "command"
        /** With [TAB_SUNAN]: the group to open the sunan page at (the Friday widget's «سنن الجمعة»). */
        const val EXTRA_SUNAN_GROUP = "sunan_group"
        /** The home page itself; an intent with no tab leaves the screen that was open. */
        const val TAB_HOME = "home"
        const val TAB_QURAN = "quran"
        const val TAB_ADHKAR = "adhkar"
        const val TAB_WAKE = "adhkar_wake"
        /** «أذكار الصباح والمساء», for their two reminders. */
        const val TAB_DAY_ADHKAR = "adhkar_day"
        const val TAB_KAHF = "kahf"
        const val TAB_WIRD = "wird"
        /** The reading options at the khatma plan. */
        const val TAB_PLAN = "plan"
        const val TAB_HIFZ = "hifz"
        const val TAB_SUNAN = "sunan"
        const val TAB_QIBLA = "qibla"
        const val TAB_TASBIH = "tasbih"
        const val ARG_SUB = "sub"
    }
}

/** A screen's toolbar gets a back arrow when it was opened with [MainActivity.push]. */
fun Fragment.backOnToolbar(toolbar: com.google.android.material.appbar.MaterialToolbar) {
    if (arguments?.getBoolean(MainActivity.ARG_SUB) != true) return
    toolbar.setNavigationIcon(R.drawable.ic_arrow_back)
    toolbar.setNavigationContentDescription(t("رجوع"))
    toolbar.setNavigationOnClickListener { parentFragmentManager.popBackStack() }
}

/**
 * The title gets a back arrow on a screen opened with [MainActivity.push]; it goes back.
 */
fun Fragment.backOnTitle(title: android.widget.TextView) {
    val sub = arguments?.getBoolean(MainActivity.ARG_SUB) == true
    // The tabs (widgets, alerts, settings) have no arrow (the user, 2026-12-03).
    if (!sub) return
    val ctx = requireContext()
    title.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_arrow_back, 0, 0, 0)
    title.compoundDrawablePadding = (12 * resources.displayMetrics.density).toInt()
    title.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.on_surface))
    title.gravity = android.view.Gravity.CENTER_VERTICAL
    title.contentDescription = t("رجوع، {0}", title.text)
    title.setOnClickListener { parentFragmentManager.popBackStack() }
}

/** A sheet's title with a back arrow that closes the sheet. */
fun android.widget.TextView.backClosing(dialog: android.app.Dialog) {
    setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_arrow_back, 0, 0, 0)
    compoundDrawablePadding = (12 * resources.displayMetrics.density).toInt()
    compoundDrawableTintList = android.content.res.ColorStateList.valueOf(context.getColor(R.color.on_surface))
    gravity = android.view.Gravity.CENTER_VERTICAL
    contentDescription = t("رجوع، {0}", text)
    setOnClickListener { dialog.dismiss() }
}

/** The first TextView below this view whose text is exactly [text] (the tour finds rows by title). */
fun View.findText(text: String): TextView? {
    if (this is TextView && this.text?.toString() == text) return this
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).findText(text)?.let { return it }
    return null
}

/** The first view of [type] below this view, itself included. */
fun View.findFirst(type: Class<out View>): View? {
    if (type.isInstance(this)) return this
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).findFirst(type)?.let { return it }
    return null
}

/** Each tab's height in the navigation rail on wide screens. */

/** The keyboard keys that count one on the adhkar and tasbih counters. */
val COUNT_KEYS = intArrayOf(android.view.KeyEvent.KEYCODE_SPACE, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)

/** The height of one tab on the side rail. */
private const val RAIL_ITEM_DP = 62

/** The counters' group in the shortcuts list, under [title]. */
fun countShortcuts(title: String) = android.view.KeyboardShortcutGroup(title, listOf(
    android.view.KeyboardShortcutInfo(t("عدّ مرة"), android.view.KeyEvent.KEYCODE_SPACE, 0),
    android.view.KeyboardShortcutInfo(t("عدّ مرة"), android.view.KeyEvent.KEYCODE_ENTER, 0),
))

/** A screen that handles hardware keys itself; returns true when it used the key. */
interface KeyHandler {
    fun onKey(keyCode: Int): Boolean = false

    /** A key from a physical keyboard, not taken by a text field or the app's own shortcuts. */
    fun onKeyboardKey(keyCode: Int, event: android.view.KeyEvent): Boolean = false

    /** This screen's own group in the keyboard shortcuts list (Ctrl+/ or Meta+/). */
    fun keyboardShortcuts(): android.view.KeyboardShortcutGroup? = null
}
