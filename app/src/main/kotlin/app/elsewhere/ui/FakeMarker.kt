package app.elsewhere.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import app.elsewhere.R
import app.elsewhere.geo.LatLng
import app.elsewhere.mock.Fix
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.Projection
import org.osmdroid.views.overlay.Overlay

/** The dot that shows where the phone claims to be. Slides to each new position. */
class FakeMarker(context: Context, private val map: MapView) : Overlay() {

    /** Called for every frame of a slide, so the map can follow along. */
    var onMoved: (LatLng) -> Unit = {}

    var position: LatLng? = null
        private set

    private val density = context.resources.displayMetrics.density
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.marker_halo) }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.marker_rim) }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.accent) }
    private val pixel = Point()
    private var slide: ValueAnimator? = null

    fun show(fix: Fix?) {
        slide?.cancel()
        val from = position
        val to = fix?.position
        if (from == null || to == null || from == to || from.distanceTo(to) > MAX_SLIDE_M) {
            place(to)
            return
        }
        val walking = fix.speed > 0f
        slide = ValueAnimator.ofFloat(0f, 1f).apply {
            // A step of the joystick takes as long as the wait for the next one, so it looks continuous.
            duration = if (walking) 220 else 450
            interpolator = if (walking) LinearInterpolator() else DecelerateInterpolator()
            addUpdateListener { place(from.towards(to, it.animatedFraction.toDouble())) }
            start()
        }
    }

    private fun place(next: LatLng?) {
        position = next
        next?.let(onMoved)
        map.postInvalidateOnAnimation()
    }

    override fun draw(canvas: Canvas, projection: Projection) {
        val at = position ?: return
        projection.toPixels(GeoPoint(at.lat, at.lng), pixel)
        val x = pixel.x.toFloat()
        val y = pixel.y.toFloat()
        canvas.drawCircle(x, y, 26 * density, halo)
        canvas.drawCircle(x, y, 11 * density, rim)
        canvas.drawCircle(x, y, 8 * density, dot)
    }

    private companion object {
        /** Sliding further would load map tiles for the whole way there, only to pass over them. */
        const val MAX_SLIDE_M = 2000.0
    }
}
