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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.min

/** Widgets tab: add a widget, and a live preview + customize button for each one placed. */
class WidgetsFragment : Fragment(R.layout.fragment_widgets), Refreshable, WidePage {
    override val pageDp get() = 1040

    /** The title row and frieze stay on top while the page scrolls (see [pinHeader]). */
    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        pinHeader(super.onCreateView(inflater, container, savedInstanceState) as android.widget.ScrollView, 2)


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        backOnTitle(view.findViewById(R.id.screenTitle))
        view.findViewById<View>(R.id.btnAppSettings).setOnClickListener { (activity as? MainActivity)?.openSettings() }
        view.findViewById<View>(R.id.btnAssistant).setOnClickListener { (activity as? MainActivity)?.let(AskAssistant::show) }
        // On a wide screen: the add button and the placed widgets over the whole width (the
        // widgets in columns of their own), the settings under them in two columns.
        listOf(R.id.addCard, R.id.listTitle, R.id.listEmpty, R.id.list, R.id.tapTitle, R.id.cgWidgetTap)
            .forEach { ColumnsLayout.span(view.findViewById<View>(it)) }
        if (WideScreen.isWide(view.context)) view.findViewById<View>(R.id.btnAdd).apply {
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { width = dp(360); gravity = Gravity.CENTER_HORIZONTAL }
        }
        view.findViewById<ColumnsLayout>(R.id.list).grid = true
        // Adding starts with the design (in the gallery), then its sizes.
        view.findViewById<MaterialButton>(R.id.btnAdd).setOnClickListener { (activity as? MainActivity)?.openGallery(pick = true) }
        view.findViewById<MaterialButton>(R.id.btnGallery).setOnClickListener {
            (activity as? MainActivity)?.push(WidgetShowcaseFragment())
        }
        view.findViewById<MaterialButton>(R.id.btnNaqsh).setOnClickListener { openNaqshEditor() }
        // Also in the settings; kept here too, where widget trouble is noticed.
        view.findViewById<TextView>(R.id.lblLegacyHint)?.let { InfoHints.fold(it) }
        view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swLegacy)
            .setOnCheckedChangeListener { _, enabled ->
                // refresh() sets the stored value: nothing to change then.
                if (enabled == AppPrefs.legacyWidgetCompatibility(requireContext())) return@setOnCheckedChangeListener
                AppPrefs.setLegacyWidgetCompatibility(requireContext(), enabled)
                // The khatma widget is sent by the same rule.
                PrayerWidgetProvider.timesChanged(requireContext())
                refresh()
            }

        // What a tap on a widget opens, for all of them.
        val tapGroup = view.findViewById<ChoiceBar>(R.id.cgWidgetTap)
        view.findViewById<MaterialButton>(R.id.btnWidgetTapHome).text = t("الصفحة الرئيسية")
        view.findViewById<MaterialButton>(R.id.btnWidgetTapCustomize).text = t("تخصيص الويدجت")
        view.findViewById<MaterialButton>(R.id.btnWidgetTapNone).text = t("لا شيء")
        tapGroup.check(
            when (AppPrefs.widgetTap(requireContext())) {
                AppPrefs.TAP_WIDGET -> R.id.btnWidgetTapCustomize
                AppPrefs.TAP_NONE -> R.id.btnWidgetTapNone
                else -> R.id.btnWidgetTapHome
            },
        )
        tapGroup.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                val ctx = requireContext()
                AppPrefs.setWidgetTap(
                    ctx,
                    when (id) {
                        R.id.btnWidgetTapCustomize -> AppPrefs.TAP_WIDGET
                        R.id.btnWidgetTapNone -> AppPrefs.TAP_NONE
                        else -> AppPrefs.TAP_HOME
                    },
                )
                PrayerWidgetProvider.updateAll(ctx)
            }
        }

        view.findViewById<TextView>(R.id.clockLate).apply {
            text = t("قد تتأخر الساعة في الويدجت. اضغط هنا للسماح بالتنبيهات الدقيقة.")
            setOnClickListener { (activity as? MainActivity)?.openExactAlarmSettings() }
        }

        val tips = view.findViewById<LinearLayout>(R.id.tips)
        val chevron = view.findViewById<View>(R.id.tipsChevron)
        chevron.rotation = 0f
        view.findViewById<View>(R.id.tipsHeader).setOnClickListener {
            val open = tips.visibility != View.VISIBLE
            android.transition.TransitionManager.beginDelayedTransition(view as android.view.ViewGroup,
                android.transition.AutoTransition().apply { duration = 200 })
            tips.visibility = if (open) View.VISIBLE else View.GONE
            chevron.animate().rotation(if (open) 90f else 0f).setDuration(160).start()
        }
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
                setPadding(0, if (i == 0) dp(4) else dp(12), 0, 0)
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
        val khatmaIds = KhatmaPageWidget.ids(ctx)
        val count = ids.size + khatmaIds.size
        root.findViewById<TextView>(R.id.listTitle).text =
            if (count == 0) t("على شاشتك الرئيسية") else t("على شاشتك الرئيسية ({0})", count)
        root.findViewById<View>(R.id.listEmpty).visibility = if (count == 0) View.VISIBLE else View.GONE
        // A clock redrawn each minute needs exact alarms to keep time: without them it can stand still a while.
        root.findViewById<View>(R.id.clockLate).visibility = if (!UpdateScheduler.canExact(ctx) &&
            (PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsNaqshClock) || PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsWorldClock))
        ) View.VISIBLE else View.GONE
        val mgr = AppWidgetManager.getInstance(ctx)
        val density = resources.displayMetrics.density
        // Card content width: the column minus the card's padding (12+12).
        val availDp = WideScreen.columnDp(ctx, pageDp) - 24

        // Each widget's design name, worked out once (the titles count earlier ones of the same name).
        val names = ids.map { other ->
            val o = mgr.getAppWidgetOptions(other)
            WidgetRenderer.designName(
                ctx, WidgetStyle.load(ctx, other),
                o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 330,
                o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 150,
            )
        }
        ids.forEachIndexed { n, id ->
            val card = layoutInflater.inflate(R.layout.item_widget_card, list, false)
            val opts = mgr.getAppWidgetOptions(id)
            val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 330
            val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 150
            val style = WidgetStyle.load(ctx, id)
            if (style.showTimeColors) style.applyTimeColors(ctx)

            // Render the real widget at its real size, then scale it to fit the card.
            val scale = min(1f, min((availDp - 24) / w, 220f / h))
            val preview = card.findViewById<FrameLayout>(R.id.preview)
            preview.layoutParams.height = ((h * scale + 32) * density).toInt()
            val rv = WidgetRenderer.build(ctx, style, w, h, WidgetStyle.imageFile(ctx, id), forHomeScreen = false)
            val v = rv.apply(ctx.applicationContext, preview)
            WidgetRenderer.matchCountdownDigits(v, style.digits)
            WidgetRenderer.applyMithanaFont(ctx, v, style)
            v.scaleX = scale
            v.scaleY = scale
            preview.addView(v, FrameLayout.LayoutParams(dp(w), dp(h), Gravity.CENTER))

            // The design's own name, as in the gallery and the editor; then the size it has.
            val name = names[n]
            val same = names.take(n).count { it == name }
            card.findViewById<TextView>(R.id.title).text = if (same > 0) "$name ${L.digits((same + 1).toString())}" else name
            val (iw, ih) = WidgetRenderer.innerSize(ctx, style, w, h)
            val timesFamily = !WidgetRenderer.fitsOnHome(ctx, style, style.layout, w, h) || style.layout == WidgetStyle.LAYOUT_AUTO
            card.findViewById<TextView>(R.id.subtitle).text =
                (if (timesFamily) "${WidgetRenderer.kindFor(style, iw, ih).label} · " else "") + "${w}×${h} dp"
            card.findViewById<MaterialButton>(R.id.btnCustomize).apply {
                // The card shows no title: TalkBack hears which design and size it customizes.
                contentDescription = "$text · ${card.findViewById<TextView>(R.id.title).text} · ${card.findViewById<TextView>(R.id.subtitle).text}"
                setOnClickListener { openConfig(id) }
            }
            bindRemove(card, id)
            list.addView(card)
        }

        // The khatma (wird) widgets: their own settings, the same as from the home screen.
        khatmaIds.forEach { id ->
            val card = layoutInflater.inflate(R.layout.item_widget_card, list, false)
            val opts = mgr.getAppWidgetOptions(id)
            val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 320
            val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 300
            val scale = min(1f, min((availDp - 24) / w, 220f / h))
            val preview = card.findViewById<FrameLayout>(R.id.preview)
            preview.layoutParams.height = ((h * scale + 32) * density).toInt()
            preview.addView(android.widget.ImageView(ctx).apply {
                KhatmaPageWidget.previewInto(this, w, h)
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                contentDescription = t("معاينة صفحة الختمة")
            }, FrameLayout.LayoutParams(dp((w * scale).toInt()), dp((h * scale).toInt()), Gravity.CENTER))
            card.findViewById<TextView>(R.id.title).text = t("صفحة الختمة")
            card.findViewById<TextView>(R.id.subtitle).text = "${w}×${h} dp"
            card.findViewById<View>(R.id.btnCustomize).setOnClickListener {
                startActivity(Intent(ctx, KhatmaWidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            }
            bindRemove(card, id)
            list.addView(card)
        }
    }

    /**
     * «حذف من القائمة»: an app cannot take a widget off the home screen. The app looks for the
     * widget first: not on the screen → it leaves the list at once; still there → the user is told
     * to remove it from the home screen, with a small way out in case it cannot be found there.
     * Its design is kept until the launcher says it is deleted: it may be on the screen after all.
     */
    private fun bindRemove(card: View, id: Int) {
        card.findViewById<MaterialButton>(R.id.btnRemove).apply {
            text = t("حذف من القائمة")
            setOnClickListener {
                val ctx = requireContext()
                val remove = {
                    HiddenWidgets.hide(ctx, id)
                    refresh()
                }
                if (!HiddenWidgets.onScreen(ctx, id)) {
                    remove()
                    android.widget.Toast.makeText(ctx, t("الويدجت ليست على شاشتك، حُذفت من القائمة"), android.widget.Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("الويدجت موجودة على شاشتك الرئيسية"))
                    .setMessage(t("احذفها من الشاشة الرئيسية في جوالك: اضغط عليها مطوّلاً ثم «إزالة». التطبيق لا يقدر يزيلها بنفسه."))
                    .setPositiveButton(t("حسنًا"), null)
                    .setNeutralButton(t("ما لقيتها، احذفها من القائمة")) { _, _ -> remove() }
                    .show()
            }
        }
    }

    /** Direct route to the Naqsh editor, even for users who never opened a widget card. */
    private fun openNaqshEditor() {
        val ctx = requireContext()
        val ids = PrayerWidgetProvider.ids(ctx)
            .filter { WidgetStyle.load(ctx, it).layout == WidgetStyle.LAYOUT_NAQSH }
        when {
            ids.isEmpty() -> MaterialAlertDialogBuilder(ctx)
                .setTitle(t("تخصيص نقش"))
                .setMessage(
                    t("أضف ويدجت أولاً من زر «إضافة ويدجت»، ثم من تخصيص الويدجت اختر تخطيط «نقش».\n\n") +
                        t("بعدها هذا الزر يفتح لك إعدادات الساعة واليوم مباشرة."),
                )
                .setPositiveButton(t("فهمت"), null)
                .show()
            ids.size == 1 -> openConfig(ids.first(), naqsh = true)
            else -> {
                val labels = ids.mapIndexed { i, _ -> t("ويدجت {0}", i + 1) }.toTypedArray()
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("أي ويدجت نقش تريد تخصيصه؟"))
                    .setItems(labels) { _, which -> openConfig(ids[which], naqsh = true) }
                    .show()
            }
        }
    }

    /** [naqsh]: open on Naqsh's own settings. */
    private fun openConfig(id: Int, naqsh: Boolean = false) {
        val ctx = requireContext()
        startActivity(
            Intent(ctx, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(WidgetConfigActivity.EXTRA_OPEN_NAQSH, naqsh),
        )
    }

    /** One choice in the add-widget sheet. */
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        /** Keeps "4×1" left-to-right inside Arabic text (otherwise it shows as 1×4). */
        fun cells(s: String) = "\u2066$s\u2069"
    }
}
