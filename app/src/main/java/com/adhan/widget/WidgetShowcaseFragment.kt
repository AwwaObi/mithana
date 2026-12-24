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
import kotlin.math.min

/**
 * A visual hall of every widget composition, so a new user can see the designs before choosing
 * one. Each card is a real [WidgetRenderer] preview, scaled to fit; the card opens a short note.
 */
class WidgetShowcaseFragment : Fragment(R.layout.fragment_widget_showcase), WidePage {
    override val pageDp get() = 1160


    private data class Design(val title: String, val subtitle: String, val layout: Int, val w: Int, val h: Int, val featured: Boolean = false, val mithana: Boolean = false)

    private val designs: List<Design> = buildList {
        // The app's own designs first, in their own section.
        add(Design(t("لوح الموجز"), t("الأوقات في خانات مشطوفة"), WidgetStyle.LAYOUT_M_BOARD, 280, 130, mithana = true))
        add(Design(t("ختم الموجز"), t("الصلاة القادمة في نجمة"), WidgetStyle.LAYOUT_M_SEAL, 300, 130, mithana = true))
        add(Design(t("الإفريز"), t("سطر بلاطات ونجوم"), WidgetStyle.LAYOUT_M_FRIEZE, 300, 70, mithana = true))
        add(Design(t("ذكر الوقت"), t("ذكر والصلاة القادمة"), WidgetStyle.LAYOUT_M_DHIKR, 300, 140, mithana = true))
        // First «نقش», then today's times from the largest to the smallest.
        add(Design(t("نقش"), t("ساعة كبيرة واسم اليوم بخط عربي"), WidgetStyle.LAYOUT_NAQSH, 300, 170, featured = true))
        // Today's times are one design that changes with its size: one card, its sizes chosen next.
        add(Design(t("مواقيت اليوم"), t("الصلاة القادمة وكل الأوقات، ويتغيّر مع المقاس"), WidgetStyle.LAYOUT_AUTO, 300, 300, featured = true))
        add(Design(t("صفحة الختمة"), t("صفحة المصحف من وردك، وضغطة للتالية"), KHATMA, 320, 300, featured = true))
        add(Design(t("خط زمني"), t("الأوقات كسلسلة"), WidgetStyle.LAYOUT_TIMELINE, 200, 260))
        add(Design(t("الصلاة القادمة أولاً"), t("الصلاة القادمة كبيرة وتحتها الأوقات"), WidgetStyle.LAYOUT_FOCUS, 280, 280))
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
        // One mosque card: a mosque of the neighbourhood, or one of the two Harams with its imams.
        add(Design(t("المسجد"), t("الإقامة والخطبة، وأئمة اليوم إن كان المسجد أحد الحرمين"), WidgetStyle.LAYOUT_MOSQUE, 300, 200))
        add(Design(t("خط زمني أفقي"), t("الصلوات الست"), WidgetStyle.LAYOUT_HORIZONTAL, 300, 140))
    }.map { d ->
        // The same name as in the editor and the list of placed widgets.
        WidgetRenderer.EXTRA_LAYOUTS[d.layout]?.let { d.copy(title = it) } ?: d
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        backOnToolbar(view.findViewById(R.id.toolbar))
        val gallery = view.findViewById<ColumnsLayout>(R.id.gallery).apply { grid = true; maxColumns = MAX_COLUMNS }
        val intro = view.findViewById<TextView>(R.id.showcaseIntro)
        val title = view.findViewById<TextView>(R.id.galleryTitle)
        // Adding a widget starts with a choice: by size or by design.
        if (pick) when (mode) {
            null -> {
                intro.text = t("اختر طريقتك: حجم يناسب مكانه في شاشتك، أو تصميم يعجبك.")
                title.visibility = View.GONE
                gallery.addView(choiceCard(sizeIcon(4, 4, 44), t("حسب الحجم"), t("اختر المقاس، وبعدها كل التصاميم اللي تركب عليه")) { open(MODE_SIZE) })
                gallery.addView(choiceCard(designIcon(), t("حسب الشكل"), t("اختر التصميم، وبعدها المقاسات اللي تناسبه")) { open(MODE_DESIGN) })
                return
            }
            MODE_SIZE -> {
                val size = sizes.getOrNull(arguments?.getInt(ARG_SIZE, -1) ?: -1)
                if (size == null) showSizes(intro, title, gallery) else showDesignsFor(size, intro, title, gallery)
                return
            }
        }
        // Only what fits a size on this phone: another would open an empty list of sizes.
        val fitting = sizes.flatMap(::designsFor).toSet()
        val designs = designs.filter { it in fitting }
        title.text =
            if (pick) t("اختر تصميم الويدجت، وبعدها المقاس ({0} تصميماً)", designs.size) else t("التصاميم المتوفرة ({0})", designs.size)
        // The most useful designs first; the other ideas open with a button below them.
        // The app's own designs come first, in a section of their own.
        val own = designs.filter { it.mithana }
        val main = designs.filter { it.featured && !it.mithana }
        val more = designs.filterNot { it.featured || it.mithana }
        gallery.addView(sectionHeader(t("تصاميم مِئذنة")))
        addInBatches(gallery, own) {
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
                ColumnsLayout.span(this)
            }
            button.setOnClickListener {
                gallery.removeView(button)
                gallery.addView(sectionHeader(t("أفكار إضافية")))
                addInBatches(gallery, more) {}
            }
            gallery.addView(button)
        }
        }
    }

    /** Counts the views made: previews still being drawn for an earlier one are dropped. */
    @Volatile private var round = 0

    override fun onDestroyView() {
        round++
        super.onDestroyView()
    }

    /** Builds the cards a few at a time so the gallery stays smooth, then [done]. */
    private fun addInBatches(gallery: LinearLayout, list: List<Design>, size: WidgetPin.Size? = null, done: () -> Unit) {
        var index = 0
        fun addBatch() {
            repeat(3) {
                if (index < list.size) gallery.addView(card(list[index++], size))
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

    /** The next step of adding a widget, with back returning to this one. */
    private fun open(mode: String, size: Int = -1) {
        (activity as? MainActivity)?.push(WidgetShowcaseFragment().apply {
            arguments = Bundle().apply {
                putBoolean(ARG_PICK, true)
                putString(ARG_MODE, mode)
                putInt(ARG_SIZE, size)
            }
        })
    }

    /** One home-screen size per row, drawn as the cells it takes on a 5×5 home grid. */
    private fun showSizes(intro: TextView, title: TextView, gallery: LinearLayout) {
        intro.text = t("المقاس بعدد خانات الشاشة الرئيسية: العرض × الارتفاع.")
        title.visibility = View.GONE
        var index = 0
        WidgetPin.groups().forEach { (group, list) ->
            gallery.addView(sectionHeader(group))
            list.forEach { size ->
                val i = index++
                val count = designsFor(size).size
                gallery.addView(choiceCard(
                    sizeIcon(size.cols, size.rows, 40),
                    "${WidgetsFragment.cells(size.cells)}  ${size.note}",
                    designsText(count),
                ) { open(MODE_SIZE, i) })
            }
        }
    }

    /** Every design that fits [size], previewed at that size; a tap adds it. */
    private fun showDesignsFor(size: WidgetPin.Size, intro: TextView, title: TextView, gallery: LinearLayout) {
        intro.text = t("كل التصاميم اللي تركب على مقاس {0}. اضغط على التصميم لإضافته.", WidgetsFragment.cells(size.cells))
        val list = designsFor(size)
        title.text = t("مقاس {0} ({1})", WidgetsFragment.cells(size.cells), designsText(list.size))
        addInBatches(gallery, list.map { it.copy(w = size.wDp, h = size.hDp) }, size) {}
    }

    private fun designsText(n: Int) = when (n) {
        1 -> t("تصميم واحد")
        2 -> t("تصميمان")
        in 3..10 -> t("{0} تصاميم", n)
        else -> t("{0} تصميم", n)
    }

    /**
     * The designs [size] suits, decided as the home screen will draw them (inside its clear
     * margin, [WidgetRenderer.fitsOnHome]); the khatma page only at 5×4, the one size its own
     * widget is added at.
     */
    private fun designsFor(size: WidgetPin.Size): List<Design> {
        val ctx = requireContext()
        val style = WidgetStyle.forNew(ctx, WidgetStyle.LAYOUT_AUTO)
        return designs.filter {
            if (it.layout == KHATMA) size.cols == 5 && size.rows == 4
            else WidgetRenderer.fitsOnHome(ctx, style, it.layout, size.wDp, size.hDp)
        }
    }

    private val sizes: List<WidgetPin.Size> get() = WidgetPin.groups().values.flatten()

    /** A large choice row: icon, title and a line under it. */
    private fun choiceCard(icon: View, title: String, line: String, onClick: () -> Unit): View {
        val ctx = requireContext()
        val card = MaterialCardView(ctx).apply {
            cutCorners(dp(12).toFloat())
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface))
            strokeColor = ContextCompat.getColor(ctx, R.color.outline)
            strokeWidth = dp(1)
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(ctx, R.drawable.row_ripple)
            contentDescription = "$title. $line"
            setOnClickListener { onClick() }
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        row.addView(FrameLayout(ctx).apply {
            background = ContextCompat.getDrawable(ctx, R.drawable.icon_octagon)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(icon, ((icon.layoutParams as? FrameLayout.LayoutParams) ?: FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)).apply { gravity = Gravity.CENTER })
        }, LinearLayout.LayoutParams(dp(64), dp(64)))
        row.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(16), 0, 0, 0)
            addView(TextView(ctx).apply {
                text = title
                setTextAppearance(R.style.Text_TitleMedium)
                setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
            })
            addView(TextView(ctx).apply {
                text = line
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                setPadding(0, dp(4), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(android.widget.ImageView(ctx).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.on_surface_variant))
        }, LinearLayout.LayoutParams(dp(18), dp(18)))
        card.addView(row)
        card.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(12) }
        return card
    }

    /** A 5×5 home grid with the [cols]×[rows] cells a widget takes filled in teal. */
    private fun sizeIcon(cols: Int, rows: Int, sideDp: Int): View = object : View(requireContext()) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val on = ContextCompat.getColor(context, R.color.zellige)
        private val off = ContextCompat.getColor(context, R.color.outline)
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(dp(sideDp), dp(sideDp))
        override fun onDraw(c: android.graphics.Canvas) {
            val gap = dp(2).toFloat()
            val cell = (width - gap * 4) / 5f
            val top = (height - (cell * 5 + gap * 4)) / 2f
            for (r in 0 until 5) for (col in 0 until 5) {
                // Filled from the start edge, the way a widget sits on the grid.
                val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - (col + 1) * cell - col * gap else col * (cell + gap)
                val y = top + r * (cell + gap)
                paint.color = if (col < cols && r < rows) on else off
                paint.alpha = if (col < cols && r < rows) 255 else 90
                c.drawRoundRect(x, y, x + cell, y + cell, gap, gap, paint)
            }
        }
    }

    private fun designIcon(): View = android.widget.ImageView(requireContext()).apply {
        setImageResource(R.drawable.ic_palette)
        imageTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(context, R.color.zellige))
        layoutParams = FrameLayout.LayoutParams(dp(30), dp(30))
    }

    private fun card(design: Design, size: WidgetPin.Size? = null): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val card = MaterialCardView(ctx).apply {
            cutCorners(dp(12).toFloat())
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
            background = cutShape(ContextCompat.getColor(ctx, R.color.surface_variant), dp(12).toFloat())
        }
        val availDp = WideScreen.columnDp(ctx, pageDp, most = MAX_COLUMNS) - 32
        val scale = min(1f, min(availDp / design.w, 210f / design.h))
        preview.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            ((design.h * scale + 16) * density).toInt(),
        )
        if (design.layout == KHATMA) {
            preview.addView(android.widget.ImageView(ctx).apply {
                KhatmaPageWidget.previewInto(this, design.w, design.h)
                scaleX = scale
                scaleY = scale
            }, FrameLayout.LayoutParams(dp(design.w), dp(design.h), Gravity.CENTER))
        } else {
            // As the widget will look once added: it starts with the last design saved.
            val style = WidgetStyle.forNew(ctx, design.layout)
            if (style.showTimeColors) style.applyTimeColors(ctx)
            // A see-through look has the wallpaper behind it at home: here, a colour its words show on.
            if (style.opacity < 50) {
                val lightText = androidx.core.graphics.ColorUtils.calculateLuminance(style.textColor) > 0.5
                val ground = if (lightText) Presets.MITHANA_DARK.color1 else Presets.MITHANA_LIGHT.color1
                preview.background = cutShape(ground, dp(12).toFloat())
            }
            val turn = round
            WidgetPreviews.draw({ turn == round }, {
                WidgetRenderer.build(ctx, style, design.w, design.h, WidgetStyle.lastImageFile(ctx), forHomeScreen = false)
            }) { rv ->
                // Under the cover added below.
                try {
                    val v = WidgetPreviews.views(ctx, rv!!, style, preview)
                    v.scaleX = scale
                    v.scaleY = scale
                    preview.addView(v, 0, FrameLayout.LayoutParams(dp(design.w), dp(design.h), Gravity.CENTER))
                } catch (_: Throwable) {
                    preview.addView(TextView(ctx).apply {
                        text = design.title
                        gravity = Gravity.CENTER
                        setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                    }, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                }
            }
        }
        // A cover over the live preview: its own taps (open the app, next dhikr…) would otherwise
        // fire instead of choosing the design.
        preview.addView(View(ctx).apply {
            isClickable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { (preview.parent?.parent as? View)?.performClick() }
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.addView(preview)
        box.addView(TextView(ctx).apply {
            text = design.title
            setTextAppearance(R.style.Text_TitleMedium)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
            setPadding(0, dp(8), 0, 0)
        })
        box.addView(TextView(ctx).apply {
            text = if (size != null) design.subtitle else "${design.subtitle} · ${design.w}×${design.h} dp"
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            setPadding(0, dp(4), 0, 0)
        })
        card.addView(box)
        card.setOnClickListener {
            // Remember how many widgets there are, to go back to the Widgets tab once one is added.
            pendingCount = placedCount()
            // The khatma page opens its look first; «إضافة» at the bottom of it pins the widget.
            if (design.layout == KHATMA) customizeKhatma {
                (preview.getChildAt(0) as? android.widget.ImageView)
                    ?.let { KhatmaPageWidget.previewInto(it, design.w, design.h) }
            }
            else if (size != null) pinAt(size, design.layout)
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
        root.addView(TextView(ctx).apply {
            text = t("تخصيص صفحة الختمة")
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
        })
        // The same settings as the widget's own «Settings» after it is on the home screen.
        root.addView(KhatmaWidgetLook.build(ctx, onChanged))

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

        sheet.setContentView(androidx.core.widget.NestedScrollView(ctx).apply { addView(root) })
        // Open fully, so the add button at the bottom is in sight.
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
    }

    private fun details(design: Design) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(design.title)
            .setMessage(t("{0}.\n\nالحجم المقترح: {1}×{2} dp. تجده في «تخصيص الويدجت ← التصميم»، ويمكنك تغيير الألوان والخط والحجم بعد الإضافة.", design.subtitle, design.w, design.h))
            .setPositiveButton(t("أضفه للشاشة الرئيسية")) { _, _ ->
                if (isAdded) WidgetPin.chooseSize(requireActivity() as MainActivity, design.layout, design.title)
            }
            .setNegativeButton(t("إغلاق"), null)
            .show()
    }

    private val pick get() = arguments?.getBoolean(ARG_PICK) == true
    private val mode get() = arguments?.getString(ARG_MODE)

    /** Adds [layout] at [size] through the launcher, or says how when it can't. */
    /** How many of the app's widgets are on the home screen now. */
    private fun placedCount(): Int {
        val ctx = context ?: return 0
        return PrayerWidgetProvider.ids(ctx).size + KhatmaPageWidget.ids(ctx).size
    }

    /** Set when a design is chosen; once the launcher has added the widget, back to the Widgets tab. */
    private var pendingCount: Int? = null

    override fun onResume() {
        super.onResume()
        val before = pendingCount ?: return
        fun check() {
            // Left again meanwhile (its state is saved, no screen may change): the next return looks again.
            if (!isAdded || parentFragmentManager.isStateSaved || pendingCount == null) return
            if (placedCount() > before) {
                pendingCount = null
                parentFragmentManager.popBackStack(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
            }
        }
        check()
        // The launcher may finish placing it a moment after the app is back.
        view?.postDelayed({ check() }, 900)
    }

    private fun pinAt(size: WidgetPin.Size, layout: Int) {
        val main = activity as? MainActivity ?: return
        if (!WidgetPin.supported(main)) main.toast(t("اضغط مطولاً على الشاشة الرئيسية ← الأدوات ← الأذان"))
        else WidgetPin.pin(main, size, layout)
    }

    /** The khatma widget is a widget of its own (not a layout of the prayer widget). */
    private fun pinKhatma() {
        val ctx = requireContext()
        val manager = PrayerWidgetProvider.manager(ctx)
        if (android.os.Build.VERSION.SDK_INT >= 26 && manager?.isRequestPinAppWidgetSupported == true) {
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
        /** The gallery's columns on a tablet on its side. */
        private const val MAX_COLUMNS = 3

        /** Not a [WidgetStyle] layout: the separate khatma widget. */
        private const val KHATMA = -100
        /** Opened to add a widget: tapping a design goes on to its sizes. */
        const val ARG_PICK = "pick"
        const val ARG_MODE = "mode"
        const val ARG_SIZE = "size"
        const val MODE_SIZE = "size"
        const val MODE_DESIGN = "design"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
