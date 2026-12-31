package app.elsewhere

import android.app.Application
import app.elsewhere.mock.MockProviders
import org.osmdroid.config.Configuration
import java.io.File

class ElsewhereApp : Application() {

    override fun onCreate() {
        super.onCreate()
        setUpMap()
        releaseLeftovers()
        releaseOnCrash()
    }

    private fun setUpMap() {
        // OpenStreetMap's tile policy asks every app to identify itself.
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "map")
            osmdroidTileCache = File(cacheDir, "map/tiles")
        }
    }

    /**
     * Test providers live in the system, not in this process. If the process died while one was
     * registered, every app stays stuck on the last fake position until somebody removes it.
     */
    private fun releaseLeftovers() {
        if (!Prefs(this).sessionActive) return
        MockProviders(this).unregister()
        // The flag stays on: the system may be about to restart the service, which clears it.
    }

    private fun releaseOnCrash() {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                if (Prefs(this).sessionActive) MockProviders(this).unregister()
            } catch (_: Throwable) {
                // Nothing may get in the way of the original crash.
            }
            next?.uncaughtException(thread, error)
        }
    }
}
