package com.adhan.widget

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.TextViewCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.concurrent.thread

/** The app's own font (a [FontCatalog] key or [SYSTEM]), applied as a theme overlay. */
object AppFonts {
    const val SYSTEM = "system"
    private const val DEFAULT = "plex"

    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    fun key(ctx: Context): String = sp(ctx).getString("appFont", DEFAULT) ?: DEFAULT
    fun setKey(ctx: Context, key: String) = sp(ctx).edit().putString("appFont", key).apply()

    fun label(key: String): String =
        if (key == SYSTEM || key.isEmpty()) t("خط الجوال") else FontCatalog.byKey(key)?.label ?: t("بلكس")

    /** Fonts drawn small inside their em box, enlarged so they read like the others. */
    private val SCALE = mapOf("almadinah" to 1.4f)

    /**
     * For a font drawn small: every text in [root] is enlarged once, as it appears (fragments,
     * lists and rows built in code included).
     */
    /** [sp] in the font in use, for a view that sizes its own text; it is left out of [enlargeTexts]. */
    fun ownSize(v: View, sp: Float): Float {
        v.setTag(R.id.tag_font_scaled, true)
        return sp * (scale ?: 1f)
    }

    fun enlargeTexts(root: View) {
        // The window is kept when the screen is made again (a font change): one listener per
        // window, reading the font in use each time, and gone once that font isn't enlarged.
        if (root.getTag(R.id.tag_font_scaled) != null) return
        if (scale == null) return
        fun walk(v: View, scale: Float) {
            if (v is TextView && v.getTag(R.id.tag_font_scaled) == null) {
                v.setTag(R.id.tag_font_scaled, true)
                if (TextViewCompat.getAutoSizeTextType(v) == TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE) {
                    v.setTextSize(TypedValue.COMPLEX_UNIT_PX, v.textSize * scale)
                } else {
                    // A text that fits itself: its whole range enlarged.
                    TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        v,
                        (TextViewCompat.getAutoSizeMinTextSize(v) * scale).toInt(),
                        (TextViewCompat.getAutoSizeMaxTextSize(v) * scale).toInt(),
                        1, TypedValue.COMPLEX_UNIT_PX,
                    )
                }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), scale)
        }
        val listener = object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                val now = scale
                if (now == null) {
                    root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    root.setTag(R.id.tag_font_scaled, null)
                } else {
                    walk(root, now)
                }
            }
        }
        root.setTag(R.id.tag_font_scaled, listener)
        walk(root, scale ?: return)
        root.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    /** The enlargement for the chosen font, read once (changing the font restarts the app). */
    private var scale: Float? = null

    /** Call at the start of an activity's onCreate, before its views are made. */
    fun applyTo(activity: Activity) {
        val key = key(activity)
        val overlay = when {
            key == SYSTEM -> R.style.FontOverlay_system
            // «خط المدينة» has its own Latin font for the left-to-right languages.
            key == "almadinah" && !L.rtl -> R.style.FontOverlay_almadinah_latin
            else -> FontCatalog.byKey(key)?.overlay
        }
        activity.theme.applyStyle(overlay ?: R.style.FontOverlay_plex, true)
        // The Kufi headings go with the default font in Arabic; a chosen font styles headings too.
        if (key != DEFAULT || L.lang != "ar") activity.theme.applyStyle(R.style.FontOverlay_HeadingFollowsApp, true)
        // The Latin companion of «خط المدينة» has ordinary proportions.
        scale = SCALE[key]?.takeIf { L.rtl }
    }

    /**
     * A list of fonts, each written in itself. [followApp] adds a first "same as the app" choice
     * (saved as "") for widgets.
     */
    fun pick(activity: Activity, current: String, title: String, followApp: Boolean = false, onPick: (String) -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        lateinit var dialog: AlertDialog
        val appKey = key(activity)
        val options = buildList {
            if (followApp) add(Triple("", t("مثل خط التطبيق ({0})", label(appKey)), FontCatalog.byKey(appKey)))
            add(Triple(SYSTEM, t("خط الجوال"), null))
            FontCatalog.all.forEach { add(Triple(it.key, it.label, it)) }
        }
        val rows = options.map { (key, label, font) ->
            val selected = key == current
            val name = TextView(activity).apply {
                text = label
                textSize = 13f
                setTextColor(activity.getColor(if (selected) R.color.primary else R.color.on_surface_variant))
            }
            val sample = TextView(activity).apply {
                text = t("المغرب ٥:١٩ · بسم الله")
                textSize = 22f
                setTextColor(activity.getColor(R.color.on_surface))
                if (font == null) typeface = Typeface.DEFAULT
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.START
                setPadding(dp(24), dp(10), dp(24), dp(10))
                if (selected) setBackgroundColor(activity.getColor(R.color.primary_container))
                isClickable = true
                isFocusable = true
                foreground = activity.getDrawable(android.R.drawable.list_selector_background)
                addView(name)
                addView(sample)
                setOnClickListener {
                    dialog.dismiss()
                    onPick(key)
                }
            }
            list.addView(row)
            Triple(font, name, sample)
        }
        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(ScrollView(activity).apply { addView(list) })
            .setNegativeButton(t("إغلاق"), null)
            .show()
        // Loading 30 fonts takes a moment; show the list at once and restyle it as they arrive.
        thread {
            rows.forEach { (font, name, sample) ->
                if (font == null) return@forEach
                val tf = runCatching { ResourcesCompat.getFont(activity, font.font) }.getOrNull() ?: return@forEach
                activity.runOnUiThread {
                    sample.typeface = tf
                    name.typeface = tf
                }
            }
        }
    }
}
