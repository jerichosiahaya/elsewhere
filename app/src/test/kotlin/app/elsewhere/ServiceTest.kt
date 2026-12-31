package app.elsewhere

import android.app.AppOpsManager
import android.app.Application
import android.app.Service
import android.content.Intent
import android.os.Looper
import android.os.Process
import android.widget.FrameLayout
import android.widget.TextView
import app.elsewhere.geo.LatLng
import app.elsewhere.mock.MockLocationService
import app.elsewhere.mock.Session
import app.elsewhere.mock.SessionState.Problem
import app.elsewhere.widget.ToggleWidget
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAppOpsManager

/** Whether Android really hands out the fake location is checked on an emulator, see scripts/. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class ServiceTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val monas = LatLng(-6.175392, 106.827153)
    private lateinit var service: ServiceController<MockLocationService>

    @Before
    fun setUp() {
        choose(AppOpsManager.MODE_ALLOWED)
        service = Robolectric.buildService(MockLocationService::class.java).create()
    }

    @After
    fun tearDown() {
        send(MockLocationService.intent(app, MockLocationService.ACTION_STOP))
        service.destroy()
        settle()
    }

    private fun choose(mode: Int) {
        Shadow.extract<ShadowAppOpsManager>(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), app.packageName, mode)
    }

    private fun send(intent: Intent?) {
        service.get().onStartCommand(intent, 0, 1)
        settle()
    }

    /** Lets the worker and the main thread finish what they were given. */
    private fun settle() = repeat(3) {
        Thread.getAllStackTraces().keys.filterIsInstance<android.os.HandlerThread>()
            .filter { it.name == "mock-location" && it.isAlive }
            .forEach { shadowOf(it.looper).idle() }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `starts, and moves when told to`() {
        send(MockLocationService.startIntent(app, monas))
        assertTrue(Session.state.running)
        assertEquals(monas, Session.state.fix!!.position)

        val moved = LatLng(35.0, 139.0)
        send(MockLocationService.startIntent(app, moved))
        assertEquals(moved, Session.state.fix!!.position)
    }

    @Test
    fun `stop hands the providers back`() {
        send(MockLocationService.startIntent(app, monas))
        assertTrue(Prefs(app).sessionActive)
        send(MockLocationService.intent(app, MockLocationService.ACTION_STOP))
        assertFalse(Session.state.running)
        assertFalse(Prefs(app).sessionActive)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `the widget starts at the last position and stops again`() {
        Prefs(app).fakePosition = monas
        val toggle = MockLocationService.intent(app, MockLocationService.ACTION_TOGGLE)
        send(toggle)
        assertEquals(monas, Session.state.fix!!.position)
        send(toggle)
        assertFalse(Session.state.running)
    }

    @Test
    fun `the widget shows what is going on`() {
        fun texts() = ToggleWidget.views(app, Session.state).apply(app, FrameLayout(app)).let {
            listOf(R.id.widget_status, R.id.widget_position).map { id -> it.findViewById<TextView>(id).text.toString() }
        }
        assertEquals(listOf("Fake location off", "Open the app to choose a spot"), texts())
        send(MockLocationService.startIntent(app, monas))
        assertEquals(listOf("Fake location on", "-6.175392, 106.827153"), texts())
    }

    @Test
    fun `resumes after the system killed it`() {
        Prefs(app).fakePosition = monas
        assertEquals(Service.START_STICKY, service.get().onStartCommand(null, 0, 1))
        settle()
        assertEquals(monas, Session.state.fix!!.position)
    }

    @Test
    fun `says so when it is not the mock location app`() {
        choose(AppOpsManager.MODE_ERRORED)
        send(MockLocationService.startIntent(app, monas))
        assertFalse(Session.state.running)
        assertEquals(Problem.NOT_MOCK_APP, Session.state.problem)
    }

    @Test
    fun `ignores coordinates that are not on Earth`() {
        Prefs(app).fakePosition = null
        send(
            MockLocationService.intent(app, MockLocationService.ACTION_START)
                .putExtra(MockLocationService.EXTRA_LAT, "123")
                .putExtra(MockLocationService.EXTRA_LNG, "0"),
        )
        assertFalse(Session.state.running)
    }
}
