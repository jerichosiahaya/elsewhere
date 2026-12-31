package app.elsewhere

import android.content.Context
import app.elsewhere.geo.LatLng

class Prefs(context: Context) {

    private val store = context.applicationContext.getSharedPreferences("elsewhere", Context.MODE_PRIVATE)

    /** True from the moment test providers are registered until they are removed again. */
    var sessionActive: Boolean
        get() = store.getBoolean("session_active", false)
        // commit, not apply: this has to survive the process dying a moment later.
        set(value) { store.edit().putBoolean("session_active", value).commit() }

    /** The last position that was faked, so the widget and a restart know where to go. */
    var fakePosition: LatLng?
        get() = readPosition("fake")
        set(value) = writePosition("fake", value)

    var mapCenter: LatLng?
        get() = readPosition("map")
        set(value) = writePosition("map", value)

    var mapZoom: Double
        get() = Double.fromBits(store.getLong("map_zoom", 16.0.toBits()))
        set(value) = store.edit().putLong("map_zoom", value.toBits()).apply()

    var accuracyMeters: Float
        get() = store.getFloat("accuracy", 5f)
        set(value) = store.edit().putFloat("accuracy", value).apply()

    var altitudeMeters: Double
        get() = store.getFloat("altitude", 10f).toDouble()
        set(value) = store.edit().putFloat("altitude", value.toFloat()).apply()

    var speedKmh: Int
        get() = store.getInt("speed_kmh", 5)
        set(value) = store.edit().putInt("speed_kmh", value.coerceIn(MIN_SPEED_KMH, MAX_SPEED_KMH)).apply()

    var joystickX: Int
        get() = store.getInt("joystick_x", -1)
        set(value) = store.edit().putInt("joystick_x", value).apply()

    var joystickY: Int
        get() = store.getInt("joystick_y", -1)
        set(value) = store.edit().putInt("joystick_y", value).apply()

    var placesJson: String?
        get() = store.getString("places", null)
        set(value) = store.edit().putString("places", value).apply()

    private fun readPosition(key: String): LatLng? {
        if (!store.contains("${key}_lat")) return null
        return LatLng.of(
            Double.fromBits(store.getLong("${key}_lat", 0)),
            Double.fromBits(store.getLong("${key}_lng", 0)),
        )
    }

    private fun writePosition(key: String, value: LatLng?) {
        store.edit().apply {
            if (value == null) {
                remove("${key}_lat")
                remove("${key}_lng")
            } else {
                putLong("${key}_lat", value.lat.toBits())
                putLong("${key}_lng", value.lng.toBits())
            }
        }.apply()
    }

    companion object {
        const val MIN_SPEED_KMH = 1
        const val MAX_SPEED_KMH = 300
    }
}
