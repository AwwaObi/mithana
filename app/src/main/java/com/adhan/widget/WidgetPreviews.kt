package com.adhan.widget

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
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

    /** [rv] as views for [parent], looking as [style] does on the home screen: its digits, font, sizes and text outline. */
    fun views(ctx: Context, rv: RemoteViews, style: WidgetStyle, parent: ViewGroup): View {
        val v = rv.apply(ctx.applicationContext, parent)
        WidgetRenderer.matchCountdownDigits(v, style.digits)
        WidgetRenderer.applyMithanaFont(ctx, v, style)
        keepSizes(v)
        return WidgetOutline.Frame(ctx).apply {
            this.style = style
            addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    /** The widget keeps its own text sizes, whatever the app's font asks of the app's screens ([AppFonts.enlargeTexts]). */
    private fun keepSizes(v: View) {
        if (v is TextView) v.setTag(R.id.tag_font_scaled, true)
        if (v is ViewGroup) for (i in 0 until v.childCount) keepSizes(v.getChildAt(i))
    }
}
