package app.elsewhere.mock

import app.elsewhere.geo.LatLng
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** How far the stick is pushed: [east] and [north] from -1 to 1. */
data class Stick(val east: Float, val north: Float) {
    val isCentered get() = east == 0f && north == 0f

    companion object {
        val CENTER = Stick(0f, 0f)
    }
}

/** Turns joystick input and passing time into positions. No Android in here, so it is easy to test. */
class Mover(var position: LatLng) {

    private var lastStepMs: Long? = null

    /** Moves on to [nowMs]. The first step after a rest only starts the clock. */
    fun step(nowMs: Long, stick: Stick, speedKmh: Int): Fix {
        if (stick.isCentered) {
            lastStepMs = null
            return Fix(position, 0f, null)
        }
        // A phone that was asleep must not wake up a kilometre further on.
        val seconds = min(nowMs - (lastStepMs ?: nowMs), MAX_STEP_MS) / 1000.0
        lastStepMs = nowMs

        val push = min(1f, hypot(stick.east, stick.north))
        val speed = speedKmh / 3.6 * push
        val bearing = (Math.toDegrees(atan2(stick.east.toDouble(), stick.north.toDouble())) + 360) % 360
        position = position.moved(speed * seconds, bearing)
        return Fix(position, speed.toFloat(), bearing.toFloat())
    }

    private companion object {
        const val MAX_STEP_MS = 1000L
    }
}
