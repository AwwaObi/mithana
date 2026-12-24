package com.adhan.widget

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Choices shown as the widget itself: each tile is this very widget, at its size and with its text,
 * in one of the designs or ready looks. The pictures are drawn off the main thread as they come
 * into view, and kept while the editor is open.
 */
class EditorGrid(private val ctx: Activity, private val image: () -> File, private val size: () -> Pair<Int, Int>) {
    /** One tile: its name, the widget as it would be, whether it is the one in use, and what picking it does. */
    class Tile(val key: Any, val name: String, val style: WidgetStyle, val on: Boolean, val pick: () -> Unit)

    private val d = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val pictures = LruCache<String, Bitmap>(60)
    private var columns = 2
    private var tiles: List<Tile> = emptyList()
    private var header: View? = null

    private val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = tiles.size + 1
        override fun getItemViewType(position: Int) = if (position == 0) 0 else 1
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            if (viewType == 0) object : RecyclerView.ViewHolder(FrameLayout(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }) {} else Holder()
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is Holder) return holder.bind(tiles[position - 1])
            val box = holder.itemView as FrameLayout
            val h = header
            if (h == null || h.parent === box) return
            (h.parent as? ViewGroup)?.removeView(h)
            box.removeAllViews()
            box.addView(h)
        }
    }

    val view = RecyclerView(ctx).apply {
        layoutDirection = L.direction
        clipToPadding = false
        setPadding(dp(12), 0, dp(12), dp(16))
        layoutManager = GridLayoutManager(ctx, columns).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) = if (position == 0) spanCount else 1
            }
        }
        adapter = this@EditorGrid.adapter
        itemAnimator = null
        // Its real width is known only once laid out (a side panel is half the screen).
        addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) v.post { if (fitColumns()) adapter?.notifyDataSetChanged() } }
    }

    private fun fitColumns(): Boolean {
        val across = columnsFor(view.width)
        if (across == columns) return false
        columns = across
        (view.layoutManager as GridLayoutManager).spanCount = across
        return true
    }

    /** What stands over the tiles (rows of the same page). */
    fun head(v: View?) {
        header = v
        adapter.notifyItemChanged(0)
    }

    fun show(new: List<Tile>) {
        val before = tiles
        tiles = new
        val moved = fitColumns()
        // Only what changed is drawn again, and the page stays where it was scrolled to.
        if (moved || before.map { it.key } != new.map { it.key }) adapter.notifyDataSetChanged()
        else adapter.notifyItemRangeChanged(1, new.size)
    }

    /** Brings the tile in use into view, once, as the page opens. */
    fun showChosen() {
        val at = tiles.indexOfFirst { it.on }
        if (at >= 2) view.post { (view.layoutManager as GridLayoutManager).scrollToPositionWithOffset(at + 1, dp(24)) }
    }

    /** Wide widgets two in a row, narrow ones three; more where the panel is wide. */
    private fun columnsFor(widthPx: Int): Int {
        val room = (if (widthPx > 0) widthPx / d else ctx.resources.configuration.screenWidthDp.toFloat()) - 24
        val (w, h) = size()
        val each = if (w > h * 1.3f) 160f else 104f
        return (room / each).toInt().coerceIn(2, 5)
    }

    private inner class Holder : RecyclerView.ViewHolder(LinearLayout(ctx)) {
        private val box = (itemView as LinearLayout).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setPadding(dp(4), dp(4), dp(4), dp(8))
            isClickable = true
            isFocusable = true
        }
        private val picture = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private val name = TextView(ctx).apply {
            setTextAppearance(R.style.Text_LabelMedium)
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(0, dp(4), 0, 0)
        }
        private var wanted = ""

        /** What the picture shows beside its style: the photo behind it, the mosque and the travel city. */
        private fun around(style: WidgetStyle) = listOf(
            if (style.bgType == WidgetStyle.BG_IMAGE) image().let { "${it.path} ${it.lastModified()}" } else "",
            AppPrefs.mosqueName(ctx), AppPrefs.travel(ctx)?.name,
        )

        init {
            box.addView(picture, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(90)))
            box.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        fun bind(tile: Tile) {
            val (w, h) = size()
            val room = (if (view.width > 0) view.width else ctx.resources.displayMetrics.widthPixels) / columns / d - 40
            picture.layoutParams = picture.layoutParams.apply { height = dp((room * h / w).toInt().coerceIn(48, 150) + 16) }
            // A clear widget shows on a ground its letters read on.
            val lightInk = ColorUtils.calculateLuminance(tile.style.textColor) > 0.5
            picture.background = Shapes.cut(
                ctx, Shapes.MEDIUM, ctx.getColor(if (lightInk) R.color.rail_navy else R.color.surface_variant),
                ctx.getColor(if (tile.on) R.color.primary else R.color.outline), if (tile.on) 2f else 1f,
            )
            name.text = tile.name
            name.setTextColor(ctx.getColor(if (tile.on) R.color.primary else R.color.on_surface))
            box.isSelected = tile.on
            box.contentDescription = tile.name
            box.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                tile.pick()
            }
            val key = "$w×$h/$columns ${tile.style} ${around(tile.style)}"
            wanted = key
            val ready = pictures.get(key)
            picture.setImageBitmap(ready)
            if (ready != null) return
            drawer.execute {
                // Scrolled away meanwhile: nothing to draw.
                if (wanted != key || ctx.isDestroyed) return@execute
                val made = runCatching { draw(ctx, tile.style, w, h, image(), (room * d).toInt()) }.getOrNull() ?: return@execute
                main.post {
                    pictures.put(key, made)
                    if (wanted == key) picture.setImageBitmap(made)
                }
            }
        }
    }

    companion object {
        /** The newest asked for is drawn first: after a fast scroll that is what is on the screen. */
        private val drawer = ThreadPoolExecutor(
            2, 2, 0, TimeUnit.SECONDS,
            object : LinkedBlockingDeque<Runnable>() { override fun offer(e: Runnable) = offerFirst(e) },
        ) { r -> Thread(r, "EditorGrid").apply { priority = Thread.NORM_PRIORITY - 1 } }

        /** The widget as the home screen would show it, [most] pixels wide at the most. */
        private fun draw(ctx: Activity, style: WidgetStyle, w: Int, h: Int, image: File, most: Int): Bitmap {
            val d = ctx.resources.displayMetrics.density
            val app = ctx.applicationContext
            val view = WidgetRenderer.build(ctx, style, w, h, image, forHomeScreen = false, margin = true).apply(app, FrameLayout(app))
            WidgetRenderer.matchCountdownDigits(view, style.digits)
            WidgetRenderer.applyMithanaFont(ctx, view, style)
            val pw = (w * d).toInt()
            val ph = (h * d).toInt()
            val frame = WidgetOutline.Frame(ctx).apply {
                this.style = style
                layoutDirection = L.direction
                addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                repeat(if (style.sizeDhikr < 100) 2 else 1) {
                    measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
                    layout(0, 0, pw, ph)
                }
            }
            val scale = minOf(1f, most.coerceAtLeast(1) / pw.toFloat(), 150 * d / ph)
            return Bitmap.createBitmap((pw * scale).toInt().coerceAtLeast(1), (ph * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                .also { Canvas(it).apply { scale(scale, scale); frame.draw(this) } }
        }
    }
}
