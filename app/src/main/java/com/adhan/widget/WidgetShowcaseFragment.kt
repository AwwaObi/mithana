package com.adhan.widget

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlin.math.min

/**
 * A visual hall of every widget composition, so a new user can see the designs before choosing
 * one. Each card is a real [WidgetRenderer] preview, scaled to fit; the card opens a short note.
 */
class WidgetShowcaseFragment : Fragment(R.layout.fragment_widget_showcase) {

    private data class Design(val title: String, val subtitle: String, val layout: Int, val w: Int, val h: Int, val featured: Boolean = false)

    private val designs: List<Design> = buildList {
        // First «نقش», then today's times from the largest to the smallest.
        add(Design(t("نقش"), t("ساعة كبيرة واسم اليوم بخط عربي"), WidgetStyle.LAYOUT_ROOFA, 300, 170, featured = true))
        add(Design(t("مواقيت اليوم — كبير"), t("لوحة كبيرة"), WidgetStyle.LAYOUT_AUTO, 300, 300, featured = true))
        add(Design(t("مواقيت اليوم — عريض"), t("كل الأوقات"), WidgetStyle.LAYOUT_AUTO, 330, 110, featured = true))
        add(Design(t("مواقيت اليوم — صغير"), t("الصلاة القادمة"), WidgetStyle.LAYOUT_AUTO, 180, 180, featured = true))
        add(Design(t("صفحة الختمة"), t("صفحة المصحف من وردك، وضغطة للتالية"), KHATMA, 320, 300, featured = true))
        add(Design(t("خط زمني"), t("الأوقات كسلسلة"), WidgetStyle.LAYOUT_TIMELINE, 200, 260))
        add(Design(t("بطاقات الصلوات"), t("بطاقة لكل صلاة"), WidgetStyle.LAYOUT_CARDS, 280, 280))
        add(Design(t("تقسيم جانبي"), t("عمودان"), WidgetStyle.LAYOUT_SPLIT, 330, 280))
        add(Design(t("الذكر أولاً"), t("مساحة للذكر"), WidgetStyle.LAYOUT_DHIKR, 280, 280))
        add(Design(t("موجز بلا ترويسة"), t("مختصر"), WidgetStyle.LAYOUT_MINIMAL, 280, 130))
        add(Design(t("تقويم الشهر"), t("الهجري كاملاً"), WidgetStyle.LAYOUT_HIJRI_CALENDAR, 280, 140))
        add(Design(t("موجز وتقويم"), t("تقويم + أوقات"), WidgetStyle.LAYOUT_CALENDAR_SUMMARY, 280, 280))
        add(Design(t("الشروق والغروب"), t("الشمس والوقت"), WidgetStyle.LAYOUT_SUN, 280, 130))
        add(Design(t("رمضان"), t("السحور والإفطار"), WidgetStyle.LAYOUT_RAMADAN, 300, 140))
        add(Design(t("الجمعة"), t("الخطبة والعد"), WidgetStyle.LAYOUT_FRIDAY, 300, 140))
        add(Design(t("القبلة المصغرة"), t("الاتجاه والمسافة"), WidgetStyle.LAYOUT_QIBLA, 190, 190))
        add(Design(t("آية اليوم"), t("آية وسورة"), WidgetStyle.LAYOUT_AYAH, 300, 140, featured = true))
        add(Design(t("الجدول الأسبوعي"), t("سبعة أيام"), WidgetStyle.LAYOUT_WEEK, 300, 190))
        add(Design(t("تقدم اليوم"), t("شريط بين الصلاتين"), WidgetStyle.LAYOUT_DAY_PROGRESS, 300, 140))
        add(Design(t("بطاقة الموسم"), t("ليلة القدر والعيد"), WidgetStyle.LAYOUT_SEASON, 300, 140))
        add(Design(t("دعاء الوالدين"), t("دعاء وصدقة"), WidgetStyle.LAYOUT_PARENTS, 300, 140))
        add(Design(t("تقدم المصحف"), t("الختمة وورد اليوم"), WidgetStyle.LAYOUT_QURAN_PROGRESS, 180, 180))
        add(Design(t("عدّاد الأذكار"), t("تسبيح بضغطة"), WidgetStyle.LAYOUT_DHIKR_COUNTER, 180, 180, featured = true))
        add(Design(t("سجل الصلوات"), t("صلوات اليوم"), WidgetStyle.LAYOUT_PRAYER_LOG, 300, 140, featured = true))
        add(Design(t("إحصاء الأسبوع"), t("عدّاد الصلوات"), WidgetStyle.LAYOUT_WEEK_STATS, 180, 180))
        add(Design(t("السنن الرواتب"), t("راتبة الآن وتسجيلها"), WidgetStyle.LAYOUT_SUNNAH, 300, 140, featured = true))
        add(Design(t("من هدي النبي ﷺ"), t("سنة كل يوم بحديثها"), WidgetStyle.LAYOUT_DAILY_SUNNAH, 300, 170, featured = true))
        add(Design(t("الساعة العالمية"), t("مكة والمدينة ومدينتك"), WidgetStyle.LAYOUT_WORLD, 300, 140))
        add(Design(t("مدينتان"), t("الوطن والسفر"), WidgetStyle.LAYOUT_TRAVEL, 300, 140))
        add(Design(t("الطقس"), t("الحرارة والسماء"), WidgetStyle.LAYOUT_WEATHER, 300, 140))
        add(Design(t("المسجد"), t("الإقامة والخطبة"), WidgetStyle.LAYOUT_MOSQUE, 300, 140))
        add(Design(t("أئمة الحرمين اليوم"), t("إمام كل صلاة في الحرم المختار"), WidgetStyle.LAYOUT_MOSQUE, 300, 250))
        add(Design(t("خط زمني أفقي"), t("الصلوات الست"), WidgetStyle.LAYOUT_HORIZONTAL, 300, 140))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        backOnToolbar(view.findViewById(R.id.toolbar))
        val gallery = view.findViewById<LinearLayout>(R.id.gallery)
        view.findViewById<TextView>(R.id.galleryTitle).text =
            if (pick) t("اختر تصميم الويدجت، وبعدها المقاس ({0} تصميماً)", designs.size) else t("التصاميم المتوفرة ({0})", designs.size)
        // The most useful designs first; the other ideas open with a button below them.
        val main = designs.filter { it.featured }
        val more = designs.filterNot { it.featured }
        gallery.addView(sectionHeader(t("الأهم")))
        addInBatches(gallery, main) {
            val button = com.google.android.material.button.MaterialButton(
                requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
            ).apply {
                text = t("أفكار إضافية ({0})", more.size)
                setIconResource(R.drawable.ic_expand_more)
                iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
                    topMargin = dp(4)
                    bottomMargin = dp(12)
                }
            }
            button.setOnClickListener {
                gallery.removeView(button)
                gallery.addView(sectionHeader(t("أفكار إضافية")))
                addInBatches(gallery, more) {}
            }
            gallery.addView(button)
        }
    }

    /** Builds the live previews a few at a time so the gallery stays smooth, then [done]. */
    private fun addInBatches(gallery: LinearLayout, list: List<Design>, done: () -> Unit) {
        var index = 0
        fun addBatch() {
            repeat(3) {
                if (index < list.size) gallery.addView(card(list[index++]))
            }
            if (index < list.size) gallery.post { if (isAdded) addBatch() } else done()
        }
        addBatch()
    }

    private fun sectionHeader(title: String): View {
        val ctx = requireContext()
        return TextView(ctx).apply {
            text = title
            setTextAppearance(R.style.GroupTitle)
            setTextColor(ContextCompat.getColor(ctx, R.color.primary))
            setPadding(dp(8), dp(18), dp(8), dp(8))
        }
    }

    private fun card(design: Design): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val card = MaterialCardView(ctx).apply {
            radius = dp(24).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface))
            strokeColor = ContextCompat.getColor(ctx, R.color.outline)
            strokeWidth = dp(1)
            setContentPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(ctx, R.drawable.row_ripple)
        }
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val preview = FrameLayout(ctx).apply {
            clipToOutline = true
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(ContextCompat.getColor(ctx, R.color.surface_variant))
            }
        }
        val availDp = resources.displayMetrics.widthPixels / density - 64
        val scale = min(1f, min(availDp / design.w, 210f / design.h))
        preview.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            ((design.h * scale + 16) * density).toInt(),
        )
        try {
            if (design.layout == KHATMA) {
                preview.addView(android.widget.ImageView(ctx).apply {
                    setImageBitmap(KhatmaPageWidget.preview(ctx, design.w, design.h))
                    scaleX = scale
                    scaleY = scale
                }, FrameLayout.LayoutParams(dp(design.w), dp(design.h), Gravity.CENTER))
            } else {
                // The temperature shows only in today's times (and the designs made of it, like
                // the weather card and «نقش»); the option itself stays in the widget's settings.
                val style = WidgetStyle.default(ctx).copy(
                    layout = design.layout,
                    showWeather = design.layout == WidgetStyle.LAYOUT_AUTO,
                )
                val rv = WidgetRenderer.build(
                    ctx, style, design.w, design.h,
                    File(ctx.cacheDir, "showcase_none.jpg"),
                    forHomeScreen = false,
                )
                val v = rv.apply(ctx.applicationContext, preview)
                v.scaleX = scale
                v.scaleY = scale
                preview.addView(v, FrameLayout.LayoutParams(dp(design.w), dp(design.h), Gravity.CENTER))
            }
        } catch (_: Throwable) {
            preview.addView(TextView(ctx).apply {
                text = design.title
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        box.addView(preview)
        box.addView(TextView(ctx).apply {
            text = design.title
            setTextAppearance(R.style.Text_TitleMedium)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
            setPadding(0, dp(8), 0, 0)
        })
        box.addView(TextView(ctx).apply {
            text = "${design.subtitle} · ${design.w}×${design.h} dp"
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            setPadding(0, dp(4), 0, 0)
        })
        if (design.layout == WidgetStyle.LAYOUT_ROOFA) {
            box.addView(com.google.android.material.button.MaterialButton(ctx).apply {
                text = t("تخصيص نقش")
                setOnClickListener { (activity as? MainActivity)?.openRoofaConfig() }
            })
        }
        card.addView(box)
        card.setOnClickListener {
            // The khatma page opens its look first; «إضافة» at the bottom of it pins the widget.
            if (design.layout == KHATMA) customizeKhatma {
                (preview.getChildAt(0) as? android.widget.ImageView)
                    ?.setImageBitmap(KhatmaPageWidget.preview(ctx, design.w, design.h))
            }
            else if (pick) WidgetPin.chooseSize(requireActivity() as MainActivity, design.layout, design.title) else details(design)
        }
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(12) }
        return card
    }

    /**
     * The khatma widget's look: background, text size, and whether a view is a whole King Fahd
     * page or the page cut into parts at that size. A live preview follows every choice.
     */
    private fun customizeKhatma(onChanged: () -> Unit) {
        val ctx = requireContext()
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }
        fun heading(text: String) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ContextCompat.getColor(ctx, R.color.primary))
            setPadding(0, dp(16), 0, dp(8))
        }
        fun hint(text: String) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(TextView(ctx).apply {
            text = t("تخصيص صفحة الختمة")
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
        })
        val image = android.widget.ImageView(ctx).apply {
            adjustViewBounds = true
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }
        root.addView(image, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(230)).apply {
            topMargin = dp(12)
        })
        fun redraw() {
            image.setImageBitmap(KhatmaPageWidget.samplePreview(ctx, 320, 300))
            onChanged()
        }

        root.addView(heading(t("الخلفية")))
        val papers = com.google.android.material.chip.ChipGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        KhatmaPageWidget.PAPERS.forEach { p ->
            papers.addView(com.google.android.material.chip.Chip(ctx).apply {
                id = View.generateViewId()
                text = p.label
                isCheckable = true
                isChecked = KhatmaPageWidget.paperKey(ctx) == p.key
                if (p.paper != 0) {
                    chipIcon = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(p.paper)
                        setStroke(dp(1), p.accent)
                        setSize(dp(18), dp(18))
                    }
                    isChipIconVisible = true
                }
                setOnClickListener {
                    KhatmaPageWidget.setPaper(ctx, p.key)
                    redraw()
                }
            })
        }
        root.addView(papers)

        // How a page is shown comes first; the text size only matters when the page is cut by it.
        val sizeBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun showSizes() {
            sizeBox.visibility = if (KhatmaPageWidget.split(ctx) == KhatmaPageWidget.SPLIT_BY_SIZE) View.VISIBLE else View.GONE
        }
        root.addView(heading(t("تقسيم الصفحات")))
        val split = com.google.android.material.button.MaterialButtonToggleGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        listOf(
            KhatmaPageWidget.SPLIT_MUSHAF to t("مصحف الملك فهد"),
            KhatmaPageWidget.SPLIT_BY_SIZE to t("حسب حجم الخط"),
        ).forEach { (v, label) ->
            val b = com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                text = label
                minWidth = 0
                setOnClickListener {
                    KhatmaPageWidget.setSplit(ctx, v)
                    showSizes()
                    redraw()
                }
            }
            split.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (KhatmaPageWidget.split(ctx) == v) split.check(b.id)
        }
        root.addView(split)
        root.addView(hint(t("صفحات مصحف الملك فهد: كل ضغطة صفحة كاملة من المصحف، ويصغر الخط حتى تتسع. حسب حجم الخط: يبقى الخط بالحجم الذي اخترته، وتنقسم الصفحة على أجزاء، وتُحسب الصفحة بعد آخر جزء.")))

        sizeBox.addView(heading(t("حجم الخط")))
        val sizes = com.google.android.material.button.MaterialButtonToggleGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        val chosenSize = KhatmaPageWidget.textSize(ctx).takeIf { it > 0 } ?: 20
        KhatmaPageWidget.SIZES.filter { it > 0 }.forEach { sp ->
            val b = com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                text = KhatmaPageWidget.sizeLabel(sp)
                minWidth = 0
                setPadding(dp(4), 0, dp(4), 0)
                setOnClickListener {
                    KhatmaPageWidget.setTextSize(ctx, sp)
                    redraw()
                }
            }
            sizes.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (chosenSize == sp) sizes.check(b.id)
        }
        sizeBox.addView(sizes)
        root.addView(sizeBox)
        showSizes()

        // The step after choosing: put it on the home screen.
        root.addView(com.google.android.material.button.MaterialButton(ctx).apply {
            text = t("إضافة إلى الشاشة الرئيسية")
            setIconResource(R.drawable.ic_add)
            minHeight = dp(56)
            setOnClickListener {
                sheet.dismiss()
                pinKhatma()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(24)
        })

        redraw()
        sheet.setContentView(androidx.core.widget.NestedScrollView(ctx).apply { addView(root) })
        // Open fully, so the add button at the bottom is in sight.
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
    }

    private fun details(design: Design) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(design.title)
            .setMessage(t("{0}.\n\nالحجم المقترح: {1}×{2} dp. تجده في «تخصيص الويدجت ← عرض تخطيطات إضافية»، ويمكنك تغيير الألوان والخط والحجم بعد الإضافة.", design.subtitle, design.w, design.h))
            .setPositiveButton(t("أضفه للشاشة الرئيسية")) { _, _ ->
                if (isAdded) WidgetPin.chooseSize(requireActivity() as MainActivity, design.layout, design.title)
            }
            .setNegativeButton(t("إغلاق"), null)
            .show()
    }

    private val pick get() = arguments?.getBoolean(ARG_PICK) == true

    /** The khatma widget is a widget of its own (not a layout of the prayer widget). */
    private fun pinKhatma() {
        val ctx = requireContext()
        val manager = android.appwidget.AppWidgetManager.getInstance(ctx)
        if (android.os.Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(android.content.ComponentName(ctx, KhatmaPageWidget::class.java), null, null)
        } else {
            MaterialAlertDialogBuilder(ctx)
                .setTitle(t("صفحة الختمة"))
                .setMessage(t("اضغط مطوّلاً على الشاشة الرئيسية ← الأدوات (Widgets) ← مِئذنة ← «صفحة الختمة»."))
                .setPositiveButton(t("فهمت"), null)
                .show()
        }
    }

    companion object {
        /** Not a [WidgetStyle] layout: the separate khatma widget. */
        private const val KHATMA = -100
        /** Opened to add a widget: tapping a design goes on to its sizes. */
        const val ARG_PICK = "pick"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
