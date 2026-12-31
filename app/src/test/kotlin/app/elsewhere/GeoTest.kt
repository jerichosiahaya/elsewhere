package app.elsewhere

import app.elsewhere.geo.LatLng
import app.elsewhere.joystick.JoystickOverlay
import app.elsewhere.mock.Mover
import app.elsewhere.mock.Stick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {

    private val bandung = LatLng(-6.902481, 107.618810)

    @Test
    fun `a step east covers the same ground at every latitude`() {
        for (lat in listOf(0.0, -6.3, 45.0, 70.0, 85.0)) {
            val start = LatLng(lat, 10.0)
            val end = start.moved(100.0, 90.0)
            assertEquals(100.0, start.distanceTo(end), 0.01)
            assertEquals(lat, end.lat, 0.001)
            assertTrue(end.lng > start.lng)
        }
    }

    @Test
    fun `crossing the date line does not jump`() {
        val end = LatLng(0.0, 179.9999).moved(100.0, 90.0)
        assertTrue(end.lng < -179.99)
        assertEquals(-179.9995, LatLng(0.0, 179.9995).towards(LatLng(0.0, -179.9985), 0.5).lng, 1e-9)
    }

    @Test
    fun `walking over the pole stays on Earth`() {
        val end = LatLng(89.9999, 0.0).moved(1000.0, 0.0)
        assertTrue(end.lat in 89.0..90.0)
        assertEquals(180.0, Math.abs(end.lng), 1e-6)
    }

    @Test
    fun `reads coordinates as map apps write them`() {
        assertEquals(bandung, LatLng.parse("-6.902481, 107.618810"))
        assertEquals(bandung, LatLng.parse(" -6.902481 107.618810 "))
        assertEquals(bandung, LatLng.parse("(-6.902481;107.618810)"))
        assertEquals(LatLng(1.0, 2.0), LatLng.parse("1,2"))
        assertNull(LatLng.parse("91, 0"))
        assertNull(LatLng.parse("0, 181"))
        assertNull(LatLng.parse("Jakarta"))
        assertNull(LatLng.parse(""))
    }

    @Test
    fun `joystick moves at the chosen speed`() {
        val mover = Mover(bandung)
        val east = Stick(1f, 0f)
        mover.step(0, east, 36)
        var fix = mover.step(200, east, 36)
        repeat(9) { fix = mover.step(400L + it * 200, east, 36) }
        assertEquals(20.0, bandung.distanceTo(mover.position), 0.01) // 10 m/s for 2 s
        assertEquals(10f, fix.speed, 0.001f)
        assertEquals(90f, fix.bearing!!, 0.001f)
    }

    @Test
    fun `half a push is half the speed, and a corner is not faster`() {
        assertEquals(5f, Mover(bandung).step(0, Stick(0f, 0.5f), 36).speed, 0.001f)
        assertEquals(10f, Mover(bandung).step(0, Stick(1f, 1f), 36).speed, 0.001f)
        assertEquals(225f, Mover(bandung).step(0, Stick(-0.5f, -0.5f), 36).bearing!!, 0.001f)
    }

    @Test
    fun `neither a rest nor a sleeping phone causes a leap`() {
        val mover = Mover(bandung)
        val north = Stick(0f, 1f)
        mover.step(0, north, 36)
        val resting = mover.step(100, Stick.CENTER, 36)
        assertEquals(0f, resting.speed, 0f)
        assertNull(resting.bearing)
        mover.step(60_000, north, 36)
        assertEquals(bandung, mover.position)
        mover.step(600_000, north, 36)
        assertEquals(10.0, bandung.distanceTo(mover.position), 0.01)
    }

    @Test
    fun `speed steps up and down within limits`() {
        assertEquals(8, JoystickOverlay.faster(5))
        assertEquals(3, JoystickOverlay.slower(5))
        assertEquals(1, JoystickOverlay.slower(1))
        assertEquals(300, JoystickOverlay.faster(300))
    }
}
