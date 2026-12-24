package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** The editor's tools along the bottom: an icon and a name each, the open one on a teal tile. */
class EditorDock @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : HorizontalScrollView(ctx, attrs) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private val row = LinearLayout(ctx).apply { layoutDirection = L.direction }
    private val items = LinkedHashMap<String, View>()
    var onPick: (String) -> Unit = {}

    init {
        layoutDirection = L.direction
        isHorizontalScrollBarEnabled = false
        isFillViewport = true
        isHorizontalFadingEdgeEnabled = true
        setFadingEdgeLength(dp(28))
        clipToPadding = false
        addView(row, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    fun show(tools: List<EditorTool>, open: String?) {
        if (items.keys.toList() != tools.map { it.key }) {
            row.removeAllViews()
            items.clear()
            tools.forEach { tool ->
                val v = item(tool)
                items[tool.key] = v
                row.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        items.forEach { (key, v) ->
            val on = key == open
            if (v.isSelected == on && v.tag == true) return@forEach
            v.tag = true
            v.isSelected = on
            val box = v as LinearLayout
            val color = context.getColor(if (on) R.color.on_zellige_container else R.color.on_surface_variant)
            (box.getChildAt(0) as ImageView).apply {
                imageTintList = tint(context, if (on) R.color.on_zellige_container else R.color.on_surface_variant)
                background = if (on) Shapes.cut(context, Shapes.MEDIUM, context.getColor(R.color.zellige_container), context.getColor(R.color.zellige)) else null
            }
            (box.getChildAt(1) as TextView).setTextColor(color)
            if (on) post { reveal(v) }
        }
    }

    /** Slides [v] in, with a part of its neighbour, so it is clear there is more. */
    private fun reveal(v: View) {
        val more = dp(40)
        if (v.left - more < scrollX) smoothScrollTo((v.left - more).coerceAtLeast(0), 0)
        else if (v.right + more > scrollX + width) smoothScrollTo(v.right + more - width, 0)
    }

    private fun item(tool: EditorTool) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        minimumWidth = dp(68)
        setPadding(dp(4), dp(6), dp(4), dp(6))
        isClickable = true
        isFocusable = true
        contentDescription = tool.title
        addView(ImageView(context).apply {
            setImageResource(tool.icon)
            scaleType = ImageView.ScaleType.CENTER
        }, LinearLayout.LayoutParams(dp(48), dp(32)))
        addView(TextView(context).apply {
            text = tool.title
            setTextAppearance(R.style.Text_LabelMedium)
            maxLines = 1
            setPadding(0, dp(3), 0, 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            onPick(tool.key)
        }
    }
}

/** The editor's panel: the screen's own colour and lattice, its upper corners cut, a hairline along its top. */
class EditorPanelDrawable(ctx: Context) : Drawable() {
    private val d = ctx.resources.displayMetrics.density
    private val cut = Shapes.LARGE * d
    private val lattice = ZelligeLatticeDrawable.of(ctx)
    private val fill = Paint().apply { color = ctx.getColor(R.color.bg) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d
        color = ctx.getColor(R.color.outline)
    }
    private val shape = Path()
    private val edge = Path()

    override fun onBoundsChange(b: Rect) {
        lattice.bounds = b
        val l = b.left.toFloat(); val t = b.top.toFloat(); val r = b.right.toFloat()
        edge.rewind()
        edge.moveTo(l, t + cut); edge.lineTo(l + cut, t); edge.lineTo(r - cut, t); edge.lineTo(r, t + cut)
        shape.set(edge)
        shape.lineTo(r, b.bottom.toFloat()); shape.lineTo(l, b.bottom.toFloat()); shape.close()
        edge.offset(0f, d / 2)
    }

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawRect(bounds, fill)
        lattice.draw(canvas)
        canvas.restore()
        canvas.drawPath(edge, line)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
