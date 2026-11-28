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
        L.init(this)
        Cities.loadWorld(this)
        Hijri.load(this)
        applyTheme(AppPrefs.theme(this))
        night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        ready = true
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
        }
    }

    companion object {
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
