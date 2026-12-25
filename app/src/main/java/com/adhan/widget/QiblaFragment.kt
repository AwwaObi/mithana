package com.adhan.widget

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Compass pointing to the Kaaba from the chosen location. A main tab: upright on a phone; on a
 * large screen any way round, the heading following the screen's turn.
 */
class QiblaFragment : Fragment(R.layout.activity_qibla), SensorEventListener, Refreshable {
    private lateinit var compass: QiblaCompassView
    private lateinit var lblStatus: TextView
    private lateinit var lblHint: TextView
    private lateinit var lblAccuracy: TextView
    private lateinit var sensors: SensorManager
    private var bearing = 0f
    private var declination = 0f
    private var heading = Float.NaN
    private var aligned = false
    /** The user's own city is known, so there is a direction to give. */
    private var placed = true
    /** The phone has no compass: the status line says so instead of where to turn. */
    private var noCompass = false
    private var chooseCity: View? = null
    private val rotation = FloatArray(9)
    /** [rotation] turned to the screen's own up, when the screen isn't upright. */
    private val remapped = FloatArray(9)

    /** The screen's turn, read at most twice a second (the sensors report ~50 times a second). */
    private var rotationNow = android.view.Surface.ROTATION_0
    private var rotationReadAt = 0L

    private fun screenRotation(): Int {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - rotationReadAt > 500) {
            rotationReadAt = now
            rotationNow = androidx.core.content.ContextCompat.getDisplayOrDefault(requireContext()).rotation
        }
        return rotationNow
    }
    private val angles = FloatArray(3)
    private var gravity: FloatArray? = null
    private var magnetic: FloatArray? = null

    private fun getColor(id: Int) = requireContext().getColor(id)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        backOnToolbar(view.findViewById(R.id.toolbar))
        compass = view.findViewById(R.id.compass)
        lblStatus = view.findViewById(R.id.lblStatus)
        lblHint = view.findViewById(R.id.lblHint)
        lblAccuracy = view.findViewById(R.id.lblAccuracy)
        showAccuracy(-1)

        // Shown only until a city is chosen ([showPlace]).
        (view as? android.widget.LinearLayout)?.let { root ->
            val d = resources.displayMetrics.density
            chooseCity = com.google.android.material.button.MaterialButton(requireContext()).apply {
                text = t("اختر المدينة")
                setIconResource(R.drawable.ic_location)
                setOnClickListener { (activity as? MainActivity)?.let { CityPicker.show(it) } }
            }
            root.addView(chooseCity, root.indexOfChild(lblStatus) + 1, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                topMargin = (8 * d).toInt()
            })
        }
        showPlace(view)
        // The mosques around, above the calibration hint.
        (view as? android.widget.LinearLayout)?.let { root ->
            val d = resources.displayMetrics.density
            root.addView(com.google.android.material.button.MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = t("أقرب المساجد")
                setIconResource(R.drawable.ic_mosque)
                iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                setOnClickListener { (activity as? MainActivity)?.push(MosquesFragment()) }
            }, root.childCount - 1, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = (16 * d).toInt()
                marginEnd = (16 * d).toInt()
                topMargin = (8 * d).toInt()
            })
        }

        sensors = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
    }

    /**
     * The direction, the compass's correction for magnetic north, the place's name and the
     * distance, all from the app's place now: also when it changes while this screen is open
     * (a location found after the screen opened, another city chosen).
     */
    private fun showPlace(view: View) {
        val loc = AppPrefs.location(requireContext())
        // Before a city is chosen the app's times start from a default one; a direction from
        // there would be wrong anywhere else, so none is given.
        placed = AppPrefs.hasChosenLocation(requireContext())
        compass.placed = placed
        chooseCity?.visibility = if (placed) View.GONE else View.VISIBLE
        if (!placed) {
            aligned = false
            compass.aligned = false
            lblStatus.text = t("اختر مدينتك لمعرفة القبلة")
            lblStatus.setTextColor(getColor(R.color.on_surface))
            view.findViewById<TextView>(R.id.lblBearing).text = "—"
            view.findViewById<TextView>(R.id.lblCity).text = t("المسافة إلى الكعبة")
            view.findViewById<TextView>(R.id.lblDistance).text = "—"
            return
        }
        bearing = bearingTo(loc.lat, loc.lng, KAABA_LAT, KAABA_LNG)
        declination = GeomagneticField(loc.lat.toFloat(), loc.lng.toFloat(), 0f, System.currentTimeMillis()).declination
        compass.qibla = bearing
        if (noCompass) lblStatus.text = t("جوالك ما فيه بوصلة. استخدم الزاوية المكتوبة مع بوصلة أخرى.")
        val km = distanceKm(loc.lat, loc.lng, KAABA_LAT, KAABA_LNG)
        view.findViewById<TextView>(R.id.lblBearing).text = degrees(bearing.roundToInt())
        view.findViewById<TextView>(R.id.lblCity).text = t("المسافة من {0}", loc.name)
        view.findViewById<TextView>(R.id.lblDistance).text = t("{0} كم", grouped(km.roundToInt()))
    }

    override fun refresh() {
        view?.let(::showPlace)
    }

    @SuppressLint("SourceLockedOrientationActivity")
    override fun onResume() {
        super.onResume()
        view?.let(::showPlace)  // the place may have changed while another screen was in front
        // On a phone the screen stays upright: held flat, it would otherwise turn by itself. A large
        // screen (an open fold, a tablet) keeps whatever way it is held — Android 16 ignores the
        // lock there anyway — and the compass follows the screen's turn (see [onSensorChanged]).
        if (resources.configuration.smallestScreenWidthDp < 600) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        val rv = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val acc = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val mag = sensors.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        when {
            rv != null -> sensors.registerListener(this, rv, SensorManager.SENSOR_DELAY_GAME)
            acc != null && mag != null -> {
                sensors.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME)
                sensors.registerListener(this, mag, SensorManager.SENSOR_DELAY_GAME)
            }
            else -> {
                noCompass = true
                lblAccuracy.visibility = View.GONE
                view?.let(::showPlace)
                return
            }
        }
        // Accuracy is reported by the magnetic sensor even when the fused one is used.
        mag?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    override fun onPause() {
        super.onPause()
        sensors.unregisterListener(this)
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> SensorManager.getRotationMatrixFromVector(rotation, e.values)
            Sensor.TYPE_ACCELEROMETER -> {
                gravity = e.values.clone()
                if (sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null) return
                val m = magnetic ?: return
                if (!SensorManager.getRotationMatrix(rotation, null, gravity, m)) return
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magnetic = e.values.clone()
                val g = gravity ?: return
                if (sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null) return
                if (!SensorManager.getRotationMatrix(rotation, null, g, magnetic)) return
            }
            else -> return
        }
        // The sensors read the device's own axes; the heading is the screen's top, so a screen
        // turned sideways (or upside down) is turned back first.
        val axes = when (screenRotation()) {
            android.view.Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            android.view.Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            android.view.Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> null
        }
        val matrix = if (axes == null) rotation else remapped.also {
            SensorManager.remapCoordinateSystem(rotation, axes.first, axes.second, it)
        }
        SensorManager.getOrientation(matrix, angles)
        val north = (Math.toDegrees(angles[0].toDouble()).toFloat() + declination + 360f) % 360f
        // Smooth the jitter, going the short way round 0°/360°.
        heading = if (heading.isNaN()) north else {
            val diff = ((north - heading + 540f) % 360f) - 180f
            (heading + diff * 0.15f + 360f) % 360f
        }
        compass.heading = heading
        val off = ((bearing - heading + 540f) % 360f) - 180f
        if (!placed) return
        val now = abs(off) <= 3f
        if (now && !aligned) compass.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        aligned = now
        compass.aligned = now
        lblStatus.text = when {
            now -> t("أنت باتجاه القبلة ✓")
            // The number and its degree sign are kept together left-to-right.
            off > 0 -> t("استدر يميناً \u2066{0}°\u2069", abs(off).roundToInt())
            else -> t("استدر يساراً \u2066{0}°\u2069", abs(off).roundToInt())
        }
        lblStatus.setTextColor(getColor(if (now) R.color.qibla_ok else R.color.on_surface))
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type != Sensor.TYPE_MAGNETIC_FIELD) return
        lblHint.visibility = if (accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) View.VISIBLE else View.GONE
        showAccuracy(accuracy)
    }

    /** The compass's own accuracy report, as a small coloured label. */
    private fun showAccuracy(accuracy: Int) {
        val (text, color) = when (accuracy) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> t("دقة البوصلة: عالية") to R.color.qibla_ok
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> t("دقة البوصلة: متوسطة") to R.color.primary
            SensorManager.SENSOR_STATUS_ACCURACY_LOW, SensorManager.SENSOR_STATUS_UNRELIABLE -> t("دقة البوصلة: منخفضة — عايرها") to R.color.qibla_warn
            else -> t("دقة البوصلة: جارٍ القياس") to R.color.on_surface_variant
        }
        lblAccuracy.text = text
        lblAccuracy.setTextColor(getColor(color))
    }

    companion object {
        const val KAABA_LAT = 21.422487
        const val KAABA_LNG = 39.826206

        /** Initial great-circle bearing (degrees from true north). */
        fun bearingTo(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
            val p1 = Math.toRadians(lat1)
            val p2 = Math.toRadians(lat2)
            val dl = Math.toRadians(lng2 - lng1)
            val y = sin(dl) * cos(p2)
            val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
            return ((Math.toDegrees(atan2(y, x)) + 360) % 360).toFloat()
        }

        fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val dp = Math.toRadians(lat2 - lat1)
            val dl = Math.toRadians(lng2 - lng1)
            val a = sin(dp / 2) * sin(dp / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dl / 2) * sin(dl / 2)
            return 6371.0 * 2 * asin(sqrt(a))
        }
    }
}

/**
 * A precise compass dial that turns with the phone: a bezel with a tick for every 2° and numbers
 * every 30°, the four directions (north in red), a fixed index at the top, and the qibla shown by
 * a Kaaba on the rim joined to the centre. The arc between the index and the Kaaba shows how far
 * to turn; when they meet everything turns green. The heading is written in the middle.
 */
class QiblaCompassView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var heading = 0f
        set(v) { field = v; invalidate() }
    var qibla = 0f
        set(v) { field = v; invalidate() }
    var aligned = false
        set(v) { field = v; invalidate() }
    /** False: no city yet, so the dial is a plain compass without the qibla on it. */
    var placed = true
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val gold = ctx.getColor(R.color.primary)
    private val green = ctx.getColor(R.color.qibla_ok)
    private val ink = ctx.getColor(R.color.on_surface)
    private val dim = ctx.getColor(R.color.on_surface_variant)
    private val surface = ctx.getColor(R.color.surface)
    private val bezelColor = ctx.getColor(R.color.surface_variant)
    private val red = 0xFFD32F2F.toInt()
    private val font = runCatching { ResourcesCompat.getFont(ctx, R.font.plex_arabic) }.getOrNull() ?: Typeface.DEFAULT

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = font
    }
    private val path = Path()
    private val oval = android.graphics.RectF()

    private fun point(cx: Float, cy: Float, r: Float, deg: Float): Pair<Float, Float> {
        val a = Math.toRadians(deg.toDouble())
        return (cx + (sin(a) * r).toFloat()) to (cy - (cos(a) * r).toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 18 * d
        if (r <= 0f) return  // not laid out yet, or squeezed while the screen turns
        val bezel = r * 0.2f
        val accent = if (aligned) green else gold

        // Soft shadow and glow when aligned.
        if (aligned) {
            fill.shader = android.graphics.RadialGradient(cx, cy, r + 16 * d, intArrayOf(0x0066BB6A, 0x0066BB6A, 0x5566BB6A, 0x0066BB6A),
                floatArrayOf(0f, 0.85f, 0.93f, 1f), android.graphics.Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r + 16 * d, fill)
            fill.shader = null
        }

        // Fixed index at the top: where the phone points.
        fill.color = accent
        path.reset()
        path.moveTo(cx, cy - r + bezel * 0.15f)
        path.lineTo(cx - 10 * d, cy - r - 14 * d)
        path.lineTo(cx + 10 * d, cy - r - 14 * d)
        path.close()
        canvas.drawPath(path, fill)

        canvas.save()
        canvas.rotate(-heading, cx, cy)

        // Bezel and face.
        fill.color = bezelColor
        canvas.drawCircle(cx, cy, r, fill)
        fill.shader = android.graphics.RadialGradient(cx, cy - r * 0.3f, r, surface, bezelColor, android.graphics.Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r - bezel, fill)
        fill.shader = null
        stroke.color = (dim and 0x00FFFFFF) or 0x40000000
        stroke.strokeWidth = 1 * d
        canvas.drawCircle(cx, cy, r - bezel, stroke)
        stroke.color = accent
        stroke.strokeWidth = 2 * d
        canvas.drawCircle(cx, cy, r, stroke)

        // Ticks every 2°, longer every 10°, numbers every 30°.
        for (deg in 0 until 360 step 2) {
            val major = deg % 30 == 0
            val mid = deg % 10 == 0
            tick.color = if (deg == 0) red else if (major) ink else dim
            tick.strokeWidth = (if (major) 2.4f else if (mid) 1.6f else 1f) * d
            val len = (if (major) 0.42f else if (mid) 0.3f else 0.18f) * bezel
            val (x1, y1) = point(cx, cy, r - 3 * d, deg.toFloat())
            val (x2, y2) = point(cx, cy, r - 3 * d - len, deg.toFloat())
            canvas.drawLine(x1, y1, x2, y2, tick)
            if (major && deg % 90 != 0) {
                text.textSize = 11 * d
                text.isFakeBoldText = false
                text.color = dim
                val (tx, ty) = point(cx, cy, r - bezel * 0.72f, deg.toFloat())
                canvas.save()
                canvas.rotate(deg.toFloat(), tx, ty)
                canvas.drawText(L.digits(deg.toString()), tx, ty + 4 * d, text)
                canvas.restore()
            }
        }
        // The four directions, upright to the dial.
        listOf(0 to t("ش"), 90 to t("ق"), 180 to t("ج"), 270 to t("غ")).forEach { (deg, s) ->
            text.textSize = (if (deg == 0) 22 else 18) * d
            text.isFakeBoldText = true
            text.color = if (deg == 0) red else ink
            val (tx, ty) = point(cx, cy, r - bezel - 20 * d, deg.toFloat())
            canvas.save()
            canvas.rotate(deg.toFloat(), tx, ty)
            canvas.drawText(s, tx, ty + 7 * d, text)
            canvas.restore()
        }

        if (placed) drawQibla(canvas, cx, cy, r, bezel, accent)
        canvas.restore()

        drawCentre(canvas, cx, cy, r)
    }

    /** In the dial's turned frame. */
    private fun drawQibla(canvas: Canvas, cx: Float, cy: Float, r: Float, bezel: Float, accent: Int) {
        // How far to turn: the arc from the index to the qibla, on the inner edge of the bezel.
        val off = ((qibla - heading + 540f) % 360f) - 180f
        val ir = r - bezel + 5 * d
        oval.set(cx - ir, cy - ir, cx + ir, cy + ir)
        stroke.color = (accent and 0x00FFFFFF) or 0x99000000.toInt()
        stroke.strokeWidth = 5 * d
        stroke.strokeCap = Paint.Cap.ROUND
        // In the dial's turned frame the index sits at angle `heading` from north.
        canvas.drawArc(oval, heading - 90f, off, false, stroke)
        stroke.strokeCap = Paint.Cap.BUTT

        // Line from the centre to the Kaaba on the rim.
        val (kx, ky) = point(cx, cy, r - bezel * 0.5f, qibla)
        val (lx, ly) = point(cx, cy, 18 * d, qibla)
        stroke.color = accent
        stroke.strokeWidth = 3 * d
        canvas.drawLine(lx, ly, kx, ky, stroke)
        // The Kaaba: a black cube with its gold band, kept upright to the dial's radius.
        canvas.save()
        canvas.rotate(qibla, kx, ky)
        val k = 13 * d
        fill.color = accent
        canvas.drawRoundRect(kx - k - 3 * d, ky - k - 3 * d, kx + k + 3 * d, ky + k + 3 * d, 5 * d, 5 * d, fill)
        fill.color = 0xFF14110B.toInt()
        canvas.drawRoundRect(kx - k, ky - k, kx + k, ky + k, 3 * d, 3 * d, fill)
        fill.color = 0xFFE0B84F.toInt()
        canvas.drawRect(kx - k, ky - k * 0.5f, kx + k, ky - k * 0.22f, fill)
        canvas.restore()
    }

    /** Centre: the heading in degrees and its direction. */
    private fun drawCentre(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        fill.color = surface
        canvas.drawCircle(cx, cy, r * 0.3f, fill)
        stroke.color = (dim and 0x00FFFFFF) or 0x33000000
        stroke.strokeWidth = 1 * d
        canvas.drawCircle(cx, cy, r * 0.3f, stroke)
        text.textSize = r * 0.17f
        text.isFakeBoldText = true
        text.color = if (aligned) green else ink
        // The degree sign small and raised: full size beside Arabic digits it reads like «٥».
        val number = L.digits("${Math.round(heading) % 360}")
        val big = text.textSize
        val numberWidth = text.measureText(number)
        text.textSize = big * 0.5f
        val degreeWidth = text.measureText("°")
        text.textSize = big
        val left = cx - (numberWidth + degreeWidth) / 2
        canvas.drawText(number, left + numberWidth / 2, cy + r * 0.04f, text)
        text.textSize = big * 0.5f
        canvas.drawText("°", left + numberWidth + degreeWidth / 2, cy + r * 0.04f - big * 0.4f, text)
        text.textSize = 12 * d
        text.isFakeBoldText = false
        text.color = dim
        canvas.drawText(directionName(heading), cx, cy + r * 0.17f, text)
    }

    private fun directionName(h: Float): String {
        val names = arrayOf(t("شمال"), t("شمال شرق"), t("شرق"), t("جنوب شرق"), t("جنوب"), t("جنوب غرب"), t("غرب"), t("شمال غرب"))
        return names[(((h + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)]
    }
}

/** «12,345» in the user's digits (always grouped the same, whatever the phone's own language does). */
fun grouped(n: Int): String = L.digits("%,d".format(java.util.Locale.ENGLISH, n))

/** «٢٤٤°» with the degree sign small and raised: full size beside Arabic digits it reads like «٥». */
fun degrees(n: Int): CharSequence {
    val number = L.digits(n.toString())
    return android.text.SpannableString("\u2066$number°\u2069").apply {
        val at = 1 + number.length
        setSpan(android.text.style.RelativeSizeSpan(0.5f), at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(android.text.style.SuperscriptSpan(), at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
