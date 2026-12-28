package com.adhan.widget.wear

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.adhan.widget.Qibla
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the top of the screen points, from true north, smoothed; null until the sensors say. [turned]: the display's rotation. */
private class Compass(ctx: Context, private val declination: Float, private val turned: () -> Int, private val onChange: (Float) -> Unit, private val onPoor: (Boolean) -> Unit) : SensorEventListener {
    private val sensors = ctx.getSystemService(SensorManager::class.java)
    private val fused = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val pull = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnet = sensors.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    val works = fused != null || (pull != null && magnet != null)

    private val rotation = FloatArray(9)
    private val remapped = FloatArray(9)
    private val angles = FloatArray(3)
    private var gravity: FloatArray? = null
    private var field: FloatArray? = null
    private var heading = Float.NaN

    fun start() {
        if (!works) return
        if (fused != null) sensors.registerListener(this, fused, SensorManager.SENSOR_DELAY_UI)
        else sensors.registerListener(this, pull, SensorManager.SENSOR_DELAY_UI)
        // The magnetic sensor also says how good the reading is.
        if (magnet != null) sensors.registerListener(this, magnet, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() = sensors.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> SensorManager.getRotationMatrixFromVector(rotation, e.values)
            else -> {
                if (fused != null) return
                if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) gravity = e.values.clone() else field = e.values.clone()
                if (!SensorManager.getRotationMatrix(rotation, null, gravity ?: return, field ?: return)) return
            }
        }
        // The sensors read the watch's own axes; a screen turned for the other wrist or for buttons
        // on the other side is turned back first, as on the phone.
        val axes = when (turned()) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> null
        }
        val matrix = if (axes == null) rotation else remapped.also { SensorManager.remapCoordinateSystem(rotation, axes.first, axes.second, it) }
        SensorManager.getOrientation(matrix, angles)
        val north = (Math.toDegrees(angles[0].toDouble()).toFloat() + declination + 360f) % 360f
        // Smooth the jitter, going the short way round 0°/360°.
        heading = if (heading.isNaN()) north else (heading + Qibla.turn(north, heading) * 0.25f + 360f) % 360f
        onChange(heading)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) onPoor(accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW)
    }
}

/** A dial that turns with the watch, the Kaaba on its rim; at the top mark it is the qibla, felt as a vibration. */
@Composable
internal fun QiblaScreen() {
    val ctx = LocalContext.current
    if (!WearSettings.hasPlace(ctx)) return Message(stringResource(R.string.open_phone))
    val place = remember { WearSettings.place(ctx) }
    val bearing = remember { Qibla.from(place.lat, place.lng) }
    var heading by remember { mutableStateOf<Float?>(null) }
    var poor by remember { mutableStateOf(false) }
    val view = LocalView.current
    val compass = remember(view) {
        val declination = GeomagneticField(place.lat.toFloat(), place.lng.toFloat(), 0f, System.currentTimeMillis()).declination
        Compass(ctx, declination, { view.display?.rotation ?: Surface.ROTATION_0 }, { heading = it }, { poor = it })
    }
    LifecycleResumeEffect(compass) { compass.start(); onPauseOrDispose { compass.stop() } }
    val off = heading?.let { Qibla.turn(bearing, it) }
    // Once there it holds a little wider, so it doesn't flicker (or buzz again) at the edge.
    var facing by remember { mutableStateOf(false) }
    LaunchedEffect(off) {
        val now = off != null && abs(off) <= if (facing) 6f else 3f
        if (now && !facing) tick(ctx, done = true)
        facing = now
    }
    KeepOn(facing)
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
        val s = minOf(maxWidth, maxHeight)
        val color = if (facing) WearColors.teal else WearColors.gold
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = size.minDimension / 2
            // Turned with the watch; without a compass north stays at the top.
            rotate(-(heading ?: 0f), c) {
                for (deg in 0 until 360 step 6) rotate(deg.toFloat(), c) {
                    // North is the long bright one.
                    val (inner, alpha, wide) = when {
                        deg == 0 -> Triple(0.62f, 1f, 3.dp)
                        deg % 90 == 0 -> Triple(0.72f, 0.6f, 2.dp)
                        else -> Triple(0.75f, 0.35f, 1.dp)
                    }
                    drawLine(WearColors.text.copy(alpha = alpha), Offset(c.x, c.y - r * 0.8f), Offset(c.x, c.y - r * inner), wide.toPx())
                }
                rotate(bearing, c) {
                    drawLine(color, Offset(c.x, c.y - r * 0.8f), Offset(c.x, c.y - r * 0.56f), 2.5.dp.toPx())
                    // The Kaaba: a cube with its band.
                    val side = r * 0.17f
                    val top = Offset(c.x - side / 2, c.y - r * 0.8f - side)
                    drawRect(WearColors.bg, top, Size(side, side))
                    drawRect(color, top, Size(side, side), style = Stroke(1.5.dp.toPx()))
                    drawRect(color, Offset(top.x, top.y + side * 0.24f), Size(side, side * 0.16f))
                }
            }
            // Where the watch points: fixed at the top.
            if (heading != null) drawPath(Path().apply {
                moveTo(c.x, c.y - r * 0.44f); lineTo(c.x + r * 0.07f, c.y - r * 0.34f); lineTo(c.x - r * 0.07f, c.y - r * 0.34f); close()
            }, color)
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(s * 0.01f)) {
            val degrees = { d: Float -> WearText.digits(ctx, "${abs(d).roundToInt()}") }
            val text = when {
                !compass.works -> "\u2066${degrees(bearing)}°\u2069"
                off == null -> stringResource(R.string.qibla)
                facing -> stringResource(R.string.facing_qibla)
                else -> stringResource(if (off > 0) R.string.turn_right else R.string.turn_left, degrees(off))
            }
            BasicText(text, style = style((s * 0.075f).sp(), if (facing) WearColors.teal else WearColors.text), modifier = Modifier.widthIn(max = s * 0.5f))
            val under = if (!compass.works) R.string.no_compass else if (poor && !facing) R.string.calibrate else null
            if (under != null) BasicText(
                stringResource(under), style = style((s * 0.05f).sp(), WearColors.text.copy(alpha = 0.7f), bold = false), modifier = Modifier.widthIn(max = s * 0.5f),
            )
        }
    }
}

@Composable
internal fun Message(text: String) = BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.bg)) {
    val s = minOf(maxWidth, maxHeight)
    Box(Modifier.align(Alignment.Center)) { BasicText(text, style = style((s * 0.075f).sp(), bold = false), modifier = Modifier.widthIn(max = s * 0.7f)) }
}
