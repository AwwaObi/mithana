package com.adhan.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.min

/** Widgets tab: add a widget, and a live preview + customize button for each one placed. */
class WidgetsFragment : Fragment(R.layout.fragment_widgets), Refreshable {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        backOnTitle(view.findViewById(R.id.screenTitle))
        view.findViewById<View>(R.id.btnAppSettings).setOnClickListener { (activity as? MainActivity)?.openSettings() }
        // Adding starts with the design (in the gallery), then its sizes.
        view.findViewById<MaterialButton>(R.id.btnAdd).setOnClickListener { (activity as? MainActivity)?.openGallery(pick = true) }
        view.findViewById<MaterialButton>(R.id.btnGallery).setOnClickListener {
            (activity as? MainActivity)?.push(WidgetShowcaseFragment())
        }
        view.findViewById<MaterialButton>(R.id.btnRoofa).setOnClickListener { openRoofaEditor() }
        // Also in the settings; kept here too, where widget trouble is noticed.
        view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swLegacy)
            .setOnCheckedChangeListener { _, enabled ->
                // refresh() sets the stored value: nothing to change then.
                if (enabled == AppPrefs.legacyWidgetCompatibility(requireContext())) return@setOnCheckedChangeListener
                AppPrefs.setLegacyWidgetCompatibility(requireContext(), enabled)
                PrayerWidgetProvider.updateAll(requireContext())
                refresh()
            }

        // What a tap on a widget opens, for all of them.
        val tapGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.cgWidgetTap)
        view.findViewById<MaterialButton>(R.id.btnWidgetTapHome).text = t("الصفحة الرئيسية")
        view.findViewById<MaterialButton>(R.id.btnWidgetTapCustomize).text = t("تخصيص الويدجت")
        val opensCustomization = AppPrefs.widgetTap(requireContext()) == AppPrefs.TAP_WIDGET
        tapGroup.check(if (opensCustomization) R.id.btnWidgetTapCustomize else R.id.btnWidgetTapHome)
        tapGroup.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                val ctx = requireContext()
                AppPrefs.setWidgetTap(ctx, if (id == R.id.btnWidgetTapCustomize) AppPrefs.TAP_WIDGET else AppPrefs.TAP_HOME)
                PrayerWidgetProvider.updateAll(ctx)
            }
        }

        val tips = view.findViewById<LinearLayout>(R.id.tips)
        listOf(
            R.drawable.ic_nav_widgets to t("لتغيير الحجم: اضغط مطوّلاً على الويدجت واسحب أطرافه، ويتغيّر الشكل تلقائياً حسب الحجم."),
            R.drawable.ic_palette to t("لتغيير الشكل: زر «تخصيص» هنا، أو اضغط مطوّلاً على الويدجت ثم «الإعدادات»."),
            R.drawable.ic_battery to t("حتى يتحدّث الويدجت في وقته: اجعل التطبيق «غير مقيّد» في إعدادات البطارية، وفي جوالات شاومي وهواوي وأوبو فعّل «التشغيل التلقائي»."),
        ).forEachIndexed { i, (icon, tip) ->
            tips.addView(TextView(requireContext()).apply {
                text = tip
                setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
                compoundDrawablePadding = dp(14)
                compoundDrawableTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(context, R.color.primary))
                gravity = android.view.Gravity.CENTER_VERTICAL
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(ContextCompat.getColor(context, R.color.on_surface))
                setPadding(0, if (i == 0) 0 else dp(12), 0, 0)
                setLineSpacing(0f, 1.15f)
            })
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun refresh() {
        val root = view ?: return
        val ctx = requireContext()
        val list = root.findViewById<LinearLayout>(R.id.list)
        list.removeAllViews()
        root.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swLegacy).isChecked =
            AppPrefs.legacyWidgetCompatibility(ctx)

        val ids = PrayerWidgetProvider.ids(ctx)
        root.findViewById<TextView>(R.id.listTitle).text =
            if (ids.isEmpty()) t("على شاشتك الرئيسية") else t("على شاشتك الرئيسية ({0})", ids.size)
        root.findViewById<View>(R.id.listEmpty).visibility = if (ids.isEmpty()) View.VISIBLE else View.GONE
        val mgr = AppWidgetManager.getInstance(ctx)
        val density = resources.displayMetrics.density
        // Card content width: screen minus page padding (16+16) and card padding (12+12).
        val availDp = resources.displayMetrics.widthPixels / density - 56

        ids.forEachIndexed { n, id ->
            val card = layoutInflater.inflate(R.layout.item_widget_card, list, false)
            val opts = mgr.getAppWidgetOptions(id)
            val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 330
            val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 150
            val style = WidgetStyle.load(ctx, id)

            // Render the real widget at its real size, then scale it to fit the card.
            val scale = min(1f, min((availDp - 24) / w, 220f / h))
            val preview = card.findViewById<FrameLayout>(R.id.preview)
            preview.layoutParams.height = ((h * scale + 32) * density).toInt()
            val rv = WidgetRenderer.build(ctx, style, w, h, WidgetStyle.imageFile(ctx, id), forHomeScreen = false)
            val v = rv.apply(ctx.applicationContext, preview)
            v.scaleX = scale
            v.scaleY = scale
            preview.addView(v, FrameLayout.LayoutParams(dp(w), dp(h), Gravity.CENTER))

            card.findViewById<TextView>(R.id.title).text = t("ويدجت {0}", n + 1)
            card.findViewById<TextView>(R.id.subtitle).text =
                (if (style.layout == WidgetStyle.LAYOUT_ROOFA) t("نقش · ") else "") +
                    "${WidgetRenderer.kindFor(style, w, h).label} · ${w}×${h} dp"
            card.findViewById<View>(R.id.btnCustomize).setOnClickListener {
                openConfig(id)
            }
            list.addView(card)
        }
    }

    /** Direct route to the Roofa editor, even for users who never opened a widget card. */
    private fun openRoofaEditor() {
        val ctx = requireContext()
        val ids = PrayerWidgetProvider.ids(ctx)
            .filter { WidgetStyle.load(ctx, it).layout == WidgetStyle.LAYOUT_ROOFA }
        when {
            ids.isEmpty() -> MaterialAlertDialogBuilder(ctx)
                .setTitle(t("تخصيص نقش"))
                .setMessage(
                    t("أضف ويدجت أولاً من زر «إضافة ويدجت»، ثم من تخصيص الويدجت اختر تخطيط «نقش».\n\n") +
                        t("بعدها هذا الزر يفتح لك إعدادات الساعة واليوم مباشرة."),
                )
                .setPositiveButton(t("فهمت"), null)
                .show()
            ids.size == 1 -> openConfig(ids.first(), roofa = true)
            else -> {
                val labels = ids.mapIndexed { i, _ -> t("ويدجت {0}", i + 1) }.toTypedArray()
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("أي ويدجت نقش تريد تخصيصه؟"))
                    .setItems(labels) { _, which -> openConfig(ids[which], roofa = true) }
                    .show()
            }
        }
    }

    /** [roofa]: open on Roofa's own settings. */
    private fun openConfig(id: Int, roofa: Boolean = false) {
        val ctx = requireContext()
        startActivity(
            Intent(ctx, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(WidgetConfigActivity.EXTRA_OPEN_ROOFA, roofa),
        )
    }

    /** One choice in the add-widget sheet. */
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        /** Keeps "4×1" left-to-right inside Arabic text (otherwise it shows as 1×4). */
        fun cells(s: String) = "\u2066$s\u2069"
    }
}
