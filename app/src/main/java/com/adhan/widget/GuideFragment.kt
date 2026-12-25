package com.adhan.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

/**
 * The in-app guide: a readable page, not a slide deck. It is shown once after each app update
 * (the seen marker stores the current version code) and can be opened again from Settings.
 */
class GuideFragment : Fragment(R.layout.fragment_guide) {

    private data class Section(
        val icon: Int,
        val title: String,
        val lines: List<String>,
        val action: String? = null,
        val go: (() -> Unit)? = null,
    )

    private val main get() = requireActivity() as MainActivity

    private val sections = listOf(
        Section(
            R.drawable.ic_nav_times,
            t("الرئيسية"),
            listOf(
                t("الصلاة القادمة وعدّها التنازلي بالثواني، وبعد الأذان يعدّ للإقامة."),
                t("شريط في قائمة الأوقات يوضح كم بقي على الإقامة."),
                t("الشمس تمشي من الشروق إلى الغروب، وبالليل القمر بشكله الحقيقي."),
                t("اضغط اسم المدينة لتغييرها، أو استخدم موقعك الحالي من الإعدادات."),
            ),
            t("افتح الرئيسية"),
        ) { main.openTab(R.id.nav_times) },
        Section(
            R.drawable.ic_nav_alerts,
            t("التنبيهات"),
            listOf(
                t("فعّل الأذان لكل صلاة واختر صوته، كاملاً أو مختصراً."),
                t("تذكير قبل الأذان لكل صلاة بمدة وصوت مستقلين."),
                t("تنبيه الإقامة، ومدتها تعدّلها لتطابق مسجدك."),
                t("اضغط إشعار الأذان لإيقاف الصوت."),
            ),
            t("افتح التنبيهات"),
        ) { main.openTab(R.id.nav_alerts) },
        Section(
            R.drawable.ic_nav_quran,
            t("المصحف والتلاوة"),
            listOf(
                t("اضغط على أي آية: استماع، تفسير، فاصل، نسخ."),
                t("ثمانية قرّاء، وتستطيع تحميل القارئ والاستماع بدون إنترنت."),
                t("خمسة تفاسير: الميسر وابن كثير والسعدي والطبري والقرطبي، تُحمَّل من الإنترنت وتُحفظ بعد أول فتح."),
                t("زر التكرار للآية أو السورة."),
            ),
            t("افتح المصحف"),
        ) { main.openQuran() },
        Section(
            R.drawable.ic_nav_widgets,
            t("الويدجت"),
            listOf(
                t("ثلاثة عشر مقاسًا، وكلها تتغير تلقائياً إذا سحبت أطرافها."),
                t("شاهد كل التصاميم بمعاينة حيّة قبل الإضافة من «تصاميم الويدجت»."),
                t("بعد الإضافة خصّص الألوان والخط والحجم، وأضف سطراً للمساحة الفارغة."),
                t("الويدجت التفاعلية: عدّاد الأذكار، سجل الصلوات، وإحصاء الأسبوع."),
            ),
            t("تصاميم الويدجت"),
        ) { main.push(WidgetShowcaseFragment()) },
        Section(
            R.drawable.ic_nav_adhkar,
            t("الأذكار والقبلة"),
            listOf(
                t("أذكار الصباح والمساء وبعد الصلاة والنوم، ولكل ذكر عدّاده."),
                t("اضغط الذكر أو استخدم أزرار الصوت للعد."),
                t("بوصلة القبلة يتغير لونها عندما تكون باتجاه الكعبة."),
            ),
            t("افتح الأذكار"),
        ) { main.push(AdhkarFragment()) },
        Section(
            R.drawable.ic_battery,
            t("حتى يعمل في وقته"),
            listOf(
                t("اجعل بطارية التطبيق «غير مقيّد» حتى يصل الأذان في وقته."),
                t("في بعض الجوالات فعّل «التشغيل التلقائي» أيضاً."),
                t("مواقيت الصلاة تعمل بدون إنترنت؛ الطقس فقط يحتاج اتصالاً."),
                t("تجد هذا الدليل دائماً في الإعدادات."),
            ),
            t("إعدادات البطارية"),
        ) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${requireContext().packageName}"),
                    ),
                )
            }
        },
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        backOnToolbar(view.findViewById(R.id.toolbar))
        val ctx = requireContext()
        val root = view.findViewById<LinearLayout>(R.id.guide)
        root.addView(MaterialButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = t("تخطي")
            setOnClickListener { closeThen(null) }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(44),
        ).apply { gravity = Gravity.END })
        root.addView(hero(ctx))
        sections.forEach { root.addView(sectionCard(ctx, it), cardParams()) }
        root.addView(MaterialButton(ctx).apply {
            text = t("تم، ابدأ الاستخدام")
            setOnClickListener { closeThen(null) }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(52),
        ).apply { topMargin = dp(12) })
    }

    private fun hero(ctx: Context): View {
        val card = MaterialCardView(ctx).apply {
            cutCorners(dp(12).toFloat())
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface))
            strokeColor = ContextCompat.getColor(ctx, R.color.outline)
            strokeWidth = dp(1)
            setContentPadding(dp(18), dp(18), dp(18), dp(18))
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        box.addView(ImageView(ctx).apply {
            setImageBitmap(appIcon(dp(78)))
            contentDescription = getString(R.string.app_name)
        }, LinearLayout.LayoutParams(dp(78), dp(78)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(TextView(ctx).apply {
            text = t("أهلاً بك في مِئذنة")
            setTextAppearance(R.style.Text_HeadlineSmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        })
        box.addView(TextView(ctx).apply {
            text = t("إصدار {0} · دليل سريع لكل ما في التطبيق", versionName(ctx))
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            gravity = Gravity.CENTER
        })
        box.addView(TextView(ctx).apply {
            text = t("هذه الصفحة تشرح المزايا من داخل التطبيق. تقدر ترجع لها من الإعدادات.")
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.2f)
            setPadding(0, dp(12), 0, 0)
        })
        card.addView(box)
        card.layoutParams = cardParams()
        return card
    }

    private fun sectionCard(ctx: Context, section: Section): View {
        val card = MaterialCardView(ctx).apply {
            cutCorners(dp(12).toFloat())
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface))
            strokeColor = ContextCompat.getColor(ctx, R.color.outline)
            strokeWidth = dp(1)
            setContentPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(FrameLayout(ctx).apply {
            setBackgroundResource(R.drawable.icon_octagon)
            addView(ImageView(ctx).apply {
                setImageResource(section.icon)
                imageTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.primary))
            }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(12) })
        head.addView(TextView(ctx).apply {
            text = section.title
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(head)
        section.lines.forEach { line ->
            box.addView(TextView(ctx).apply {
                text = "•  $line"
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                setLineSpacing(0f, 1.2f)
                setPadding(0, dp(7), 0, 0)
            })
        }
        if (section.action != null && section.go != null) {
            box.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = section.action
                setOnClickListener { closeThen(section.go) }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(44),
            ).apply { topMargin = dp(12) })
        }
        card.addView(box)
        return card
    }

    private fun cardParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = dp(12) }

    /** Marks the guide seen for this app version, closes it, then opens a feature. */
    private fun closeThen(go: (() -> Unit)?) {
        seen(requireContext())
        val m = main
        parentFragmentManager.popBackStack()
        if (go != null) m.window.decorView.post(go)
    }

    override fun onDestroy() {
        if (isRemoving && activity?.isChangingConfigurations != true) context?.let(::seen)
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** The app's icon in the app's own octagon, not the round or squared mask of the phone's launcher. */
    private fun appIcon(size: Int): android.graphics.Bitmap {
        val icon = ContextCompat.getDrawable(requireContext(), R.mipmap.ic_launcher)!!.mutate()
        val art = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(art)
        if (android.os.Build.VERSION.SDK_INT >= 26 && icon is android.graphics.drawable.AdaptiveIconDrawable) {
            // An adaptive icon's layers reach a quarter past what shows, on every side.
            val out = size / 4
            for (layer in listOfNotNull(icon.background, icon.foreground)) {
                layer.setBounds(-out, -out, size + out, size + out)
                layer.draw(canvas)
            }
        } else {
            icon.setBounds(0, 0, size, size)
            icon.draw(canvas)
        }
        val shaped = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val s = size.toFloat()
        val c = s * 0.2f
        android.graphics.Canvas(shaped).drawPath(android.graphics.Path().apply {
            moveTo(c, 0f); lineTo(s - c, 0f); lineTo(s, c); lineTo(s, s - c)
            lineTo(s - c, s); lineTo(c, s); lineTo(0f, s - c); lineTo(0f, c); close()
        }, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.BitmapShader(art, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        })
        return shaped
    }

    companion object {
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("guide", Context.MODE_PRIVATE)

        private fun versionCode(ctx: Context): Int = runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode
        }.getOrDefault(0)

        private fun versionName(ctx: Context): String = runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")

        /** Shows on first install; users can replay it from Settings or opt in after updates. */
        fun shouldShow(ctx: Context): Boolean {
            if (neverSeen(ctx)) return true
            return prefs(ctx).getInt("seen_version", -1) != versionCode(ctx) && showOnUpdates(ctx)
        }

        /** The tour was never finished or skipped, in any version. */
        fun neverSeen(ctx: Context) = prefs(ctx).getInt("seen_version", -1) == -1

        /** The long tour does not interrupt every update unless the user explicitly opts in. */
        fun showOnUpdates(ctx: Context) = prefs(ctx).getBoolean("on_updates", false)
        fun setShowOnUpdates(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("on_updates", v).apply()

        /** The first tour began, and its offer to turn the adhan on has not been answered yet. */
        fun offerDue(ctx: Context) = prefs(ctx).getBoolean("offer_adhan", false)
        fun setOfferDue(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("offer_adhan", v).apply()

        fun seen(ctx: Context) {
            prefs(ctx).edit().putInt("seen_version", versionCode(ctx)).apply()
        }
    }
}
