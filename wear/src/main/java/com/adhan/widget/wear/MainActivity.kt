package com.adhan.widget.wear

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { WearAlerts.reportReady(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        Sync.pull(this)
        WearAlerts.refreshAll(this)
        // Asked whether or not alerts are on yet: the settings may arrive later, in the background.
        if (Build.VERSION.SDK_INT >= 33 && !WearAlerts.canNotify(this)) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { WearApp(::openExactAlarmSettings, onClose = ::finish) }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
    }
}

/** Three views of today's times, one under the other (swipe up or turn the crown). */
@Composable
fun WearApp(onAllowExact: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Settings synced while the app is open, or permission given in Settings: read them again.
    var version by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { version++; now = System.currentTimeMillis() }
    // Move on at each minute so the next prayer and the faded ones stay right.
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
            version++
        }
    }
    val day = remember(now / 60_000, version) { DayTimes.at(now, WearSettings.place(ctx)) }
    val note = remember(version) {
        when {
            !WearSettings.synced(ctx) -> Note(ctx.getString(R.string.open_phone), null)
            WearSettings.anyAlert(ctx) && !WearAlerts.canExact(ctx) -> Note(ctx.getString(R.string.allow_exact), onAllowExact)
            else -> null
        }
    }
    // Swipe right to close from every screen (WO-V3). The star screen's pager passes the swipe on
    // here on its first page and from the left edge on any page; the system can't see it there.
    AppScaffold(timeText = {}) {
        BasicSwipeToDismissBox(onDismissed = onClose) { isBackground ->
            if (!isBackground) {
                val pager = rememberPagerState(pageCount = { 3 })
                VerticalPager(state = pager) { page ->
                    when (page) {
                        0 -> StarScreen(day, note)
                        1 -> ListScreen(day)
                        else -> GridScreen(day)
                    }
                }
            }
        }
    }
}

/** A short line under the star: something the user should do (tap to do it, when [onTap] is set). */
class Note(val text: String, val onTap: (() -> Unit)?)
