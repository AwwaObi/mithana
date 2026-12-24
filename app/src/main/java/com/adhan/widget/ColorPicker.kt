package com.adhan.widget

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Colour wheel dialog: hue around the circle and saturation from the centre, a brightness slider,
 * an optional opacity slider, a hex field and the last colours used.
 */
object ColorPicker {
    private const val RECENT_MAX = 10

    fun show(activity: Activity, current: Int, title: String, withAlpha: Boolean = false, onPick: (Int) -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val hsv = FloatArray(3)
        Color.colorToHSV(current, hsv)
        var alpha = if (withAlpha) Color.alpha(current) else 255
        var updating = false

        val wheel = ColorWheelView(activity).apply { contentDescription = t("عجلة الألوان") }
        val brightness = Slider(activity).apply {
            contentDescription = t("السطوع")
            valueFrom = 0f
            valueTo = 100f
            stepSize = 1f
            labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
            isTickVisible = false
        }
        val opacity = Slider(activity).apply {
            contentDescription = t("الوضوح (الشفافية)")
            valueFrom = 0f
            valueTo = 100f
            stepSize = 1f
            labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
            isTickVisible = false
        }
        val oldSwatch = swatch(activity, current, dp(44))
        val newSwatch = swatch(activity, current, dp(44))
        val hex = EditText(activity).apply {
            setSingleLine()
            textSize = 18f
            textDirection = View.TEXT_DIRECTION_LTR
            hint = "#RRGGBB"
        }

        fun color() = Color.HSVToColor(alpha, hsv)

        fun refresh(fromHex: Boolean = false) {
            updating = true
            val c = color()
            wheel.set(hsv[0], hsv[1], hsv[2])
            brightness.value = (hsv[2] * 100).roundToInt().toFloat().coerceIn(0f, 100f)
            opacity.value = (alpha * 100f / 255).roundToInt().toFloat().coerceIn(0f, 100f)
            (newSwatch.background as GradientDrawable).setColor(c)
            if (!fromHex) {
                hex.setText(if (withAlpha && alpha < 255) String.format("#%08X", c) else String.format("#%06X", c and 0xFFFFFF))
            }
            updating = false
        }

        wheel.onChange = { h, s ->
            hsv[0] = h
            hsv[1] = s
            // Picking on the wheel with brightness at 0 would show nothing changing.
            if (hsv[2] < 0.15f) hsv[2] = 1f
            refresh()
        }
        brightness.addOnChangeListener { _, v, fromUser ->
            if (!fromUser || updating) return@addOnChangeListener
            hsv[2] = v / 100f
            refresh()
        }
        opacity.addOnChangeListener { _, v, fromUser ->
            if (!fromUser || updating) return@addOnChangeListener
            alpha = (v * 255 / 100).roundToInt()
            refresh()
        }
        hex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updating) return
                val raw = s.toString().trim().removePrefix("#")
                if (raw.length != 6 && !(withAlpha && raw.length == 8)) return
                val parsed = runCatching { Color.parseColor("#$raw") }.getOrNull() ?: return
                Color.colorToHSV(parsed, hsv)
                alpha = if (raw.length == 8) Color.alpha(parsed) else 255
                refresh(fromHex = true)
            }
        })

        val recentRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        recent(activity).forEach { c ->
            recentRow.addView(swatch(activity, c, dp(30)).apply {
                contentDescription = EditorKit.colourName(c)
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    Color.colorToHSV(c, hsv)
                    alpha = if (withAlpha) Color.alpha(c) else 255
                    refresh()
                }
            }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(8) })
        }

        fun label(text: String) = TextView(activity).apply {
            this.text = text
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(activity.getColor(R.color.on_surface_variant))
            setPadding(0, dp(12), 0, 0)
        }

        val compare = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = L.direction
            addView(oldSwatch, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(TextView(activity).apply {
                text = if (L.rtl) "←" else "→"
                textSize = 18f
                setPadding(dp(8), 0, dp(8), 0)
                setTextColor(activity.getColor(R.color.on_surface_variant))
            })
            addView(newSwatch, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(hex, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(16)
            })
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(wheel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(230)))
            addView(label(t("السطوع")))
            addView(brightness)
            if (withAlpha) {
                addView(label(t("الوضوح (الشفافية)")))
                addView(opacity)
            }
            addView(compare, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            })
            if (recentRow.childCount > 0) {
                addView(label(t("آخر الألوان")))
                addView(android.widget.HorizontalScrollView(activity).apply {
                    isHorizontalScrollBarEnabled = false
                    setPadding(0, dp(8), 0, 0)
                    addView(recentRow)
                })
            }
        }
        refresh()

        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(android.widget.ScrollView(activity).apply { addView(content) })
            .setPositiveButton(t("تم")) { _, _ ->
                val c = color()
                remember(activity, c)
                onPick(c)
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun swatch(ctx: Context, color: Int, size: Int) = View(ctx).apply {
        minimumWidth = size
        minimumHeight = size
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke((ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1), 0x55888888)
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("colors", Context.MODE_PRIVATE)

    private fun recent(ctx: Context): List<Int> =
        prefs(ctx).getString("recent", "").orEmpty().split(',').mapNotNull { it.toLongOrNull()?.toInt() }

    private fun remember(ctx: Context, c: Int) {
        val list = (listOf(c) + recent(ctx).filter { it != c }).take(RECENT_MAX)
        prefs(ctx).edit().putString("recent", list.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString() }).apply()
    }

    /** A wheel swatch drawable for the "custom colour" button. */
    fun wheelIcon(ctx: Context, sizePx: Int): android.graphics.drawable.Drawable {
        val bmp = ColorWheelView.render(sizePx, 1f)
        return android.graphics.drawable.BitmapDrawable(ctx.resources, bmp)
    }
}

/** Hue (angle) × saturation (distance from the centre) disc with a draggable marker. */
class ColorWheelView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var onChange: ((hue: Float, saturation: Float) -> Unit)? = null

    private var hue = 0f
    private var sat = 0f
    private var value = 1f
    private var wheel: Bitmap? = null
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * resources.displayMetrics.density
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    fun set(h: Float, s: Float, v: Float) {
        hue = h
        sat = s
        value = v
        invalidate()
    }

    private val radius get() = min(width, height) / 2f - 14 * resources.displayMetrics.density
    private val cx get() = width / 2f
    private val cy get() = height / 2f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val d = (radius * 2).toInt()
        wheel = if (d > 0) render(d, 1f) else null
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = wheel ?: return
        canvas.drawBitmap(bmp, cx - bmp.width / 2f, cy - bmp.height / 2f, null)
        // Darken the whole disc to show the chosen brightness.
        shade.color = Color.argb(((1 - value) * 255).roundToInt().coerceIn(0, 255), 0, 0, 0)
        canvas.drawCircle(cx, cy, radius, shade)

        val angle = Math.toRadians(hue.toDouble())
        val x = cx + (cos(angle) * sat * radius).toFloat()
        val y = cy - (sin(angle) * sat * radius).toFloat()
        fill.color = Color.HSVToColor(floatArrayOf(hue, sat, value))
        val r = 11 * resources.displayMetrics.density
        canvas.drawCircle(x, y, r, fill)
        ring.color = if (ColorUtils.calculateLuminance(fill.color) > 0.5) Color.BLACK else Color.WHITE
        canvas.drawCircle(x, y, r, ring)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val dx = e.x - cx
                val dy = cy - e.y
                var h = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                if (h < 0) h += 360f
                val s = (hypot(dx, dy) / radius).coerceIn(0f, 1f)
                hue = h
                sat = s
                invalidate()
                onChange?.invoke(h, s)
                return true
            }
            MotionEvent.ACTION_UP -> {
                performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    companion object {
        /** The disc at full brightness, [size] pixels across. */
        fun render(size: Int, v: Float): Bitmap {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val r = size / 2f
            val px = IntArray(size * size)
            val hsv = floatArrayOf(0f, 0f, v)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val dx = x - r + 0.5f
                    val dy = r - y - 0.5f
                    val d = hypot(dx, dy) / r
                    if (d > 1f) continue
                    var h = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                    if (h < 0) h += 360f
                    hsv[0] = h
                    hsv[1] = d
                    // Soft edge: fade the last pixel.
                    val a = ((1f - d) * r).coerceIn(0f, 1f)
                    px[y * size + x] = Color.HSVToColor((a * 255).roundToInt(), hsv)
                }
            }
            bmp.setPixels(px, 0, size, 0, 0, size, size)
            return bmp
        }
    }
}
