package app.elsewhere.geo

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A position in degrees. Longitude is always kept within -180 (inclusive) and 180 (exclusive). */
data class LatLng(val lat: Double, val lng: Double) {

    /**
     * Where you end up after [meters] along [bearing] degrees (0 is north, 90 is east), on a great
     * circle. Degrees of longitude shrink towards the poles, so adding a fixed number of degrees
     * for "east" would make the position race sideways. This accounts for it, and for crossing the
     * 180 degree line.
     */
    fun moved(meters: Double, bearing: Double): LatLng {
        val angle = meters / EARTH_RADIUS_M
        val heading = Math.toRadians(bearing)
        val lat1 = Math.toRadians(lat)
        val sinLat2 = sin(lat1) * cos(angle) + cos(lat1) * sin(angle) * cos(heading)
        val lat2 = asin(sinLat2.coerceIn(-1.0, 1.0))
        val dLng = atan2(sin(heading) * sin(angle) * cos(lat1), cos(angle) - sin(lat1) * sinLat2)
        return LatLng(Math.toDegrees(lat2), wrapLng(lng + Math.toDegrees(dLng)))
    }

    fun distanceTo(other: LatLng): Double {
        val lat1 = Math.toRadians(lat)
        val lat2 = Math.toRadians(other.lat)
        val h = square(sin((lat2 - lat1) / 2)) +
            cos(lat1) * cos(lat2) * square(sin(Math.toRadians(other.lng - lng) / 2))
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** A point [fraction] of the way to [other], going the short way round. For drawing only. */
    fun towards(other: LatLng, fraction: Double): LatLng = LatLng(
        lat + (other.lat - lat) * fraction,
        wrapLng(lng + wrapLng(other.lng - lng) * fraction),
    )

    /** "-6.175392, 106.827153" with a dot as decimal separator in every language. */
    override fun toString(): String = String.format(Locale.ROOT, "%.6f, %.6f", lat, lng)

    companion object {
        private const val EARTH_RADIUS_M = 6_371_008.8
        private const val NUMBER = """[-+]?\d{1,3}(?:\.\d+)?"""
        private val PAIR = Regex("""(?<![\d.])($NUMBER)\s*[,;\s]\s*($NUMBER)(?![\d.])""")

        /** Null when the numbers are not a place on Earth. */
        fun of(lat: Double, lng: Double): LatLng? {
            if (lat.isNaN() || lng.isNaN() || abs(lat) > 90 || abs(lng) > 180) return null
            return LatLng(lat, wrapLng(lng))
        }

        /** Reads "lat, lng" the way map apps copy it. */
        fun parse(text: String): LatLng? {
            val (lat, lng) = PAIR.find(text)?.destructured ?: return null
            return of(lat.toDouble(), lng.toDouble())
        }

        fun wrapLng(lng: Double): Double {
            if (lng >= -180 && lng < 180) return lng
            val turned = (lng + 180) % 360
            return (if (turned < 0) turned + 360 else turned) - 180
        }

        private fun square(x: Double) = x * x
    }
}
