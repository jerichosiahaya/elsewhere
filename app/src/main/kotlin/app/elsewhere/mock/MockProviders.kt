package app.elsewhere.mock

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Process
import android.os.SystemClock
import app.elsewhere.geo.LatLng

/** One position report, as a GPS chip would give it. */
data class Fix(
    val position: LatLng,
    val speed: Float,
    /** Degrees from north, or null when standing still. */
    val bearing: Float?,
)

/**
 * The part that fakes the location: Android's own test providers.
 *
 * Everything sent this way is marked by the system, so any app can see it is a mock through
 * Location.isMock(). That mark is not ours to change and this app does not try to.
 */
class MockProviders(context: Context) {

    private val app = context.applicationContext
    private val manager = app.getSystemService(LocationManager::class.java)
    private val registered = mutableListOf<String>()

    /** Whether this app is the one picked in Developer options. */
    fun isAllowed(): Boolean {
        val ops = app.getSystemService(AppOpsManager::class.java)
        val mode = ops.checkOpNoThrow(
            AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), app.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** @throws SecurityException when this app is not the selected mock location app. */
    fun register() {
        registered.clear()
        for (name in NAMES) {
            try {
                add(name)
                manager.setTestProviderEnabled(name, true)
                registered += name
            } catch (e: IllegalArgumentException) {
                // Some phones refuse one of the extra providers. GPS is the one we cannot do without.
                if (name == LocationManager.GPS_PROVIDER) throw e
            }
        }
    }

    /** @throws SecurityException when the user picked another mock location app meanwhile. */
    fun send(fix: Fix, accuracyMeters: Float, altitudeMeters: Double) {
        for (name in registered) {
            manager.setTestProviderLocation(name, locationOf(name, fix, accuracyMeters, altitudeMeters))
        }
    }

    /** Safe to call at any time. Hands every provider back to the real hardware. */
    fun unregister() {
        for (name in NAMES) {
            try {
                manager.removeTestProvider(name)
            } catch (_: SecurityException) {
                // No longer the mock location app, so there is nothing we may remove.
            }
        }
        registered.clear()
    }

    @SuppressLint("WrongConstant") // Lint only knows the names from Android 12.
    private fun add(name: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.addTestProvider(
                name,
                ProviderProperties.Builder()
                    .setHasAltitudeSupport(true)
                    .setHasSpeedSupport(true)
                    .setHasBearingSupport(true)
                    .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                    .setAccuracy(ProviderProperties.ACCURACY_FINE)
                    .build(),
            )
        } else {
            // 1 and 1 are "low power" and "fine accuracy"; the names for them came with Android 12.
            manager.addTestProvider(name, false, false, false, false, true, true, true, 1, 1)
        }
    }

    private fun locationOf(name: String, fix: Fix, accuracyMeters: Float, altitudeMeters: Double) =
        Location(name).apply {
            latitude = fix.position.lat
            longitude = fix.position.lng
            altitude = altitudeMeters
            accuracy = accuracyMeters
            verticalAccuracyMeters = accuracyMeters
            speed = fix.speed
            speedAccuracyMetersPerSecond = 0.5f
            fix.bearing?.let {
                bearing = it
                bearingAccuracyDegrees = 5f
            }
            // Without both clocks the system rejects the location as incomplete.
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }

    private companion object {
        /** Apps read GPS directly, the network provider, or a blend of both ("fused"). */
        val NAMES = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused")
    }
}
