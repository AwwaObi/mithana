package com.adhan.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Adding a widget from inside the app: a design is chosen first (in the gallery), then one of the
 * sizes that design suits; the new widget gets that design as soon as it is on the home screen.
 */
object WidgetPin {
    /** One home-screen cell, in dp, on this phone (five columns across). */
    private fun cellDp(): Float {
        val c = android.content.res.Resources.getSystem().configuration
        return minOf(c.screenWidthDp, c.screenHeightDp).coerceAtLeast(320) / 5f
    }

    class Size(val cols: Int, val rows: Int, val note: String, val provider: Class<*>) {
        val cells get() = "$cols×$rows"
        /**
         * About the room a widget of this many cells has on this phone: the screen width shared by a
         * five-column home grid (the widest, so never more room than there is), less the padding.
         * The old fixed 70 dp a cell left the small sizes with almost no designs on today's phones.
         */
        val wDp get() = (cellDp() * cols - 16).toInt()
        val hDp get() = (cellDp() * rows - 16).toInt()
    }

    const val ACTION_PINNED = "com.adhan.widget.PINNED"
    const val EXTRA_LAYOUT = "layout"

    /** The home-screen sizes, grouped (one line, square, board). */
    fun groups(): Map<String, List<Size>> = linkedMapOf(
        t("سطر واحد") to listOf(
            Size(2, 1, t("الصلاة القادمة والعد"), PrayerWidgetMini::class.java),
            Size(4, 1, t("الأوقات في سطر"), PrayerWidgetStrip::class.java),
            Size(5, 1, t("سطر بعرض الشاشة"), PrayerWidgetBanner::class.java),
        ),
        t("مربع") to listOf(
            Size(2, 2, t("الصلاة القادمة"), PrayerWidgetSmall::class.java),
            Size(3, 3, t("نظرة كاملة"), PrayerWidgetSquare::class.java),
            Size(4, 4, t("عد تنازلي كبير"), PrayerWidgetLarge::class.java),
        ),
        t("لوحة") to listOf(
            Size(4, 2, t("كل الأوقات"), PrayerWidgetProvider::class.java),
            Size(5, 2, t("لوحة عريضة"), PrayerWidgetWide::class.java),
            Size(4, 3, t("مساحة أوسع"), PrayerWidgetBoard::class.java),
            Size(2, 4, t("عمود طويل"), PrayerWidgetTall::class.java),
        ),
        t("بعرض الشاشة") to listOf(
            Size(5, 3, t("لوحة كبيرة"), PrayerWidgetWide3::class.java),
            Size(5, 4, t("لوحة بعرض الشاشة"), PrayerWidgetWide4::class.java),
            Size(5, 5, t("شاشة كاملة"), PrayerWidgetFull::class.java),
        ),
    )

    /** Whether the launcher lets the app add a widget itself (Android 8+). */
    fun supported(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT >= 26 && AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported

    /** The sizes design [layout] suits, then the launcher's own «add» prompt for the one chosen. */
    fun chooseSize(activity: MainActivity, layout: Int, designName: String) {
        if (!supported(activity)) {
            activity.toast(t("اضغط مطولاً على الشاشة الرئيسية ← الأدوات ← الأذان"))
            return
        }
        val ctx: Context = activity
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        // As the home screen will draw it: inside the clear margin the widget keeps there.
        val base = WidgetStyle.forNew(ctx, layout)
        val fits = { s: Size -> WidgetRenderer.fitsOnHome(ctx, base, layout, s.wDp, s.hDp) }
        var dialog: androidx.appcompat.app.AlertDialog? = null
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        groups().forEach { (title, sizes) ->
            val ok = sizes.filter(fits)
            if (ok.isEmpty()) return@forEach
            content.addView(TextView(ctx).apply {
                text = title
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(ContextCompat.getColor(ctx, R.color.primary))
                setPadding(dp(12), dp(12), dp(12), dp(4))
            })
            ok.forEach { size ->
                content.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    background = ContextCompat.getDrawable(ctx, R.drawable.row_ripple)
                    setPadding(dp(16), 0, dp(12), 0)
                    contentDescription = "${size.cells} ${size.note}"
                    addView(TextView(ctx).apply {
                        text = "${WidgetsFragment.cells(size.cells)}  ${size.note}"
                        setTextAppearance(R.style.Text_BodyLarge)
                        setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(ImageView(ctx).apply {
                        setImageResource(R.drawable.ic_chevron)
                        imageTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(dp(18), dp(18)))
                    setOnClickListener {
                        pin(ctx, size, layout)
                        dialog?.dismiss()
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(1) })
            }
        }
        dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(t("مقاسات «{0}»", designName))
            .setMessage(t("المقاسات اللي يناسبها هذا التصميم. تقدر تكبّره أو تصغّره بعدين من الشاشة الرئيسية."))
            .setView(android.widget.ScrollView(ctx).apply { addView(content) })
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    /** The launcher's prompt; once placed, [PrayerWidgetProvider] gives the new widget [layout]. */
    fun pin(ctx: Context, size: Size, layout: Int) {
        if (android.os.Build.VERSION.SDK_INT < 26) return  // [chooseSize] checked [supported] first
        val callback = PendingIntent.getBroadcast(
            ctx, 40 + layout,
            Intent(ctx, PrayerWidgetProvider::class.java).setAction(ACTION_PINNED).putExtra(EXTRA_LAYOUT, layout),
            // Mutable: the launcher adds the new widget's id to it.
            PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
        )
        AppWidgetManager.getInstance(ctx).requestPinAppWidget(ComponentName(ctx, size.provider), null, callback)
    }
}
