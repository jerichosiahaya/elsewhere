package app.elsewhere.joystick

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import app.elsewhere.Prefs
import app.elsewhere.R
import app.elsewhere.mock.Stick
import kotlin.math.roundToInt

/** The joystick in a small window of its own, on top of whatever app is open. */
class JoystickOverlay(
    context: Context,
    private val prefs: Prefs,
    private val onStick: (Stick) -> Unit,
    private val onSpeed: (Int) -> Unit,
    private val onClose: () -> Unit,
) {

    private val themed = ContextThemeWrapper(context, R.style.Theme_Elsewhere)
    private val windows = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        // Not focusable, so the app underneath keeps the keyboard and the back gesture.
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = prefs.joystickX.takeIf { it >= 0 } ?: (24 * density).roundToInt()
        // At first in the lower left, clear of the fake position in the middle of the map.
        y = prefs.joystickY.takeIf { it >= 0 }
            ?: maxOf(0, windows.currentWindowMetrics.bounds.height() - (400 * density).roundToInt())
    }

    private var root: View? = null

    fun show() {
        if (root != null) return
        // The frame is only there to honor the width set in the layout. A window would ignore it.
        val view = FrameLayout(themed)
        LayoutInflater.from(themed).inflate(R.layout.joystick, view)
        view.findViewById<FrameLayout>(R.id.joystick_pad).addView(
            JoystickView(themed, onStick),
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        )
        val speed = view.findViewById<TextView>(R.id.joystick_speed)
        fun change(to: Int) {
            prefs.speedKmh = to
            speed.text = themed.getString(R.string.speed_kmh, prefs.speedKmh)
            onSpeed(prefs.speedKmh)
        }
        change(prefs.speedKmh)
        view.findViewById<View>(R.id.joystick_slower).setOnClickListener { change(slower(prefs.speedKmh)) }
        view.findViewById<View>(R.id.joystick_faster).setOnClickListener { change(faster(prefs.speedKmh)) }
        view.findViewById<View>(R.id.joystick_close).setOnClickListener { onClose() }
        makeDraggable(view.findViewById(R.id.joystick_handle), view)
        windows.addView(view, params)
        root = view
    }

    fun hide() {
        root?.let { windows.removeView(it) }
        root = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeDraggable(handle: View, window: View) {
        var grabX = 0f
        var grabY = 0f
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // The system may have pushed the window back on screen, so start from there.
                    val screen = windows.currentWindowMetrics.bounds
                    params.x = params.x.coerceIn(0, maxOf(0, screen.width() - window.width))
                    params.y = params.y.coerceIn(0, maxOf(0, screen.height() - window.height))
                    grabX = event.rawX - params.x
                    grabY = event.rawY - params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val screen = windows.currentWindowMetrics.bounds
                    params.x = (event.rawX - grabX).roundToInt()
                        .coerceIn(0, maxOf(0, screen.width() - window.width))
                    params.y = (event.rawY - grabY).roundToInt()
                        .coerceIn(0, maxOf(0, screen.height() - window.height))
                    windows.updateViewLayout(window, params)
                }
                MotionEvent.ACTION_UP -> {
                    prefs.joystickX = params.x
                    prefs.joystickY = params.y
                }
            }
            true
        }
    }

    companion object {
        /** Walking, running, cycling, town, highway: small steps when slow, big ones when fast. */
        private val STEPS = listOf(1, 3, 5, 8, 12, 16, 20, 30, 40, 50, 60, 80, 100, 120, 160, 200, 250, 300)

        fun faster(kmh: Int) = STEPS.firstOrNull { it > kmh } ?: STEPS.last()
        fun slower(kmh: Int) = STEPS.lastOrNull { it < kmh } ?: STEPS.first()
    }
}
