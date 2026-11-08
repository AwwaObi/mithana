package com.adhan.widget

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * A quick-settings tile that turns «quiet the phone during the prayer» on or off without opening
 * the app (the same switch as in the alerts screen).
 */
class SilenceTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        show()
    }

    override fun onClick() {
        super.onClick()
        Silencer.setEnabled(this, !Silencer.enabled(this))
        AlertScheduler.scheduleNext(this)  // also gives the sound back when turned off mid-prayer
        show()
    }

    private fun show() {
        val tile = qsTile ?: return
        val on = Silencer.enabled(this)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = t("تصميت الصلاة")
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (on) t("مفعّل") else t("موقوف")
        tile.icon = Icon.createWithResource(this, R.drawable.ic_bell_off)
        tile.updateTile()
    }
}
