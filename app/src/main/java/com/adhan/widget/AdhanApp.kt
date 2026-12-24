package com.adhan.widget

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate

internal fun Context.isDarkAppearance(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

class AdhanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before the first unlock only the ":locked" process runs ([LockedAlerts]); the settings
        // can't be read yet, so nothing is set up.
        if (!LockedAlerts.unlocked(this)) return
        // A language left for later (a recitation or download was running): it applies now.
        L.applyPendingLanguage(this)
        L.tellLayouts(this)
        L.init(this)
        Cities.loadWorld(this)
        Hijri.load(this)
        applyTheme(AppPrefs.theme(this))
        night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        ready = true
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, state: android.os.Bundle?) { activities++ }
            override fun onActivityDestroyed(a: Activity) { activities-- }
            override fun onActivityStarted(a: Activity) = Unit
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivityStopped(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, state: android.os.Bundle) = Unit
        })
        // Started in another language than the widgets were last drawn in: they follow at once.
        val drawn = getSharedPreferences("widgets_drawn", Context.MODE_PRIVATE)
        if (drawn.getString("lang", null) != L.lang) {
            drawn.edit().putString("lang", L.lang).apply()
            PrayerWidgetProvider.timesChanged(this)
        }
    }

    private var night = 0

    /** onCreate set the app up (not so in the ":locked" process before the first unlock). */
    private var ready = false

    /** The phone switched light/dark: widgets that follow it are redrawn. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Not set up (the ":locked" process before unlock): the widgets' settings can't be read.
        if (!ready) return
        val now = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (now != night) {
            night = now
            PrayerWidgetProvider.updateAll(this)
            KhatmaPageWidget.refresh(this)
        }
        // The app's language changed in Android's own settings: no broadcast reaches the manifest's
        // receivers for that, only this. With something of the app open, its screens do the restart.
        if (idle && L.outdated(this)) Thread { startAgain(this) }.start()
    }

    companion object {
        /**
         * Ends the app (nothing of it is open or playing, see [idle]) so it starts again in the new
         * language, with the alerts' alarms (which live outside it) and a widgets' redraw set first.
         */
        fun startAgain(ctx: Context) {
            runCatching { AlertScheduler.scheduleNext(ctx) }
            UpdateScheduler.soon(ctx)
            Runtime.getRuntime().exit(0)
        }

        /** Screens of the app that exist now, open or behind other apps. */
        private var activities = 0

        /** Nothing of the app is open, sounding or playing. */
        val idle: Boolean get() = activities == 0 && !AdhanService.playing && !QuranPlaybackService.loaded && !QuranPlaybackService.busy &&
                ReciterDownloads.state?.running != true

        fun applyDarkAccent(activity: Activity) {
            val overlay = if (activity.isDarkAppearance()) {
                when (AppPrefs.darkStyle(activity)) {
                    AppPrefs.DARK_GOLD -> R.style.ThemeOverlay_Adhan_DarkGold
                    AppPrefs.DARK_NAVY -> R.style.ThemeOverlay_Adhan_DarkNavy
                    else -> 0
                }
            } else {
                if (AppPrefs.lightStyle(activity) == AppPrefs.LIGHT_IVORY) R.style.ThemeOverlay_Adhan_LightIvory else 0
            }
            if (overlay != 0) activity.theme.applyStyle(overlay, true)
        }

        fun applyTheme(theme: Int) {
            AppCompatDelegate.setDefaultNightMode(
                when (theme) {
                    AppPrefs.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    AppPrefs.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                },
            )
        }
    }
}
