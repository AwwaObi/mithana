package com.adhan.widget

import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import java.util.concurrent.Executors

/**
 * The widgets shown inside the app (the Widgets tab, the gallery), drawn off the main thread one
 * after another: a widget's pictures take long enough to hold a screen up.
 */
internal object WidgetPreviews {
    private val drawer = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /**
     * Runs [build] in the background, then [show] on the main thread with what it made (null when it
     * failed). Neither runs once [wanted] is false: the screen is gone, or it asked for newer ones.
     */
    fun draw(wanted: () -> Boolean, build: () -> RemoteViews, show: (RemoteViews?) -> Unit) = drawer.execute {
        if (wanted()) {
            val views = runCatching(build).onFailure { android.util.Log.w("WidgetPreviews", "not drawn", it) }.getOrNull()
            main.post { if (wanted()) show(views) }
        }
    }
}
