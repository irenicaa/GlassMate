package pro.irenica.glass.host.navigation

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import com.google.android.glass.touchpad.Gesture
import com.google.android.glass.touchpad.GestureDetector
import pro.irenica.glass.shared.navigation.NavigationRoute
import pro.irenica.glass.shared.navigation.NavigationStep
import pro.irenica.glass.shared.navigation.NavigationTarget
import java.util.Locale

class NavigationActivity : Activity(), LocationListener {
    private lateinit var directions: DirectionCanvas
    private lateinit var gestures: GestureDetector
    private var locationManager: LocationManager? = null
    private var currentStep = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        directions = DirectionCanvas(this)
        gestures = GestureDetector(this).setBaseListener { gesture ->
            when (gesture) {
                Gesture.TAP -> launchSystemNavigation()
                Gesture.SWIPE_DOWN -> true.also { finish() }
                else -> false
            }
        }
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        setContentView(directions)
        updateDisplay(null)
    }

    @SuppressLint("MissingPermission")
    override fun onResume() {
        super.onResume()
        if (checkCallingOrSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            runCatching { locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 2f, this) }
        }
    }

    override fun onPause() {
        locationManager?.removeUpdates(this)
        super.onPause()
    }

    override fun onLocationChanged(location: Location) = updateDisplay(location)
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit
    @Deprecated("Deprecated by Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        gestures.onMotionEvent(event) || super.onGenericMotionEvent(event)

    private fun updateDisplay(location: Location?) {
        val activeRoute = route
        if (activeRoute == null || activeRoute.steps.isEmpty()) {
            directions.showWaiting(target?.label.orEmpty())
            return
        }
        currentStep = currentStep.coerceIn(0, activeRoute.steps.lastIndex)
        var step = activeRoute.steps[currentStep]
        var remaining = location?.let { distanceTo(it, step) } ?: step.distanceMeters.toFloat()
        while (location != null && remaining < 25f && currentStep < activeRoute.steps.lastIndex) {
            step = activeRoute.steps[++currentStep]
            remaining = distanceTo(location, step)
        }
        val remainingSeconds = activeRoute.steps.drop(currentStep).sumOf { it.durationSeconds }
        directions.showStep(step, remaining, remainingSeconds)
    }

    private fun launchSystemNavigation(): Boolean {
        val destination = route?.target ?: target ?: return false
        return runCatching {
            startActivity(Intent(
                Intent.ACTION_VIEW,
                Uri.parse("google.navigation:q=${destination.latitude},${destination.longitude}"),
            ))
            true
        }.getOrDefault(false)
    }

    private fun distanceTo(location: Location, step: NavigationStep): Float {
        if (step.maneuverLatitude == 0.0 && step.maneuverLongitude == 0.0) return step.distanceMeters.toFloat()
        return FloatArray(1).also { result ->
            Location.distanceBetween(location.latitude, location.longitude, step.maneuverLatitude, step.maneuverLongitude, result)
        }[0]
    }

    private class DirectionCanvas(context: Context) : View(context) {
        private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xff32d16d.toInt(); style = Paint.Style.STROKE; strokeWidth = 22f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.DEFAULT }
        private var step: NavigationStep? = null
        private var distance = ""
        private var eta = ""
        private var waiting = ""

        init { setBackgroundColor(Color.BLACK) }

        fun showWaiting(label: String) { step = null; waiting = label.ifBlank { "Маршрут не выбран" }; invalidate() }
        fun showStep(value: NavigationStep, meters: Float, remainingSeconds: Double) {
            step = value
            distance = formatDistance(meters)
            eta = formatDuration(remainingSeconds)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val active = step
            if (active == null) {
                drawText(canvas, waiting, 280f, 145f, 38f, Color.WHITE)
                drawText(canvas, "Ожидание маршрута", 280f, 200f, 25f, 0xff9aa7b8.toInt())
                drawArrow(canvas, "arrive", "")
                return
            }
            drawArrow(canvas, active.maneuverType, active.maneuverModifier)
            drawText(canvas, distance, 280f, 115f, 46f, Color.WHITE)
            drawText(canvas, instruction(active), 280f, 175f, 28f, Color.WHITE)
            drawText(canvas, active.road, 280f, 220f, 22f, 0xffaab4c0.toInt())
            drawText(canvas, eta, 280f, if (active.road.isBlank()) 220f else 260f, 22f, 0xffaab4c0.toInt())
        }

        private fun drawText(canvas: Canvas, value: String?, x: Float, y: Float, size: Float, color: Int) {
            textPaint.textSize = size; textPaint.color = color
            canvas.drawText(value.orEmpty().take(34), x, y, textPaint)
        }

        private fun drawArrow(canvas: Canvas, type: String?, modifier: String?) {
            val cx = 135f; val middle = height / 2f; val path = Path()
            if (type == "arrive") { canvas.drawCircle(cx, middle, 50f, arrowPaint); canvas.drawCircle(cx, middle, 7f, arrowPaint); return }
            val turn = modifier.orEmpty()
            if (turn.contains("right") || turn.contains("left")) {
                val side = if (turn.contains("right")) 1f else -1f
                path.moveTo(cx, height - 42f); path.lineTo(cx, middle + 15f)
                path.quadTo(cx, middle - 50f, cx + side * 72f, middle - 50f)
                canvas.drawPath(path, arrowPaint)
                canvas.drawLine(cx + side * 72f, middle - 50f, cx + side * 42f, middle - 80f, arrowPaint)
                canvas.drawLine(cx + side * 72f, middle - 50f, cx + side * 42f, middle - 20f, arrowPaint)
            } else {
                canvas.drawLine(cx, height - 42f, cx, 55f, arrowPaint)
                canvas.drawLine(cx, 55f, cx - 30f, 90f, arrowPaint); canvas.drawLine(cx, 55f, cx + 30f, 90f, arrowPaint)
            }
        }

        private fun instruction(step: NavigationStep): String = when {
            step.maneuverType == "arrive" -> "Вы прибыли"
            step.maneuverModifier.contains("uturn") -> "Развернитесь"
            step.maneuverModifier.contains("slight right") -> "Держитесь правее"
            step.maneuverModifier.contains("right") -> "Поверните направо"
            step.maneuverModifier.contains("slight left") -> "Держитесь левее"
            step.maneuverModifier.contains("left") -> "Поверните налево"
            else -> "Продолжайте прямо"
        }

        companion object {
            private fun formatDistance(meters: Float): String = if (meters < 1_000f) {
                "${maxOf(10, Math.round(meters / 10f) * 10)} м"
            } else String.format(Locale.US, "%.1f км", meters / 1_000f).replace('.', ',')

            private fun formatDuration(seconds: Double): String {
                val minutes = maxOf(1, Math.ceil(seconds / 60.0).toInt())
                return if (minutes < 60) "~$minutes мин" else "~${minutes / 60} ч ${minutes % 60} мин"
            }
        }
    }

    companion object {
        @Volatile private var target: NavigationTarget? = null
        @Volatile private var route: NavigationRoute? = null
        @JvmStatic fun update(value: NavigationTarget?) { target = value; route = null }
        @JvmStatic fun updateRoute(value: NavigationRoute?) { route = value; target = value?.target }
    }
}
