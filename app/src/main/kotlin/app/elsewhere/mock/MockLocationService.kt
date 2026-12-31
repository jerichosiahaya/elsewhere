package app.elsewhere.mock

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import app.elsewhere.Prefs
import app.elsewhere.geo.LatLng
import app.elsewhere.joystick.JoystickOverlay
import app.elsewhere.mock.SessionState.Problem
import app.elsewhere.widget.ToggleWidget

/**
 * Keeps the fake location alive while other apps are in front.
 *
 * Commands arrive on the main thread. Positions are sent from a worker thread, because each one is
 * a call into the system and a slow phone would otherwise freeze the screen. [mover] and
 * [providers] are only touched on that worker.
 */
class MockLocationService : Service() {

    private lateinit var prefs: Prefs
    private lateinit var providers: MockProviders
    private lateinit var notifications: Notifications
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private val main = Handler(Looper.getMainLooper())

    private var overlay: JoystickOverlay? = null
    private var mover: Mover? = null

    @Volatile private var stick = Stick.CENTER
    @Volatile private var speedKmh = 0
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        providers = MockProviders(this)
        notifications = Notifications(this)
        speedKmh = prefs.speedKmh
        thread = HandlerThread("mock-location").also { it.start() }
        worker = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start has to be answered with startForeground, even one that is about to stop us.
        if (!enterForeground()) {
            stop(Problem.NOT_ALLOWED_TO_START)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> stop()
            ACTION_TOGGLE -> if (running) stop() else start(prefs.fakePosition)
            ACTION_JOYSTICK -> if (running) toggleJoystick() else stop()
            // A null intent is the system restarting us after it killed the process.
            else -> start(positionFrom(intent) ?: prefs.fakePosition)
        }
        return if (running) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        // Also reached when the system stops the service without asking us first.
        if (running) release(null)
        worker.post { providers.unregister() }
        thread.quitSafely()
        // The next session gets its own worker. This one must not remove that one's providers.
        thread.join(WORKER_EXIT_MS)
        super.onDestroy()
    }

    private fun enterForeground(): Boolean = try {
        val notification = notifications.running(Session.state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(Notifications.RUNNING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifications.RUNNING_ID, notification)
        }
        true
    } catch (_: IllegalStateException) {
        // Android 12 and later may refuse this when the app is in the background.
        false
    }

    /** Starts at [target], or moves there when already running. */
    private fun start(target: LatLng?) {
        if (target == null) {
            if (!running) stop()
            return
        }
        prefs.fakePosition = target
        if (running) {
            worker.post { mover?.position = target }
            tickNow()
            return
        }
        if (!providers.isAllowed()) {
            stop(Problem.NOT_MOCK_APP)
            return
        }
        running = true
        prefs.sessionActive = true
        notifications.clearProblem()
        publish(SessionState(Fix(target, 0f, null)))
        worker.post {
            try {
                // Clears anything a killed process left behind before starting fresh.
                providers.unregister()
                providers.register()
                mover = Mover(target)
                tick.run()
            } catch (_: SecurityException) {
                failFromWorker(Problem.NOT_MOCK_APP)
            } catch (_: IllegalArgumentException) {
                failFromWorker(Problem.UNSUPPORTED)
            }
        }
    }

    private fun stop(problem: Problem? = null) {
        release(problem)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun release(problem: Problem?) {
        running = false
        stick = Stick.CENTER
        overlay?.hide()
        overlay = null
        worker.removeCallbacks(tick)
        worker.post {
            mover?.let { prefs.fakePosition = it.position }
            mover = null
            providers.unregister()
            prefs.sessionActive = false
        }
        publish(SessionState(problem = problem))
        if (problem != null) notifications.showProblem(problem)
    }

    private fun failFromWorker(problem: Problem) {
        main.post { if (running) stop(problem) }
    }

    private val tick = object : Runnable {
        override fun run() {
            val mover = mover ?: return
            if (!running) return
            val stick = stick
            val fix = mover.step(SystemClock.elapsedRealtime(), stick, speedKmh)
            try {
                providers.send(fix, prefs.accuracyMeters, prefs.altitudeMeters)
            } catch (_: SecurityException) {
                failFromWorker(Problem.NOT_MOCK_APP)
                return
            } catch (_: IllegalArgumentException) {
                failFromWorker(Problem.UNSUPPORTED)
                return
            }
            main.post { onFix(fix) }
            worker.postDelayed(this, if (stick.isCentered) IDLE_TICK_MS else MOVING_TICK_MS)
        }
    }

    private fun tickNow() {
        worker.removeCallbacks(tick)
        worker.post(tick)
    }

    private fun onFix(fix: Fix) {
        // A stop may have come in while this was on its way.
        if (running && fix != Session.state.fix) publish(Session.state.copy(fix = fix))
    }

    private fun toggleJoystick() {
        val shown = overlay
        if (shown != null) {
            shown.hide()
            overlay = null
            moveStick(Stick.CENTER)
        } else if (Settings.canDrawOverlays(this)) {
            overlay = JoystickOverlay(
                this, prefs,
                onStick = ::moveStick,
                onSpeed = { speedKmh = it },
                onClose = { if (overlay != null) toggleJoystick() },
            ).also { it.show() }
        }
        publish(Session.state.copy(joystickShown = overlay != null))
    }

    private fun moveStick(next: Stick) {
        val wasCentered = stick.isCentered
        stick = next
        if (wasCentered != next.isCentered) tickNow()
        // Where the stick was let go is worth remembering if the process dies.
        if (next.isCentered && !wasCentered) worker.post { mover?.let { prefs.fakePosition = it.position } }
    }

    private fun publish(state: SessionState) {
        val before = Session.state
        Session.publish(state)
        // The widget and the notification do not need to follow every step of the joystick.
        val settled = state.fix?.speed == 0f && before.fix != state.fix
        if (settled || before.running != state.running || before.joystickShown != state.joystickShown) {
            ToggleWidget.refresh(this, state)
            if (state.running) notifications.update(state)
        }
    }

    companion object {
        const val ACTION_START = "app.elsewhere.START"
        const val ACTION_STOP = "app.elsewhere.STOP"
        const val ACTION_TOGGLE = "app.elsewhere.TOGGLE"
        const val ACTION_JOYSTICK = "app.elsewhere.JOYSTICK"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"

        private const val WORKER_EXIT_MS = 1000L
        private const val IDLE_TICK_MS = 1000L
        private const val MOVING_TICK_MS = 200L

        fun intent(context: Context, action: String): Intent =
            Intent(context, MockLocationService::class.java).setAction(action)

        /** Coordinates travel as text because that is what `adb shell am -e` can send. */
        fun startIntent(context: Context, position: LatLng): Intent =
            intent(context, ACTION_START)
                .putExtra(EXTRA_LAT, position.lat.toString())
                .putExtra(EXTRA_LNG, position.lng.toString())

        private fun positionFrom(intent: Intent?): LatLng? {
            val lat = intent?.getStringExtra(EXTRA_LAT)?.toDoubleOrNull() ?: return null
            val lng = intent.getStringExtra(EXTRA_LNG)?.toDoubleOrNull() ?: return null
            return LatLng.of(lat, lng)
        }
    }
}
