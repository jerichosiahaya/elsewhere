package app.elsewhere.joystick

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import app.elsewhere.R
import app.elsewhere.mock.Stick
import kotlin.math.hypot
import kotlin.math.min

/** The round pad. Reports how far and which way the knob is pushed, and springs back on release. */
@SuppressLint("ViewConstructor")
class JoystickView(context: Context, private val onStick: (Stick) -> Unit) : View(context) {

    private val density = resources.displayMetrics.density
    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.joystick_base) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.joystick_ring)
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.accent) }

    private var knobX = 0f
    private var knobY = 0f

    init {
        contentDescription = context.getString(R.string.joystick)
    }

    private val knobRadius get() = min(width, height) * 0.19f
    private val travel get() = min(width, height) / 2f - knobRadius - 4 * density

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - 2 * density
        canvas.drawCircle(cx, cy, radius, base)
        canvas.drawCircle(cx, cy, radius, ring)
        canvas.drawCircle(cx + knobX, cy + knobY, knobRadius, knob)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                pushTo(event.x - width / 2f, event.y - height / 2f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pushTo(0f, 0f)
        }
        return true
    }

    override fun onDetachedFromWindow() {
        // Closed while a finger was still on it.
        pushTo(0f, 0f)
        super.onDetachedFromWindow()
    }

    private fun pushTo(x: Float, y: Float) {
        val distance = hypot(x, y)
        val scale = if (distance > travel) travel / distance else 1f
        knobX = x * scale
        knobY = y * scale
        invalidate()
        onStick(
            if (travel <= 0 || distance < travel * DEAD_ZONE) Stick.CENTER
            else Stick(knobX / travel, -knobY / travel)
        )
    }

    private companion object {
        /** A resting thumb should not make the position creep. */
        const val DEAD_ZONE = 0.12f
    }
}
