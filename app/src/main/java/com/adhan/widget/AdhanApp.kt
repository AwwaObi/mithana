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
        L.init(this)
        Cities.loadWorld(this)
        Hijri.load(this)
        applyTheme(AppPrefs.theme(this))
        night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    }

    private var night = 0

    /** The phone switched light/dark: widgets that follow it are redrawn. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val now = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (now != night) {
            night = now
            PrayerWidgetProvider.updateAll(this)
        }
    }

    companion object {
        fun applyDarkAccent(activity: Activity) {
            if (activity.isDarkAppearance() && AppPrefs.darkGold(activity)) {
                activity.theme.applyStyle(R.style.ThemeOverlay_Adhan_DarkGold, true)
            }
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
